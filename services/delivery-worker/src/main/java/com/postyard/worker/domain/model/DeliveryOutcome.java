package com.postyard.worker.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record DeliveryOutcome(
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
    public DeliveryOutcome {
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

    public static DeliveryOutcome processing(DispatchJob job, String workerId, Instant occurredAt) {
        return new DeliveryOutcome(
                job.messageId(),
                job.correlationId(),
                workerId,
                DeliveryOutcomeType.PROCESSING,
                job.attemptNumber(),
                null,
                0L,
                null,
                occurredAt
        );
    }

    public static DeliveryOutcome sent(DispatchJob job, String workerId, long durationMs, Instant occurredAt) {
        return new DeliveryOutcome(
                job.messageId(),
                job.correlationId(),
                workerId,
                DeliveryOutcomeType.SENT,
                job.attemptNumber(),
                null,
                durationMs,
                null,
                occurredAt
        );
    }

    public static DeliveryOutcome retryScheduled(
            DispatchJob job,
            String workerId,
            String errorMessage,
            long durationMs,
            Instant nextRetryAt,
            Instant occurredAt
    ) {
        return new DeliveryOutcome(
                job.messageId(),
                job.correlationId(),
                workerId,
                DeliveryOutcomeType.RETRY_SCHEDULED,
                job.attemptNumber(),
                errorMessage,
                durationMs,
                nextRetryAt,
                occurredAt
        );
    }

    public static DeliveryOutcome deadLetter(
            DispatchJob job,
            String workerId,
            String errorMessage,
            long durationMs,
            Instant occurredAt
    ) {
        return new DeliveryOutcome(
                job.messageId(),
                job.correlationId(),
                workerId,
                DeliveryOutcomeType.DEAD_LETTER,
                job.attemptNumber(),
                errorMessage,
                durationMs,
                null,
                occurredAt
        );
    }
}
