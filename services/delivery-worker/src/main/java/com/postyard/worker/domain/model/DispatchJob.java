package com.postyard.worker.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record DispatchJob(
        UUID messageId,
        String correlationId,
        String recipient,
        String subject,
        String body,
        boolean simulateFailure,
        int attemptNumber,
        int maxAttempts,
        Instant createdAt
) {
    public DispatchJob {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
        Objects.requireNonNull(recipient, "recipient must not be null");
        Objects.requireNonNull(subject, "subject must not be null");
        Objects.requireNonNull(body, "body must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
    }

    public DispatchJob nextAttempt() {
        return new DispatchJob(
                messageId,
                correlationId,
                recipient,
                subject,
                body,
                simulateFailure,
                attemptNumber + 1,
                maxAttempts,
                createdAt
        );
    }

    public String deterministicMessageId() {
        return "<postyard-" + messageId + "-attempt-" + attemptNumber + "@postyard.local>";
    }
}
