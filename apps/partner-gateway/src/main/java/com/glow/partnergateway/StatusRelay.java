package com.glow.partnergateway;

import com.glow.events.EventEnvelope;
import com.glow.events.OrderStatus;
import com.glow.events.OrderStatusChanged;
import com.glow.events.Topics;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends our status changes back to the partner. Statuses are hard-coded, and one thread calls every
 * partner in turn, so a slow partner holds up the rest.
 */
@Component
class StatusRelay {

    private final JsonMapper json;
    private final RestClient partners;

    StatusRelay(JsonMapper json, @Value("${services.simulators}") String partnersUrl) {
        this.json = json;
        this.partners = RestClient.create(partnersUrl);
    }

    @KafkaListener(topics = Topics.ORDER_STATUS_CHANGED)
    void statusChanged(String message) {
        var change = json.readValue(message, new TypeReference<EventEnvelope<OrderStatusChanged>>() {}).payload();
        String status;
        if (change.channel().equals("tiktok-like")) {
            status = change.status() == OrderStatus.SHIPPED ? "IN_TRANSIT" : change.status().name();
        } else if (change.channel().equals("ubereats-like")) {
            status = change.status() == OrderStatus.CONFIRMED ? "accepted" : change.status().name().toLowerCase();
        } else if (change.channel().equals("regional")) {
            status = "R_" + change.status().name();
        } else {
            return;
        }
        partners.post().uri("/partners/{id}/status", change.channel())
                .body(Map.of("orderId", change.channelOrderId(), "status", status))
                .retrieve().toBodilessEntity();
    }
}
