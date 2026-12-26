package com.postyard.dispatch.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record OutboxEvent(
        UUID id,
        UUID aggregateId,
        String correlationId,
        String payloadJson,
        Instant publishedAt,
        Instant createdAt
) {
    public OutboxEvent {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(aggregateId, "aggregateId must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
        Objects.requireNonNull(payloadJson, "payloadJson must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public static OutboxEvent pending(UUID id, UUID aggregateId, String correlationId, String payloadJson, Instant now) {
        return new OutboxEvent(id, aggregateId, correlationId, payloadJson, null, now);
    }
}
