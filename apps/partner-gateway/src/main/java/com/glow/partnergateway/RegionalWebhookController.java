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

/** Regional marketplace: API key, its own field names. */
@RestController
class RegionalWebhookController {

    record Payload(String ref, String customer, String product, int count, BigDecimal amount) {}

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final String apiKey;

    RegionalWebhookController(KafkaTemplate<String, String> kafka, JsonMapper json,
            @Value("${partners.regional-api-key}") String apiKey) {
        this.kafka = kafka;
        this.json = json;
        this.apiKey = apiKey;
    }

    @PostMapping("/webhooks/regional")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void receive(@RequestHeader("X-Api-Key") String key, @RequestBody Payload payload) {
        if (!key.equals(apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        var unitPrice = payload.amount().divide(BigDecimal.valueOf(payload.count()), 2, RoundingMode.HALF_UP);
        var order = new CanonicalOrder("ORD-" + UUID.randomUUID(), "regional", payload.ref(),
                payload.customer(), List.of(new CanonicalOrder.Line(payload.product(), payload.count(), unitPrice)));
        var event = EventEnvelope.of("OrderReceived", order.orderId(), order);
        kafka.send(Topics.ORDERS_RECEIVED, order.orderId(), json.writeValueAsString(event)).join();
    }
}
