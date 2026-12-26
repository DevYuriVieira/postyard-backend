package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.domain.model.AttemptOutcome;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_attempts")
public class DeliveryAttemptJpaEntity {

    @Id
    private UUID id;

    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "worker_id", nullable = false, length = 128)
    private String workerId;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AttemptOutcome outcome;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DeliveryAttemptJpaEntity() {
    }

    public DeliveryAttempt toDomain() {
        return new DeliveryAttempt(
                id,
                messageId,
                attemptNumber,
                workerId,
                correlationId,
                outcome,
                errorMessage,
                durationMs,
                createdAt
        );
    }
}
