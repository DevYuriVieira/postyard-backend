package com.postyard.dispatch.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record DeliveryOutcomeEvent(
        UUID messageId,
        String correlationId,
        String workerId,
        DeliveryOutcomeType outcomeType,
        int attemptNumber,
        String errorMessage,
        long durationMs,
        Instant nextRetryAt,
        Instant occurredAt
) {
    public DeliveryOutcomeEvent {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
        Objects.requireNonNull(workerId, "workerId must not be null");
        Objects.requireNonNull(outcomeType, "outcomeType must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }
        if (durationMs < 0) {
            throw new IllegalArgumentException("durationMs must be >= 0");
        }
    }
}
