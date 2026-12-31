package com.glow.laglab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "lab.processing-ms=0")
@Testcontainers
class LabTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @LocalServerPort
    int port;

    RestClient http() {
        return RestClient.create("http://localhost:" + port);
    }

    @Test
    void producedOrdersAreProcessed() {
        http().post().uri("/lab/produce").body(Map.of("count", 30, "hotPartnerShare", 0.9, "poisonEveryN", 0))
                .retrieve().toBodilessEntity();

        await().untilAsserted(() -> assertThat(http().get().uri("/lab/stats").retrieve().body(Map.class))
                .containsEntry("processed", 30));
    }
}
