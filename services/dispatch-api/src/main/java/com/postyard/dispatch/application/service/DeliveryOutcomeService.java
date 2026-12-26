package com.postyard.dispatch.application.service;

import com.postyard.dispatch.application.port.in.ApplyDeliveryOutcomeUseCase;
import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.application.port.out.TransactionPort;
import com.postyard.dispatch.domain.model.AttemptOutcome;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.RealtimeEvent;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class DeliveryOutcomeService implements ApplyDeliveryOutcomeUseCase {

    private final MessageRepositoryPort messageRepository;
    private final RealtimeStreamPort realtimeStream;
    private final DispatchMetricsPort metrics;
    private final TransactionPort transactionPort;
    private final Clock clock;

    public DeliveryOutcomeService(
            MessageRepositoryPort messageRepository,
            RealtimeStreamPort realtimeStream,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock
    ) {
        this.messageRepository = Objects.requireNonNull(messageRepository);
        this.realtimeStream = Objects.requireNonNull(realtimeStream);
        this.metrics = Objects.requireNonNull(metrics);
        this.transactionPort = Objects.requireNonNull(transactionPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public void apply(DeliveryOutcomeEvent outcome) {
        Objects.requireNonNull(outcome, "outcome must not be null");
        Instant now = clock.instant();

        Message updated = transactionPort.executeInTransaction(() -> {
            Optional<Message> found = messageRepository.findById(outcome.messageId());
            if (found.isEmpty()) {
                return null;
            }

            if (outcome.outcomeType() != DeliveryOutcomeType.PROCESSING) {
                AttemptOutcome attemptOutcome = outcome.outcomeType() == DeliveryOutcomeType.SENT
                        ? AttemptOutcome.SENT
                        : AttemptOutcome.FAILED;
                DeliveryAttempt attempt = new DeliveryAttempt(
                        UUID.randomUUID(),
                        outcome.messageId(),
                        outcome.attemptNumber(),
                        outcome.workerId(),
                        outcome.correlationId(),
                        attemptOutcome,
                        outcome.errorMessage(),
                        outcome.durationMs(),
                        outcome.occurredAt()
                );
                messageRepository.saveDeliveryAttemptIfAbsent(attempt);
            }

            Message message = found.get();
            boolean transitioned = message.applyDeliveryOutcome(outcome, now);
            if (!transitioned) {
                return null;
            }
            return messageRepository.save(message);
        });

        if (updated != null) {
            metrics.recordOutcome(outcome.outcomeType());
            realtimeStream.broadcast(RealtimeEvent.fromMessage(
                    "MESSAGE_" + updated.getStatus().name(),
                    updated,
                    now
            ));
        }
    }
}
