package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
public class MessageJpaEntity {

    @Id
    private UUID id;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Column(name = "idempotency_key", unique = true, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, length = 255)
    private String recipient;

    @Column(nullable = false, length = 200)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "simulate_failure", nullable = false)
    private boolean simulateFailure;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private MessageStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "worker_id", length = 128)
    private String workerId;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected MessageJpaEntity() {
    }

    public static MessageJpaEntity fromDomain(Message message) {
        MessageJpaEntity entity = new MessageJpaEntity();
        entity.id = message.getId();
        entity.version = message.getVersion();
        entity.correlationId = message.getCorrelationId();
        entity.idempotencyKey = message.getIdempotencyKey();
        entity.recipient = message.getRecipient();
        entity.subject = message.getSubject();
        entity.body = message.getBody();
        entity.simulateFailure = message.isSimulateFailure();
        entity.status = message.getStatus();
        entity.attemptCount = message.getAttemptCount();
        entity.maxAttempts = message.getMaxAttempts();
        entity.workerId = message.getWorkerId();
        entity.lastError = message.getLastError();
        entity.nextRetryAt = message.getNextRetryAt();
        entity.createdAt = message.getCreatedAt();
        entity.updatedAt = message.getUpdatedAt();
        entity.sentAt = message.getSentAt();
        return entity;
    }

    public Message toDomain() {
        return new Message(
                id,
                version == null ? 0L : version,
                correlationId,
                idempotencyKey,
                recipient,
                subject,
                body,
                simulateFailure,
                status,
                attemptCount,
                maxAttempts,
                workerId,
                lastError,
                nextRetryAt,
                createdAt,
                updatedAt,
                sentAt
        );
    }

    public UUID getId() {
        return id;
    }
}
