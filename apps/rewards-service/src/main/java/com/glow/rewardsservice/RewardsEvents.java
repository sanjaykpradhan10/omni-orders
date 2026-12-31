package com.glow.rewardsservice;

import com.glow.events.EventEnvelope;
import com.glow.events.Notification;
import com.glow.events.PayoutRequest;
import com.glow.events.Topics;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class RewardsEvents {

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;

    RewardsEvents(KafkaTemplate<String, String> kafka, JsonMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    void email(String memberId, String template) {
        send(Topics.NOTIFICATIONS, memberId, "Notification",
                new Notification(UUID.randomUUID().toString(), template, memberId));
    }

    void payoutRequest(String enrollmentId, String memberId, BigDecimal amount) {
        send(Topics.PAYOUT_REQUESTS, enrollmentId, "PayoutRequest", new PayoutRequest(enrollmentId, memberId, amount));
    }

    private <T> void send(String topic, String key, String type, T payload) {
        kafka.send(topic, key, json.writeValueAsString(EventEnvelope.of(type, key, payload))).join();
    }
}
