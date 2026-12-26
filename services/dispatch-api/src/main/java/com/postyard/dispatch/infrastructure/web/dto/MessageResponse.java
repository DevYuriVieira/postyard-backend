package com.postyard.dispatch.infrastructure.web.dto;

import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;

import java.time.Instant;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        String correlationId,
        String idempotencyKey,
        String recipient,
        String subject,
        String body,
        boolean simulateFailure,
        MessageStatus status,
        int attemptCount,
        int maxAttempts,
        String workerId,
        String lastError,
        Instant nextRetryAt,
        Instant createdAt,
        Instant updatedAt,
        Instant sentAt
) {
    public static MessageResponse fromDomain(Message message) {
        return new MessageResponse(
                message.getId(),
                message.getCorrelationId(),
                message.getIdempotencyKey(),
                message.getRecipient(),
                message.getSubject(),
                message.getBody(),
                message.isSimulateFailure(),
                message.getStatus(),
                message.getAttemptCount(),
                message.getMaxAttempts(),
                message.getWorkerId(),
                message.getLastError(),
                message.getNextRetryAt(),
                message.getCreatedAt(),
                message.getUpdatedAt(),
                message.getSentAt()
        );
    }
}
