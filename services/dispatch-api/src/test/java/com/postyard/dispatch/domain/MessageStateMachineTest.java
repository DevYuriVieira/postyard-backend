package com.postyard.dispatch.domain;

import com.postyard.dispatch.domain.exception.InvalidReplayStateException;
import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MessageStateMachineTest {

    private static final Instant T0 = Instant.parse("2026-12-26T12:00:00Z");

    @Test
    void shouldNeverRegressFromTerminalSentState() {
        Message message = newMessage(false);

        boolean sentApplied = message.applyDeliveryOutcome(
                new DeliveryOutcomeEvent(
                        message.getId(), "corr-1", "worker-1",
                        DeliveryOutcomeType.SENT, 1, null, 45L, null, T0.plusSeconds(2)
                ),
                T0.plusSeconds(2)
        );
        boolean staleProcessing = message.applyDeliveryOutcome(
                new DeliveryOutcomeEvent(
                        message.getId(), "corr-1", "worker-2",
                        DeliveryOutcomeType.PROCESSING, 2, null, 0L, null, T0.plusSeconds(3)
                ),
                T0.plusSeconds(3)
        );

        assertThat(sentApplied).isTrue();
        assertThat(staleProcessing).isFalse();
        assertThat(message.getStatus()).isEqualTo(MessageStatus.SENT);
        assertThat(message.getWorkerId()).isEqualTo("worker-1");
    }

    @Test
    void shouldRejectStaleAttemptOutcome() {
        Message message = newMessage(false);
        message.applyDeliveryOutcome(
                new DeliveryOutcomeEvent(
                        message.getId(), "corr-1", "worker-1",
                        DeliveryOutcomeType.RETRY_SCHEDULED, 2, "SMTP 421", 80L, T0.plusSeconds(10), T0.plusSeconds(2)
                ),
                T0.plusSeconds(2)
        );

        boolean stale = message.applyDeliveryOutcome(
                new DeliveryOutcomeEvent(
                        message.getId(), "corr-1", "worker-2",
                        DeliveryOutcomeType.PROCESSING, 1, null, 0L, null, T0.plusSeconds(3)
                ),
                T0.plusSeconds(3)
        );

        assertThat(stale).isFalse();
        assertThat(message.getStatus()).isEqualTo(MessageStatus.RETRY_SCHEDULED);
        assertThat(message.getAttemptCount()).isEqualTo(2);
    }

    @Test
    void shouldPreserveAttemptHistoryAndDisableSimulatedFailureOnDeadLetterReplay() {
        Message message = newMessage(true);
        message.applyDeliveryOutcome(
                new DeliveryOutcomeEvent(
                        message.getId(), "corr-1", "worker-1",
                        DeliveryOutcomeType.DEAD_LETTER, 3, "Simulated failure", 12L, null, T0.plusSeconds(5)
                ),
                T0.plusSeconds(5)
        );

        message.replay("corr-replay", 3, T0.plusSeconds(10));

        assertThat(message.getStatus()).isEqualTo(MessageStatus.QUEUED);
        assertThat(message.isSimulateFailure()).isFalse();
        assertThat(message.getAttemptCount()).isEqualTo(3);
        assertThat(message.getMaxAttempts()).isEqualTo(6);
        assertThat(message.nextAttemptNumber()).isEqualTo(4);
        assertThat(message.getCorrelationId()).isEqualTo("corr-replay");
        assertThat(message.getLastError()).isNull();
    }

    @Test
    void shouldRejectReplayWhenMessageIsNotInDeadLetter() {
        Message message = newMessage(false);

        assertThatThrownBy(() -> message.replay("corr-replay", 3, T0.plusSeconds(1)))
                .isInstanceOf(InvalidReplayStateException.class);
    }

    private static Message newMessage(boolean simulateFailure) {
        return Message.createNew(
                UUID.randomUUID(),
                "corr-1",
                "idem-1",
                "user@postyard.local",
                "Welcome",
                "Hello from Postyard",
                simulateFailure,
                3,
                T0
        );
    }
}
