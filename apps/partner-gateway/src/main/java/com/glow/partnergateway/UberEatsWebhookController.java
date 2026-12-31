package com.glow.partnergateway;

import com.glow.events.CanonicalOrder;
import com.glow.events.EventEnvelope;
import com.glow.events.Topics;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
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

/** UberEats-like: bearer token, flat JSON, one line per order, total instead of unit price. */
@RestController
class UberEatsWebhookController {

    record Payload(String orderId, String memberId, String sku, int qty, BigDecimal total) {}

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final String token;

    UberEatsWebhookController(KafkaTemplate<String, String> kafka, JsonMapper json,
            @Value("${partners.ubereats-token}") String token) {
        this.kafka = kafka;
        this.json = json;
        this.token = token;
    }

    @PostMapping("/webhooks/ubereats-like")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void receive(@RequestHeader("Authorization") String authorization, @RequestBody Payload payload) {
        if (!authorization.equals("Bearer " + token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        var unitPrice = payload.total().divide(BigDecimal.valueOf(payload.qty()), 2, RoundingMode.HALF_UP);
        var order = new CanonicalOrder("ORD-" + UUID.randomUUID(), "ubereats-like", payload.orderId(),
                payload.memberId(), List.of(new CanonicalOrder.Line(payload.sku(), payload.qty(), unitPrice)));
        var event = EventEnvelope.of("OrderReceived", order.orderId(), order);
        kafka.send(Topics.ORDERS_RECEIVED, order.orderId(), json.writeValueAsString(event)).join();
    }
}
