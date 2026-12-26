package com.postyard.dispatch.application.service;

import com.postyard.dispatch.application.port.in.ReplayDeadLetterUseCase;
import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.application.port.out.JobPayloadSerializerPort;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.OutboxRepositoryPort;
import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.application.port.out.TransactionPort;
import com.postyard.dispatch.domain.exception.MessageNotFoundException;
import com.postyard.dispatch.domain.model.DispatchJobPayload;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.OutboxEvent;
import com.postyard.dispatch.domain.model.RealtimeEvent;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class ReplayDeadLetterService implements ReplayDeadLetterUseCase {

    private final MessageRepositoryPort messageRepository;
    private final OutboxRepositoryPort outboxRepository;
    private final JobPayloadSerializerPort payloadSerializer;
    private final RealtimeStreamPort realtimeStream;
    private final DispatchMetricsPort metrics;
    private final TransactionPort transactionPort;
    private final Clock clock;
    private final int replayAdditionalAttempts;

    public ReplayDeadLetterService(
            MessageRepositoryPort messageRepository,
            OutboxRepositoryPort outboxRepository,
            JobPayloadSerializerPort payloadSerializer,
            RealtimeStreamPort realtimeStream,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock,
            int replayAdditionalAttempts
    ) {
        this.messageRepository = Objects.requireNonNull(messageRepository);
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.payloadSerializer = Objects.requireNonNull(payloadSerializer);
        this.realtimeStream = Objects.requireNonNull(realtimeStream);
        this.metrics = Objects.requireNonNull(metrics);
        this.transactionPort = Objects.requireNonNull(transactionPort);
        this.clock = Objects.requireNonNull(clock);
        this.replayAdditionalAttempts = replayAdditionalAttempts;
    }

    @Override
    public Message replay(UUID messageId, String correlationId) {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Instant now = clock.instant();

        Message replayed = transactionPort.executeInTransaction(() -> {
            Message message = messageRepository.findById(messageId)
                    .orElseThrow(() -> new MessageNotFoundException(messageId));
            message.replay(correlationId, replayAdditionalAttempts, now);
            Message saved = messageRepository.save(message);
            String payloadJson = payloadSerializer.serialize(DispatchJobPayload.fromMessage(saved));
            outboxRepository.save(OutboxEvent.pending(
                    UUID.randomUUID(),
                    saved.getId(),
                    saved.getCorrelationId(),
                    payloadJson,
                    now
            ));
            return saved;
        });

        metrics.recordReplayed();
        realtimeStream.broadcast(RealtimeEvent.fromMessage("MESSAGE_REPLAYED", replayed, now));
        return replayed;
    }
}
