package com.glow.simulators;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.glow.testkit.KafkaProbe;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class SimulatorApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @LocalServerPort
    int port;

    RestClient http() {
        return RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultStatusHandler(status -> true, (request, response) -> {})
                .build();
    }

    @AfterEach
    void clearChaos() {
        http().delete().uri("/chaos").retrieve().toBodilessEntity();
    }

    Map<?, ?> post(String uri, Object body) {
        return http().post().uri(uri).body(body).retrieve().body(Map.class);
    }

    List<?> list(String uri) {
        return http().get().uri(uri).retrieve().body(List.class);
    }

    int status(String uri) {
        return http().get().uri(uri).retrieve().toBodilessEntity().getStatusCode().value();
    }

    @Test
    void holdsAndCapturesPayment() {
        var hold = post("/payments/holds", Map.of("orderRef", "P-1", "amount", 10));
        http().post().uri("/payments/{id}/capture", hold.get("authId")).retrieve().toBodilessEntity();

        assertThat(list("/payments/holds?orderRef=P-1")).singleElement()
                .extracting("status").isEqualTo("CAPTURED");
    }

    @Test
    void omsCreatesASecondOrderForARepeatedReference() {
        post("/oms/orders", Map.of("clientReference", "O-1"));
        post("/oms/orders", Map.of("clientReference", "O-1"));

        assertThat(list("/oms/orders?clientReference=O-1")).hasSize(2);
    }

    @Test
    void omsCanRejectAnOrder() {
        post("/chaos", Map.of("target", "oms", "mode", "REJECT"));

        int code = http().post().uri("/oms/orders").body(Map.of("clientReference", "O-2"))
                .retrieve().toBodilessEntity().getStatusCode().value();

        assertThat(code).isEqualTo(422);
    }

    @Test
    void shippingAnOmsOrderPublishesAShipment() {
        var order = post("/oms/orders", Map.of("clientReference", "O-3"));

        http().post().uri("/oms/orders/{id}/ship", order.get("omsOrderId")).retrieve().toBodilessEntity();

        new KafkaProbe(kafka.getBootstrapServers()).await("oms.shipments", value -> value.contains("\"O-3\""));
    }

    @Test
    void onlyTheLegacyDirectoryKnowsOldMembers() {
        assertThat(status("/members/recent/M-OLD")).isEqualTo(404);
        assertThat(status("/members/legacy/M-OLD")).isEqualTo(200);
        assertThat(status("/members/recent/M1")).isEqualTo(200);
    }

    @Test
    void sinkRecordsOneNotificationPerDedupeKey() {
        var probe = new KafkaProbe(kafka.getBootstrapServers());
        String event = """
                {"eventId":"00000000-0000-0000-0000-000000000001","eventType":"Notification",\
                "occurredAt":"2027-01-01T00:00:00Z","aggregateId":"k1","schemaVersion":1,\
                "payload":{"dedupeKey":"k1","template":"shipped","memberId":"M1"}}""";

        probe.send("notifications.outbound", "k1", event);
        probe.send("notifications.outbound", "k1", event);
        probe.send("notifications.outbound", "k2", event.replace("\"k1\"", "\"k2\""));

        await().untilAsserted(() -> assertThat(list("/notifications")).hasSize(2));
    }
}
