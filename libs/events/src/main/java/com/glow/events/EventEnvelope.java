package com.glow.events;

import java.time.Instant;
import java.util.UUID;

/** Every Kafka message. The eventId identifies the event for deduplication. */
public record EventEnvelope<T>(
        UUID eventId, String eventType, Instant occurredAt, String aggregateId, int schemaVersion, T payload) {

    public static <T> EventEnvelope<T> of(String eventType, String aggregateId, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, Instant.now(), aggregateId, 1, payload);
    }
}
