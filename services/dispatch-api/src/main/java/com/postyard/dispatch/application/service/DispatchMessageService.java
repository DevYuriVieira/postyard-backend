package com.postyard.dispatch.application.service;

import com.postyard.dispatch.application.port.in.DispatchBatchUseCase;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase;
import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.application.port.out.JobPayloadSerializerPort;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.OutboxRepositoryPort;
import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.application.port.out.TransactionPort;
import com.postyard.dispatch.domain.exception.DuplicateIdempotencyKeyException;
import com.postyard.dispatch.domain.exception.IdempotencyKeyPayloadMismatchException;
import com.postyard.dispatch.domain.exception.MessageNotFoundException;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.DispatchJobPayload;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.domain.model.OutboxEvent;
import com.postyard.dispatch.domain.model.RealtimeEvent;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class DispatchMessageService implements DispatchMessageUseCase, DispatchBatchUseCase, QueryMessagesUseCase {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_RECIPIENT_LENGTH = 255;

    private final MessageRepositoryPort messageRepository;
    private final OutboxRepositoryPort outboxRepository;
    private final JobPayloadSerializerPort payloadSerializer;
    private final RealtimeStreamPort realtimeStream;
    private final DispatchMetricsPort metrics;
    private final TransactionPort transactionPort;
    private final Clock clock;
    private final int defaultMaxAttempts;

    public DispatchMessageService(
            MessageRepositoryPort messageRepository,
            OutboxRepositoryPort outboxRepository,
            JobPayloadSerializerPort payloadSerializer,
            RealtimeStreamPort realtimeStream,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock,
            int defaultMaxAttempts
    ) {
        this.messageRepository = Objects.requireNonNull(messageRepository);
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.payloadSerializer = Objects.requireNonNull(payloadSerializer);
        this.realtimeStream = Objects.requireNonNull(realtimeStream);
        this.metrics = Objects.requireNonNull(metrics);
        this.transactionPort = Objects.requireNonNull(transactionPort);
        this.clock = Objects.requireNonNull(clock);
        this.defaultMaxAttempts = defaultMaxAttempts;
    }

    @Override
    public DispatchResult dispatch(DispatchMessageCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String normalizedKey = normalizeKey(command.idempotencyKey());
        String trimmedRecipient = command.recipient().trim();
        String trimmedSubject = command.subject().trim();
        Instant now = clock.instant();

        DispatchResult result;
        try {
            result = transactionPort.executeInTransaction(() -> {
                if (normalizedKey != null) {
                    Optional<Message> existing = messageRepository.findByIdempotencyKey(normalizedKey);
                    if (existing.isPresent()) {
                        verifyPayloadMatches(existing.get(), normalizedKey, trimmedRecipient, trimmedSubject, command);
                        return new DispatchResult(existing.get(), true);
                    }
                }

                Message message = Message.createNew(
                        UUID.randomUUID(),
                        command.correlationId(),
                        normalizedKey,
                        trimmedRecipient,
                        trimmedSubject,
                        command.body(),
                        command.simulateFailure(),
                        defaultMaxAttempts,
                        now
                );
                Message saved = messageRepository.save(message);
                String payloadJson = payloadSerializer.serialize(DispatchJobPayload.fromMessage(saved));
                outboxRepository.save(OutboxEvent.pending(
                        UUID.randomUUID(),
                        saved.getId(),
                        saved.getCorrelationId(),
                        payloadJson,
                        now
                ));
                return new DispatchResult(saved, false);
            });
        } catch (DuplicateIdempotencyKeyException ex) {
            // Concurrent request won the unique constraint race; return the winning message idempotently if payload matches.
            Message existing = messageRepository.findByIdempotencyKey(normalizedKey)
                    .orElseThrow(() -> ex);
            verifyPayloadMatches(existing, normalizedKey, trimmedRecipient, trimmedSubject, command);
            result = new DispatchResult(existing, true);
        }

        if (result.deduplicated()) {
            metrics.recordDeduplicated();
        } else {
            metrics.recordDispatched(1);
            realtimeStream.broadcast(RealtimeEvent.fromMessage("MESSAGE_QUEUED", result.message(), now));
        }
        return result;
    }

    @Override
    public List<Message> dispatchBatch(DispatchBatchCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Instant now = clock.instant();

        List<Message> savedMessages = transactionPort.executeInTransaction(() -> {
            List<Message> batch = new ArrayList<>(command.count());
            for (int index = 1; index <= command.count(); index++) {
                String indexedRecipient = buildBatchRecipient(command.recipient().trim(), index);
                String indexedSubject = "[" + index + "/" + command.count() + "] " + command.subject().trim();
                Message message = Message.createNew(
                        UUID.randomUUID(),
                        command.correlationId(),
                        null,
                        indexedRecipient,
                        indexedSubject,
                        command.body(),
                        command.simulateFailure(),
                        defaultMaxAttempts,
                        now
                );
                Message saved = messageRepository.save(message);
                String payloadJson = payloadSerializer.serialize(DispatchJobPayload.fromMessage(saved));
                outboxRepository.save(OutboxEvent.pending(
                        UUID.randomUUID(),
                        saved.getId(),
                        saved.getCorrelationId(),
                        payloadJson,
                        now
                ));
                batch.add(saved);
            }
            return List.copyOf(batch);
        });

        metrics.recordDispatched(savedMessages.size());
        for (Message message : savedMessages) {
            realtimeStream.broadcast(RealtimeEvent.fromMessage("MESSAGE_QUEUED", message, now));
        }
        return savedMessages;
    }

    @Override
    public MessagePage listMessages(MessageStatus status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return messageRepository.findAll(status, safePage, safeSize);
    }

    @Override
    public MessageDetail getMessageDetail(UUID messageId) {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new MessageNotFoundException(messageId));
        List<DeliveryAttempt> attempts = messageRepository.findAttemptsByMessageId(messageId);
        return new MessageDetail(message, attempts);
    }

    private static void verifyPayloadMatches(
            Message existing,
            String idempotencyKey,
            String recipient,
            String subject,
            DispatchMessageCommand command
    ) {
        if (!existing.matchesIdempotentPayload(recipient, subject, command.body(), command.simulateFailure())) {
            throw new IdempotencyKeyPayloadMismatchException(idempotencyKey);
        }
    }

    private static String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return key.trim();
    }

    private static String buildBatchRecipient(String recipient, int index) {
        int atIndex = recipient.indexOf('@');
        if (atIndex <= 0) {
            return recipient;
        }
        String localPart = recipient.substring(0, atIndex);
        String domainPart = recipient.substring(atIndex);
        String suffix = "+" + index;
        int maxLocalLength = MAX_RECIPIENT_LENGTH - domainPart.length() - suffix.length();
        if (maxLocalLength < 1) {
            return recipient;
        }
        String boundedLocal = localPart.length() > maxLocalLength
                ? localPart.substring(0, maxLocalLength)
                : localPart;
        return boundedLocal + suffix + domainPart;
    }
}
