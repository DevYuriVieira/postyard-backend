package com.postyard.worker.application.service;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.out.DeliveryDedupePort;
import com.postyard.worker.application.port.out.EmailTransportPort;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.port.out.OutcomeStreamPublisherPort;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DeliveryOutcome;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.domain.model.RetryPolicy;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public final class ProcessDispatchJobService implements ProcessDispatchJobUseCase {

    private final JobStreamPort jobStreamPort;
    private final DeliveryDedupePort dedupePort;
    private final EmailTransportPort emailTransport;
    private final OutcomeStreamPublisherPort outcomePublisher;
    private final RetryPolicy retryPolicy;
    private final WorkerStatsTracker statsTracker;
    private final Clock clock;

    public ProcessDispatchJobService(
            JobStreamPort jobStreamPort,
            DeliveryDedupePort dedupePort,
            EmailTransportPort emailTransport,
            OutcomeStreamPublisherPort outcomePublisher,
            RetryPolicy retryPolicy,
            WorkerStatsTracker statsTracker,
            Clock clock
    ) {
        this.jobStreamPort = Objects.requireNonNull(jobStreamPort);
        this.dedupePort = Objects.requireNonNull(dedupePort);
        this.emailTransport = Objects.requireNonNull(emailTransport);
        this.outcomePublisher = Objects.requireNonNull(outcomePublisher);
        this.retryPolicy = Objects.requireNonNull(retryPolicy);
        this.statsTracker = Objects.requireNonNull(statsTracker);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public void process(ClaimedJobRecord record) {
        Objects.requireNonNull(record, "record must not be null");
        DispatchJob job = record.job();
        String workerId = statsTracker.workerId();

        // If a previous worker crashed after SMTP succeeded but before XACK, skip duplicate send and re-emit SENT.
        if (dedupePort.isAlreadySent(job.messageId(), job.attemptNumber())) {
            outcomePublisher.publish(DeliveryOutcome.sent(job, workerId, 0L, clock.instant()));
            jobStreamPort.acknowledge(record.streamRecordId());
            return;
        }

        outcomePublisher.publish(DeliveryOutcome.processing(job, workerId, clock.instant()));
        long startNanos = System.nanoTime();

        try {
            if (job.simulateFailure()) {
                throw new IllegalStateException("Simulated SMTP delivery failure");
            }
            emailTransport.send(job);
            dedupePort.markSent(job.messageId(), job.attemptNumber());
            long durationMs = elapsedMs(startNanos);
            outcomePublisher.publish(DeliveryOutcome.sent(job, workerId, durationMs, clock.instant()));
            statsTracker.incrementProcessed();
            jobStreamPort.acknowledge(record.streamRecordId());
        } catch (RuntimeException ex) {
            long durationMs = elapsedMs(startNanos);
            String errorMessage = ex.getMessage() != null && !ex.getMessage().isBlank()
                    ? ex.getMessage()
                    : ex.getClass().getSimpleName();
            Instant now = clock.instant();

            if (retryPolicy.canRetry(job.attemptNumber(), job.maxAttempts())) {
                Instant nextRetryAt = now.plus(retryPolicy.computeDelay(job.attemptNumber()));
                jobStreamPort.enqueueRetry(job.nextAttempt(), nextRetryAt);
                outcomePublisher.publish(
                        DeliveryOutcome.retryScheduled(job, workerId, errorMessage, durationMs, nextRetryAt, now)
                );
            } else {
                jobStreamPort.publishToDeadLetter(job, workerId, errorMessage);
                outcomePublisher.publish(
                        DeliveryOutcome.deadLetter(job, workerId, errorMessage, durationMs, now)
                );
            }
            jobStreamPort.acknowledge(record.streamRecordId());
        }
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
