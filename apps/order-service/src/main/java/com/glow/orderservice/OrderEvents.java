package com.glow.orderservice;

import com.glow.events.EventEnvelope;
import com.glow.events.Notification;
import com.glow.events.OrderStatus;
import com.glow.events.OrderStatusChanged;
import com.glow.events.Topics;
import java.util.UUID;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Publishes straight to Kafka, separately from the database write. */
@Component
class OrderEvents {

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;

    OrderEvents(KafkaTemplate<String, String> kafka, JsonMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    void statusChanged(OrderStore.Order order, OrderStatus status) {
        send(Topics.ORDER_STATUS_CHANGED, order.orderId(), "OrderStatusChanged",
                new OrderStatusChanged(order.orderId(), order.channel(), order.channelOrderId(),
                        order.memberId(), status, order.total()));
    }

    /** A new dedupe key every time, so the sink cannot spot a repeat. */
    void email(OrderStore.Order order, String template) {
        send(Topics.NOTIFICATIONS, order.orderId(), "Notification",
                new Notification(UUID.randomUUID().toString(), template, order.memberId()));
    }

    private <T> void send(String topic, String key, String type, T payload) {
        kafka.send(topic, key, json.writeValueAsString(EventEnvelope.of(type, key, payload))).join();
    }
}
