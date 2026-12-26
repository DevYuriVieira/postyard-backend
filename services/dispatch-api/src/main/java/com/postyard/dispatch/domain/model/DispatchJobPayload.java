package com.postyard.dispatch.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record DispatchJobPayload(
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
    public DispatchJobPayload {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
        Objects.requireNonNull(recipient, "recipient must not be null");
        Objects.requireNonNull(subject, "subject must not be null");
        Objects.requireNonNull(body, "body must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public static DispatchJobPayload fromMessage(Message message) {
        return new DispatchJobPayload(
                message.getId(),
                message.getCorrelationId(),
                message.getRecipient(),
                message.getSubject(),
                message.getBody(),
                message.isSimulateFailure(),
                message.nextAttemptNumber(),
                message.getMaxAttempts(),
                message.getUpdatedAt()
        );
    }
}
