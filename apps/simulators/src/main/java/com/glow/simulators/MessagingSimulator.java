package com.glow.simulators;

import com.glow.events.EventEnvelope;
import com.glow.events.Notification;
import com.glow.events.PayoutRequest;
import com.glow.events.PayoutResult;
import com.glow.events.Topics;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The payout processor and the notification sink. Both drop repeats of the same key. */
@RestController
class MessagingSimulator {

    private static final Logger log = LoggerFactory.getLogger(MessagingSimulator.class);

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final Map<String, Notification> sent = new ConcurrentHashMap<>();
    private final Set<String> paid = ConcurrentHashMap.newKeySet();

    MessagingSimulator(KafkaTemplate<String, String> kafka, JsonMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    @KafkaListener(topics = Topics.NOTIFICATIONS)
    void notify(String message) {
        var notification = json.readValue(message, new TypeReference<EventEnvelope<Notification>>() {}).payload();
        if (sent.putIfAbsent(notification.dedupeKey(), notification) == null) {
            log.info("email sent: template {} to member {}", notification.template(), notification.memberId());
        }
    }

    @GetMapping("/notifications")
    List<Notification> notifications() {
        return List.copyOf(sent.values());
    }

    @KafkaListener(topics = Topics.PAYOUT_REQUESTS)
    void pay(String message) {
        var request = json.readValue(message, new TypeReference<EventEnvelope<PayoutRequest>>() {}).payload();
        if (paid.add(request.enrollmentId())) {
            log.info("paid {} to member {}", request.amount(), request.memberId());
        }
        var result = EventEnvelope.of("PayoutResult", request.enrollmentId(),
                new PayoutResult(request.enrollmentId(), "PAID"));
        kafka.send(Topics.PAYOUT_RESULTS, request.enrollmentId(), json.writeValueAsString(result)).join();
    }
}
