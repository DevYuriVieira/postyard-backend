package com.postyard.dispatch.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record DeliveryAttempt(
        UUID id,
        UUID messageId,
        int attemptNumber,
        String workerId,
        String correlationId,
        AttemptOutcome outcome,
        String errorMessage,
        long durationMs,
        Instant createdAt
) {
    public DeliveryAttempt {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(workerId, "workerId must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
        Objects.requireNonNull(outcome, "outcome must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }
        if (durationMs < 0) {
            throw new IllegalArgumentException("durationMs must be >= 0");
        }
    }
}
