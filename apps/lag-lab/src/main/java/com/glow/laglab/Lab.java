package com.glow.laglab;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A slow consumer, keyed by partner, that retries a bad record in place for ever. */
@RestController
class Lab {

    private static final String TOPIC = "lab.orders";
    private static final String POISON = "poison";

    @Configuration
    static class InPlaceRetries {
        @Bean
        DefaultErrorHandler errorHandler() {
            return new DefaultErrorHandler(new FixedBackOff(1000, FixedBackOff.UNLIMITED_ATTEMPTS));
        }
    }

    record Produce(int count, double hotPartnerShare, int poisonEveryN) {}

    private final KafkaTemplate<String, String> kafka;
    private final JdbcClient jdbc;
    private final Duration processing;
    private final AtomicInteger processed = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();

    Lab(KafkaTemplate<String, String> kafka, JdbcClient jdbc, @Value("${lab.processing-ms}") long processingMs) {
        this.kafka = kafka;
        this.jdbc = jdbc;
        this.processing = Duration.ofMillis(processingMs);
    }

    @PostMapping("/lab/produce")
    void produce(@RequestBody Produce p) {
        var random = ThreadLocalRandom.current();
        for (int i = 1; i <= p.count(); i++) {
            String partner = random.nextDouble() < p.hotPartnerShare() ? "tiktok-like" : "partner-" + random.nextInt(20);
            String value = p.poisonEveryN() > 0 && i % p.poisonEveryN() == 0 ? POISON : UUID.randomUUID().toString();
            kafka.send(TOPIC, partner, value);
        }
        kafka.flush();
    }

    @KafkaListener(topics = TOPIC, groupId = "lab")
    void consume(String value, @org.springframework.messaging.handler.annotation.Header("kafka_receivedMessageKey") String partner)
            throws InterruptedException {
        if (POISON.equals(value)) {
            failed.incrementAndGet();
            throw new IllegalArgumentException("Cannot parse order");
        }
        Thread.sleep(processing);
        jdbc.sql("INSERT INTO processed_order (order_id, partner) VALUES (?, ?)").params(value, partner).update();
        processed.incrementAndGet();
    }

    @GetMapping("/lab/stats")
    Map<String, Integer> stats() {
        return Map.of("processed", processed.get(), "failedAttempts", failed.get());
    }
}
