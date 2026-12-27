package com.postyard.dispatch.domain.model;

import com.postyard.dispatch.domain.exception.InvalidReplayStateException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class Message {

    private final UUID id;
    private final Long version;
    private String correlationId;
    private final String idempotencyKey;
    private final String recipient;
    private final String subject;
    private final String body;
    private boolean simulateFailure;
    private MessageStatus status;
    private int attemptCount;
    private int maxAttempts;
    private String workerId;
    private String lastError;
    private Instant nextRetryAt;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant sentAt;

    public Message(
            UUID id,
            Long version,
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
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.version = version;
        this.correlationId = Objects.requireNonNull(correlationId, "correlationId must not be null");
        this.idempotencyKey = idempotencyKey;
        this.recipient = Objects.requireNonNull(recipient, "recipient must not be null");
        this.subject = Objects.requireNonNull(subject, "subject must not be null");
        this.body = Objects.requireNonNull(body, "body must not be null");
        this.simulateFailure = simulateFailure;
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.attemptCount = attemptCount;
        this.maxAttempts = maxAttempts;
        this.workerId = workerId;
        this.lastError = lastError;
        this.nextRetryAt = nextRetryAt;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.sentAt = sentAt;
        if (attemptCount < 0) {
            throw new IllegalArgumentException("attemptCount must be >= 0");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
    }

    public static Message createNew(
            UUID id,
            String correlationId,
            String idempotencyKey,
            String recipient,
            String subject,
            String body,
            boolean simulateFailure,
            int maxAttempts,
            Instant now
    ) {
        return new Message(
                id,
                null,
                correlationId,
                idempotencyKey,
                recipient,
                subject,
                body,
                simulateFailure,
                MessageStatus.QUEUED,
                0,
                maxAttempts,
                null,
                null,
                null,
                now,
                now,
                null
        );
    }

    // Monotonic transition guard: terminal SENT and older attempts never regress state under at-least-once delivery.
    public boolean applyDeliveryOutcome(DeliveryOutcomeEvent outcome, Instant now) {
        Objects.requireNonNull(outcome, "outcome must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (this.status.isTerminal()) {
            return false;
        }
        if (outcome.attemptNumber() < this.attemptCount) {
            return false;
        }
        if (outcome.attemptNumber() == this.attemptCount
                && outcome.outcomeType() == DeliveryOutcomeType.PROCESSING
                && this.status != MessageStatus.QUEUED
                && this.status != MessageStatus.RETRY_SCHEDULED) {
            return false;
        }

        this.workerId = outcome.workerId();
        this.attemptCount = Math.max(this.attemptCount, outcome.attemptNumber());
        this.updatedAt = now;

        switch (outcome.outcomeType()) {
            case PROCESSING -> {
                this.status = MessageStatus.PROCESSING;
                this.nextRetryAt = null;
            }
            case SENT -> {
                this.status = MessageStatus.SENT;
                this.lastError = null;
                this.nextRetryAt = null;
                this.sentAt = outcome.occurredAt();
            }
            case RETRY_SCHEDULED -> {
                this.status = MessageStatus.RETRY_SCHEDULED;
                this.lastError = outcome.errorMessage();
                this.nextRetryAt = outcome.nextRetryAt();
            }
            case DEAD_LETTER -> {
                this.status = MessageStatus.DEAD_LETTER;
                this.lastError = outcome.errorMessage();
                this.nextRetryAt = null;
            }
        }
        return true;
    }

    // Preserve monotonic attemptCount on replay so UNIQUE(message_id, attempt_number) retains full audit history.
    public void replay(String replayCorrelationId, int additionalAttempts, Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.status != MessageStatus.DEAD_LETTER) {
            throw new InvalidReplayStateException(this.id, this.status);
        }
        if (additionalAttempts < 1) {
            throw new IllegalArgumentException("additionalAttempts must be >= 1");
        }
        if (replayCorrelationId != null && !replayCorrelationId.isBlank()) {
            this.correlationId = replayCorrelationId;
        }
        this.status = MessageStatus.QUEUED;
        this.simulateFailure = false;
        this.maxAttempts = this.attemptCount + additionalAttempts;
        this.workerId = null;
        this.lastError = null;
        this.nextRetryAt = null;
        this.updatedAt = now;
    }

    public int nextAttemptNumber() {
        return this.attemptCount + 1;
    }

    public boolean matchesIdempotentPayload(
            String candidateRecipient,
            String candidateSubject,
            String candidateBody,
            boolean candidateSimulateFailure
    ) {
        return this.recipient.equals(candidateRecipient)
                && this.subject.equals(candidateSubject)
                && this.body.equals(candidateBody)
                && this.simulateFailure == candidateSimulateFailure;
    }

    public UUID getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public boolean isSimulateFailure() {
        return simulateFailure;
    }

    public MessageStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public String getWorkerId() {
        return workerId;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getNextRetryAt() {
        return nextRetryAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
