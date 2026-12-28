package com.postyard.dispatch.application;

import com.postyard.dispatch.application.port.in.DispatchBatchUseCase.DispatchBatchCommand;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase.DispatchMessageCommand;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase.DispatchResult;
import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.application.port.out.JobPayloadSerializerPort;
import com.postyard.dispatch.application.port.out.JobStreamPublisherPort;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.OutboxRepositoryPort;
import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.application.port.out.TransactionPort;
import com.postyard.dispatch.application.service.DeliveryOutcomeService;
import com.postyard.dispatch.application.service.DispatchMessageService;
import com.postyard.dispatch.application.service.OutboxRelayService;
import com.postyard.dispatch.application.service.ReplayDeadLetterService;
import com.postyard.dispatch.domain.exception.DuplicateIdempotencyKeyException;
import com.postyard.dispatch.domain.exception.IdempotencyKeyPayloadMismatchException;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.domain.model.OutboxEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServicesTest {

    private static final Instant NOW = Instant.parse("2026-12-26T15:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private MessageRepositoryPort messageRepository;
    @Mock
    private OutboxRepositoryPort outboxRepository;
    @Mock
    private JobPayloadSerializerPort payloadSerializer;
    @Mock
    private JobStreamPublisherPort jobStreamPublisher;
    @Mock
    private RealtimeStreamPort realtimeStream;
    @Mock
    private DispatchMetricsPort metrics;

    private final TransactionPort directTransaction = new TransactionPort() {
        @Override
        public <T> T executeInTransaction(Supplier<T> action) {
            return action.get();
        }

        @Override
        public void executeInTransaction(Runnable action) {
            action.run();
        }
    };

    private DispatchMessageService dispatchService;
    private OutboxRelayService outboxRelayService;
    private DeliveryOutcomeService outcomeService;
    private ReplayDeadLetterService replayService;

    @BeforeEach
    void setUp() {
        lenient().when(payloadSerializer.serialize(any())).thenReturn("{\"job\":true}");
        lenient().when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));
        dispatchService = new DispatchMessageService(
                messageRepository, outboxRepository, payloadSerializer, realtimeStream, metrics, directTransaction, FIXED_CLOCK, 3
        );
        outboxRelayService = new OutboxRelayService(
                outboxRepository, jobStreamPublisher, metrics, directTransaction, FIXED_CLOCK
        );
        outcomeService = new DeliveryOutcomeService(
                messageRepository, realtimeStream, metrics, directTransaction, FIXED_CLOCK
        );
        replayService = new ReplayDeadLetterService(
                messageRepository, outboxRepository, payloadSerializer, realtimeStream, metrics, directTransaction, FIXED_CLOCK, 3
        );
    }

    @Test
    void shouldDeduplicateDispatchWhenIdempotencyKeyExists() {
        Message existing = Message.createNew(
                UUID.randomUUID(), "corr-old", "key-1", "a@b.com", "Hi", "Body", false, 3, NOW
        );
        when(messageRepository.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

        DispatchResult result = dispatchService.dispatch(
                new DispatchMessageCommand("a@b.com", "Hi", "Body", false, "key-1", "corr-new")
        );

        assertThat(result.deduplicated()).isTrue();
        assertThat(result.message().getId()).isEqualTo(existing.getId());
        verify(outboxRepository, never()).save(any());
        verify(metrics).recordDeduplicated();
    }

    @Test
    void shouldPersistBatchAndOutboxEventsAtomically() {
        List<Message> batch = dispatchService.dispatchBatch(
                new DispatchBatchCommand("load@postyard.local", "Chaos", "Body", 3, false, "corr-batch")
        );

        assertThat(batch).hasSize(3);
        assertThat(batch.get(0).getRecipient()).isEqualTo("load+1@postyard.local");
        assertThat(batch.get(2).getSubject()).isEqualTo("[3/3] Chaos");
        verify(outboxRepository, times(3)).save(any(OutboxEvent.class));
        verify(metrics).recordDispatched(3);
    }

    @Test
    void shouldBoundBatchRecipientWithinColumnLengthForMaxLengthAddress() {
        String maxLengthRecipient = "a".repeat(243) + "@example.com";
        List<Message> batch = dispatchService.dispatchBatch(
                new DispatchBatchCommand(maxLengthRecipient, "Chaos", "Body", 10, false, "corr-max")
        );

        assertThat(batch).hasSize(10);
        assertThat(batch).allSatisfy(msg -> {
            assertThat(msg.getRecipient().length()).isLessThanOrEqualTo(255);
            assertThat(msg.getRecipient()).endsWith("@example.com");
        });
        assertThat(batch.get(9).getRecipient()).contains("+10@example.com");
    }

    @Test
    void shouldCommitAlreadyRelayedOutboxEventsWhenSecondPublishFails() {
        OutboxEvent first = OutboxEvent.pending(UUID.randomUUID(), UUID.randomUUID(), "c1", "{}", NOW);
        OutboxEvent second = OutboxEvent.pending(UUID.randomUUID(), UUID.randomUUID(), "c2", "{}", NOW);
        when(outboxRepository.claimUnpublishedBatch(10)).thenReturn(List.of(first, second));
        when(jobStreamPublisher.publish(first)).thenReturn("1-0");
        when(jobStreamPublisher.publish(second)).thenThrow(new IllegalStateException("Redis unavailable"));

        int relayed = outboxRelayService.relayPending(10);

        assertThat(relayed).isEqualTo(1);
        verify(outboxRepository).markPublished(first.id(), NOW);
        verify(outboxRepository, never()).markPublished(second.id(), NOW);
        verify(metrics).recordOutboxRelayed(1);
    }

    @Test
    void shouldPersistAttemptAndBroadcastOnSentOutcome() {
        Message message = Message.createNew(
                UUID.randomUUID(), "corr-1", null, "a@b.com", "Hi", "Body", false, 3, NOW
        );
        when(messageRepository.findById(message.getId())).thenReturn(Optional.of(message));

        outcomeService.apply(new DeliveryOutcomeEvent(
                message.getId(), "corr-1", "worker-1", DeliveryOutcomeType.SENT, 1, null, 33L, null, NOW
        ));

        assertThat(message.getStatus()).isEqualTo(MessageStatus.SENT);
        verify(messageRepository).saveDeliveryAttemptIfAbsent(any(DeliveryAttempt.class));
        verify(realtimeStream).broadcast(any());
        verify(metrics).recordOutcome(DeliveryOutcomeType.SENT);
    }

    @Test
    void shouldEnqueueNewOutboxEventOnDeadLetterReplay() {
        Message message = Message.createNew(
                UUID.randomUUID(), "corr-1", null, "a@b.com", "Hi", "Body", true, 3, NOW
        );
        message.applyDeliveryOutcome(new DeliveryOutcomeEvent(
                message.getId(), "corr-1", "worker-1", DeliveryOutcomeType.DEAD_LETTER, 3, "Boom", 15L, null, NOW
        ), NOW);
        when(messageRepository.findById(message.getId())).thenReturn(Optional.of(message));

        Message replayed = replayService.replay(message.getId(), "corr-replay");

        assertThat(replayed.getStatus()).isEqualTo(MessageStatus.QUEUED);
        verify(outboxRepository).save(any(OutboxEvent.class));
        verify(metrics).recordReplayed();
    }

    @Test
    void shouldRecoverIdempotentlyWhenConcurrentInsertHitsUniqueKeyRace() {
        Message winner = Message.createNew(
                UUID.randomUUID(), "corr-win", "race-key", "a@b.com", "Hi", "Body", false, 3, NOW
        );
        when(messageRepository.findByIdempotencyKey("race-key"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(messageRepository.save(any(Message.class)))
                .thenThrow(new DuplicateIdempotencyKeyException("race-key", new RuntimeException("unique violation")));

        DispatchResult result = dispatchService.dispatch(
                new DispatchMessageCommand("a@b.com", "Hi", "Body", false, "race-key", "corr-loser")
        );

        assertThat(result.deduplicated()).isTrue();
        assertThat(result.message().getId()).isEqualTo(winner.getId());
        verify(metrics).recordDeduplicated();
    }

    @Test
    void shouldRejectIdempotencyKeyReuseWithDifferentPayload() {
        Message existing = Message.createNew(
                UUID.randomUUID(), "corr-old", "key-mismatch", "alice@b.com", "Hi", "Body", false, 3, NOW
        );
        when(messageRepository.findByIdempotencyKey("key-mismatch")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> dispatchService.dispatch(
                new DispatchMessageCommand("bob@b.com", "Hi", "Body", false, "key-mismatch", "corr-new")
        )).isInstanceOf(IdempotencyKeyPayloadMismatchException.class);

        verify(outboxRepository, never()).save(any());
    }

    @Test
    void shouldPurgePublishedOutboxEventsInBoundedSlicesOlderThanRetention() {
        when(outboxRepository.deletePublishedBefore(NOW.minus(Duration.ofHours(24))))
                .thenReturn(500)
                .thenReturn(120);

        int purged = outboxRelayService.purgePublishedOlderThan(Duration.ofHours(24));

        assertThat(purged).isEqualTo(620);
        verify(outboxRepository, times(2)).deletePublishedBefore(NOW.minus(Duration.ofHours(24)));
    }
}
