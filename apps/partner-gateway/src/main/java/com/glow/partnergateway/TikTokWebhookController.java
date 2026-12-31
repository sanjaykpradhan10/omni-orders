package com.glow.partnergateway;

import com.glow.events.CanonicalOrder;
import com.glow.events.EventEnvelope;
import com.glow.events.Topics;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** TikTok-like: HMAC signature over the body, nested JSON. */
@RestController
class TikTokWebhookController {

    record Payload(Data data) {}

    record Data(String id, Buyer buyer, List<Item> items) {}

    record Buyer(String member_id) {}

    record Item(String sku, int qty, BigDecimal unit_price) {}

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final byte[] secret;

    TikTokWebhookController(KafkaTemplate<String, String> kafka, JsonMapper json,
            @Value("${partners.tiktok-secret}") String secret) {
        this.kafka = kafka;
        this.json = json;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    /** A repeated webhook becomes a second order: nothing checks the partner order ID. */
    @PostMapping("/webhooks/tiktok-like")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void receive(@RequestHeader("X-Signature") String signature, @RequestBody String body)
            throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret, "HmacSHA256"));
        String expected = HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        if (!MessageDigest.isEqual(expected.getBytes(), signature.getBytes())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        Data data = json.readValue(body, Payload.class).data();
        var lines = data.items().stream()
                .map(i -> new CanonicalOrder.Line(i.sku(), i.qty(), i.unit_price()))
                .toList();
        var order = new CanonicalOrder("ORD-" + UUID.randomUUID(), "tiktok-like", data.id(),
                data.buyer().member_id(), lines);
        var event = EventEnvelope.of("OrderReceived", order.orderId(), order);
        kafka.send(Topics.ORDERS_RECEIVED, order.orderId(), json.writeValueAsString(event)).join();
    }
}
