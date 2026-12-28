package com.postyard.dispatch.domain.model;

import java.time.Instant;
import java.util.UUID;

public record RealtimeEvent(
        String eventType,
        UUID messageId,
        String correlationId,
        MessageStatus status,
        String workerId,
        int attemptCount,
        int maxAttempts,
        String lastError,
        Instant nextRetryAt,
        Instant timestamp
) {
    public static RealtimeEvent fromMessage(String eventType, Message message, Instant timestamp) {
        return new RealtimeEvent(
                eventType,
                message.getId(),
                message.getCorrelationId(),
                message.getStatus(),
                message.getWorkerId(),
                message.getAttemptCount(),
                message.getMaxAttempts(),
                message.getLastError(),
                message.getNextRetryAt(),
                timestamp
        );
    }
}
