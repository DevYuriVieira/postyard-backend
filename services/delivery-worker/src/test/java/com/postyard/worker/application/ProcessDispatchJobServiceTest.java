package com.postyard.worker.application;

import com.postyard.worker.application.port.out.DeliveryDedupePort;
import com.postyard.worker.application.port.out.EmailTransportPort;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.port.out.OutcomeStreamPublisherPort;
import com.postyard.worker.application.service.ProcessDispatchJobService;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DeliveryOutcome;
import com.postyard.worker.domain.model.DeliveryOutcomeType;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.domain.model.RetryPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProcessDispatchJobServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T16:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private JobStreamPort jobStreamPort;
    @Mock
    private DeliveryDedupePort dedupePort;
    @Mock
    private EmailTransportPort emailTransport;
    @Mock
    private OutcomeStreamPublisherPort outcomePublisher;

    private WorkerStatsTracker statsTracker;
    private ProcessDispatchJobService service;

    @BeforeEach
    void setUp() {
        statsTracker = new WorkerStatsTracker("worker-01", NOW);
        RetryPolicy retryPolicy = new RetryPolicy(1_000L, 30_000L, () -> 0.5);
        service = new ProcessDispatchJobService(
                jobStreamPort, dedupePort, emailTransport, outcomePublisher, retryPolicy, statsTracker, FIXED_CLOCK
        );
    }

    @Test
    void shouldDeliverEmailMarkSentEmitOutcomeAndAcknowledge() {
        DispatchJob job = sampleJob(1, 3, false);
        when(dedupePort.isAlreadySent(job.messageId(), 1)).thenReturn(false);

        service.process(new ClaimedJobRecord("100-0", job));

        verify(emailTransport).send(job);
        verify(dedupePort).markSent(job.messageId(), 1);
        verify(jobStreamPort).acknowledge("100-0");
        assertThat(statsTracker.processedCount()).isEqualTo(1L);

        ArgumentCaptor<DeliveryOutcome> captor = ArgumentCaptor.forClass(DeliveryOutcome.class);
        verify(outcomePublisher, times(2)).publish(captor.capture());
        List<DeliveryOutcome> outcomes = captor.getAllValues();
        assertThat(outcomes.get(0).outcomeType()).isEqualTo(DeliveryOutcomeType.PROCESSING);
        assertThat(outcomes.get(1).outcomeType()).isEqualTo(DeliveryOutcomeType.SENT);
    }

    @Test
    void shouldSkipDuplicateSmtpSendAndReemitSentWhenAlreadyDelivered() {
        DispatchJob job = sampleJob(1, 3, false);
        when(dedupePort.isAlreadySent(job.messageId(), 1)).thenReturn(true);

        service.process(new ClaimedJobRecord("101-0", job));

        verify(emailTransport, never()).send(any());
        verify(dedupePort, never()).markSent(any(), eq(1));
        verify(jobStreamPort).acknowledge("101-0");
        assertThat(statsTracker.processedCount()).isZero();

        ArgumentCaptor<DeliveryOutcome> captor = ArgumentCaptor.forClass(DeliveryOutcome.class);
        verify(outcomePublisher, times(1)).publish(captor.capture());
        assertThat(captor.getValue().outcomeType()).isEqualTo(DeliveryOutcomeType.SENT);
    }

    @Test
    void shouldScheduleRetryWithFullJitterWithoutMarkingSentWhenAttemptsRemain() {
        DispatchJob job = sampleJob(1, 3, false);
        when(dedupePort.isAlreadySent(job.messageId(), 1)).thenReturn(false);
        doThrow(new IllegalStateException("SMTP 421 temporary error")).when(emailTransport).send(job);

        service.process(new ClaimedJobRecord("102-0", job));

        verify(dedupePort, never()).markSent(any(), eq(1));
        verify(jobStreamPort).enqueueRetry(eq(job.nextAttempt()), eq(NOW.plusMillis(500)));
        verify(jobStreamPort, never()).publishToDeadLetter(any(), any(), any());
        verify(jobStreamPort).acknowledge("102-0");

        ArgumentCaptor<DeliveryOutcome> captor = ArgumentCaptor.forClass(DeliveryOutcome.class);
        verify(outcomePublisher, times(2)).publish(captor.capture());
        assertThat(captor.getAllValues().get(1).outcomeType()).isEqualTo(DeliveryOutcomeType.RETRY_SCHEDULED);
        assertThat(captor.getAllValues().get(1).nextRetryAt()).isEqualTo(NOW.plusMillis(500));
    }

    @Test
    void shouldRouteToDeadLetterWhenMaxAttemptsExhausted() {
        DispatchJob job = sampleJob(3, 3, true);
        when(dedupePort.isAlreadySent(job.messageId(), 3)).thenReturn(false);

        service.process(new ClaimedJobRecord("103-0", job));

        verify(emailTransport, never()).send(any());
        verify(dedupePort, never()).markSent(any(), eq(3));
        verify(jobStreamPort).publishToDeadLetter(eq(job), eq("worker-01"), eq("Simulated SMTP delivery failure"));
        verify(jobStreamPort).acknowledge("103-0");

        ArgumentCaptor<DeliveryOutcome> captor = ArgumentCaptor.forClass(DeliveryOutcome.class);
        verify(outcomePublisher, times(2)).publish(captor.capture());
        assertThat(captor.getAllValues().get(1).outcomeType()).isEqualTo(DeliveryOutcomeType.DEAD_LETTER);
    }

    private static DispatchJob sampleJob(int attempt, int maxAttempts, boolean simulateFailure) {
        return new DispatchJob(
                UUID.randomUUID(),
                "corr-abc",
                "user@postyard.local",
                "Subject",
                "Body",
                simulateFailure,
                attempt,
                maxAttempts,
                NOW
        );
    }
}
