package com.glow.rewardsservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.glow.testkit.KafkaProbe;
import com.glow.testkit.StubServer;
import java.util.Map;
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
class SpendAndGetTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    static final StubServer directory = new StubServer();

    static {
        directory.respondWith(r -> r.path().endsWith("/M-OLD")
                ? new StubServer.Response(404, "{}")
                : new StubServer.Response(200, "{\"memberId\":\"x\",\"goodStanding\":true}"));
    }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        registry.add("services.simulators", directory::url);
    }

    @LocalServerPort
    int port;

    RestClient http() {
        return RestClient.create("http://localhost:" + port);
    }

    KafkaProbe probe() {
        return new KafkaProbe(kafka.getBootstrapServers());
    }

    String graphql(String query) {
        return http().post().uri("/graphql").body(Map.of("query", query)).retrieve().body(String.class);
    }

    String enroll(String memberId) {
        return graphql("mutation { enroll(memberId: \"%s\", offerId: \"SPEND100\") { enrollmentId status trackedSpend payoutStatus } }"
                .formatted(memberId));
    }

    String eligibility(String memberId) {
        return graphql("{ eligibility(memberId: \"%s\", offerId: \"SPEND100\") { eligible reason } }".formatted(memberId));
    }

    String enrollment(String memberId) {
        return graphql("{ enrollment(memberId: \"%s\", offerId: \"SPEND100\") { trackedSpend payoutStatus } }".formatted(memberId));
    }

    void orderStatus(String memberId, String status, String total) {
        probe().send("orders.status-changed", memberId, """
                {"eventId":"%s","eventType":"OrderStatusChanged","occurredAt":"2027-01-01T00:00:00Z",\
                "aggregateId":"o","schemaVersion":1,"payload":{"orderId":"o","channel":"regional",\
                "channelOrderId":"r","memberId":"%s","status":"%s","total":%s}}"""
                .formatted(java.util.UUID.randomUUID(), memberId, status, total));
    }

    @Test
    void audienceMembersAreEligibleAndOthersAreNot() {
        assertThat(eligibility("M1")).contains("\"eligible\":true");
        assertThat(eligibility("M9")).contains("\"eligible\":false");
    }

    @Test
    void aMemberUnknownToTheRecentDirectoryCannotEnroll() {
        assertThat(enroll("M-OLD")).contains("errors", "MEMBER_NOT_FOUND");
    }

    @Test
    void spendThenReturnThenPayout() {
        assertThat(enroll("M1")).contains("\"status\":\"ENROLLED\"");
        probe().await("notifications.outbound", v -> v.contains("enrollment-welcome"));

        orderStatus("M1", "CONFIRMED", "90.00");
        orderStatus("M1", "CONFIRMED", "40.00");
        orderStatus("M1", "RETURNED", "20.00");
        await().untilAsserted(() -> assertThat(enrollment("M1")).contains("\"trackedSpend\":110"));

        http().post().uri("/payouts/run?asOf=2027-12-31").retrieve().toBodilessEntity();
        String request = probe().await("rewards.payout-requests", v -> v.contains("\"M1\""));
        assertThat(request).contains("15");

        String enrollmentId = request.replaceAll(".*\"enrollmentId\":\"([^\"]+)\".*", "$1");
        probe().send("rewards.payout-results", enrollmentId, """
                {"eventId":"%s","eventType":"PayoutResult","occurredAt":"2027-01-01T00:00:00Z",\
                "aggregateId":"%s","schemaVersion":1,"payload":{"enrollmentId":"%s","status":"PAID"}}"""
                .formatted(java.util.UUID.randomUUID(), enrollmentId, enrollmentId));

        await().untilAsserted(() -> assertThat(enrollment("M1")).contains("\"payoutStatus\":\"PAID\""));
    }
}
