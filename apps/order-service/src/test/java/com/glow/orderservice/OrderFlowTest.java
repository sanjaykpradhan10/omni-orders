package com.glow.orderservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.glow.testkit.KafkaProbe;
import com.glow.testkit.StubServer;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class OrderFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    static final StubServer downstream = new StubServer();

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        registry.add("services.inventory", downstream::url);
        registry.add("services.simulators", downstream::url);
    }

    @LocalServerPort
    int port;

    @BeforeEach
    void happyDownstream() {
        downstream.reset();
        downstream.respondWith(r -> ok(r));
    }

    static StubServer.Response ok(StubServer.Request r) {
        if (r.path().equals("/payments/holds")) {
            return new StubServer.Response(200, "{\"authId\":\"AUTH-1\"}");
        }
        if (r.path().equals("/oms/orders")) {
            return new StubServer.Response(200, "{\"omsOrderId\":\"OMS-1\"}");
        }
        return new StubServer.Response(200, "{}");
    }

    KafkaProbe probe() {
        return new KafkaProbe(kafka.getBootstrapServers());
    }

    void receive(String orderId) {
        probe().send("orders.received", orderId, """
                {"eventId":"%s","eventType":"OrderReceived","occurredAt":"2027-01-01T00:00:00Z",\
                "aggregateId":"%s","schemaVersion":1,"payload":{"orderId":"%s","channel":"tiktok-like",\
                "channelOrderId":"TT-%s","memberId":"M1","lines":[{"sku":"LIP-01","quantity":2,"unitPrice":20.00}]}}"""
                .formatted(java.util.UUID.randomUUID(), orderId, orderId, orderId));
    }

    String status(String orderId) {
        return RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultStatusHandler(s -> true, (request, response) -> {}).build()
                .get().uri("/orders/{id}", orderId).retrieve().body(Map.class).get("status") + "";
    }

    void awaitStatus(String orderId, String expected) {
        await().untilAsserted(() -> assertThat(status(orderId)).isEqualTo(expected));
    }

    void awaitPublished(String orderId, String status) {
        probe().await("orders.status-changed",
                v -> v.contains("\"" + orderId + "\"") && v.contains("\"" + status + "\""));
    }

    @Test
    void aReceivedOrderIsReservedHeldAndSentToTheOms() {
        receive("ORD-1");

        awaitStatus("ORD-1", "OMS_ACCEPTED");
        awaitPublished("ORD-1", "CONFIRMED");
        assertThat(downstream.requests("POST", "/reservations")).isNotEmpty();
        assertThat(downstream.requests("POST", "/payments/holds")).hasSize(1);
        assertThat(downstream.requests("POST", "/oms/orders")).hasSize(1);
    }

    @Test
    void aShipmentCapturesPaymentAndEmailsTheMember() {
        receive("ORD-2");
        awaitStatus("ORD-2", "OMS_ACCEPTED");

        probe().send("oms.shipments", "ORD-2", """
                {"eventId":"%s","eventType":"Shipment","occurredAt":"2027-01-01T00:00:00Z",\
                "aggregateId":"ORD-2","schemaVersion":1,"payload":{"orderId":"ORD-2"}}"""
                .formatted(java.util.UUID.randomUUID()));

        awaitStatus("ORD-2", "SHIPPED");
        awaitPublished("ORD-2", "SHIPPED");
        assertThat(downstream.requests("POST", "/payments/AUTH-1/capture")).hasSize(1);
        probe().await("notifications.outbound", v -> v.contains("order-shipped"));
    }

    @Test
    void anOmsRejectionCancelsAndReleasesEverything() {
        downstream.respondWith(r -> r.path().equals("/oms/orders") ? new StubServer.Response(422, "{}") : ok(r));

        receive("ORD-3");

        awaitStatus("ORD-3", "CANCELLED");
        assertThat(downstream.requests("POST", "/payments/AUTH-1/release")).hasSize(1);
        assertThat(downstream.requests("POST", "/reservations/ORD-3/release")).hasSize(1);
    }

    @Test
    void soldOutStockCancelsBeforePayment() {
        downstream.respondWith(r -> r.path().equals("/reservations") ? new StubServer.Response(409, "{}") : ok(r));

        receive("ORD-4");

        awaitStatus("ORD-4", "CANCELLED");
        assertThat(downstream.requests("POST", "/payments/holds")).isEmpty();
    }
}
