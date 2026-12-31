package com.glow.orderservice;

import com.glow.events.CanonicalOrder;
import com.glow.events.EventEnvelope;
import com.glow.events.Shipment;
import com.glow.events.Topics;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Kafka and HTTP entry points. */
@RestController
class OrderEndpoints {

    private final OrderOrchestrator orchestrator;
    private final OrderStore orders;
    private final JsonMapper json;

    OrderEndpoints(OrderOrchestrator orchestrator, OrderStore orders, JsonMapper json) {
        this.orchestrator = orchestrator;
        this.orders = orders;
        this.json = json;
    }

    @KafkaListener(topics = Topics.ORDERS_RECEIVED)
    void received(String message) {
        orchestrator.place(json.readValue(message, new TypeReference<EventEnvelope<CanonicalOrder>>() {}).payload());
    }

    @KafkaListener(topics = Topics.OMS_SHIPMENTS)
    void shipment(String message) {
        orchestrator.shipped(json.readValue(message, new TypeReference<EventEnvelope<Shipment>>() {}).payload().orderId());
    }

    @GetMapping("/orders/{orderId}")
    OrderStore.Order get(@PathVariable String orderId) {
        return orders.find(orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/orders")
    List<OrderStore.Order> search(@RequestParam String channelOrderId) {
        return orders.findByChannelOrderId(channelOrderId);
    }

    @PostMapping("/orders/{orderId}/return")
    void returnOrder(@PathVariable String orderId) {
        orchestrator.returned(orderId);
    }
}
