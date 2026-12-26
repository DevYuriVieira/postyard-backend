package com.postyard.dispatch.infrastructure.web.dto;

import com.postyard.dispatch.domain.model.AttemptOutcome;
import com.postyard.dispatch.domain.model.DeliveryAttempt;

import java.time.Instant;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        int attemptNumber,
        String workerId,
        String correlationId,
        AttemptOutcome outcome,
        String errorMessage,
        long durationMs,
        Instant createdAt
) {
    public static DeliveryAttemptResponse fromDomain(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.id(),
                attempt.attemptNumber(),
                attempt.workerId(),
                attempt.correlationId(),
                attempt.outcome(),
                attempt.errorMessage(),
                attempt.durationMs(),
                attempt.createdAt()
        );
    }
}
