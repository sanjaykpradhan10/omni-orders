package com.glow.partnergateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.glow.testkit.KafkaProbe;
import com.glow.testkit.StubServer;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
class PartnerFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    static final StubServer partners = new StubServer();

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        registry.add("services.simulators", partners::url);
    }

    @LocalServerPort
    int port;

    KafkaProbe probe() {
        return new KafkaProbe(kafka.getBootstrapServers());
    }

    int webhook(String partner, String header, String value, String body) {
        return RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultStatusHandler(s -> true, (request, response) -> {}).build()
                .post().uri("/webhooks/{p}", partner).header(header, value)
                .header("Content-Type", "application/json").body(body)
                .retrieve().toBodilessEntity().getStatusCode().value();
    }

    static String sign(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("local-tiktok-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    static String tiktok(String id) {
        return """
                {"data":{"id":"%s","buyer":{"member_id":"M1"},"items":[{"sku":"LIP-01","qty":2,"unit_price":20.00}]}}"""
                .formatted(id);
    }

    @Test
    void aSignedTikTokWebhookBecomesACanonicalOrder() throws Exception {
        String body = tiktok("TT-1");

        assertThat(webhook("tiktok-like", "X-Signature", sign(body), body)).isEqualTo(202);

        probe().await("orders.received", v -> v.contains("\"TT-1\"") && v.contains("\"tiktok-like\""));
    }

    @Test
    void aBadSignatureIsRefused() {
        assertThat(webhook("tiktok-like", "X-Signature", "00", tiktok("TT-2"))).isEqualTo(401);
    }

    @Test
    void uberEatsAndRegionalPayloadsBecomeTheSameModel() {
        assertThat(webhook("ubereats-like", "Authorization", "Bearer local-ubereats-token",
                """
                {"orderId":"UE-1","memberId":"M2","sku":"SER-01","qty":1,"total":35.00}""")).isEqualTo(202);
        assertThat(webhook("regional", "X-Api-Key", "local-regional-key",
                """
                {"ref":"RG-1","customer":"M3","product":"MAS-01","count":1,"amount":18.00}""")).isEqualTo(202);

        probe().await("orders.received", v -> v.contains("\"UE-1\"") && v.contains("\"SER-01\""));
        probe().await("orders.received", v -> v.contains("\"RG-1\"") && v.contains("\"MAS-01\""));
    }

    @Test
    void statusChangesGoBackToThePartnerInItsOwnWords() throws Exception {
        String body = tiktok("TT-3");
        webhook("tiktok-like", "X-Signature", sign(body), body);

        probe().send("orders.status-changed", "x", """
                {"eventId":"%s","eventType":"OrderStatusChanged","occurredAt":"2027-01-01T00:00:00Z",\
                "aggregateId":"x","schemaVersion":1,"payload":{"orderId":"x","channel":"tiktok-like",\
                "channelOrderId":"TT-3","memberId":"M1","status":"SHIPPED","total":40.00}}"""
                .formatted(java.util.UUID.randomUUID()));

        await().untilAsserted(() -> assertThat(partners.requests("POST", "/partners/tiktok-like/status"))
                .anySatisfy(r -> assertThat(r.body()).contains("TT-3", "IN_TRANSIT")));
    }
}
