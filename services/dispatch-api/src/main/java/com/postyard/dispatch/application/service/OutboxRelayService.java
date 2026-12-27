package com.postyard.dispatch.application.service;

import com.postyard.dispatch.application.port.in.RelayOutboxUseCase;
import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.application.port.out.JobStreamPublisherPort;
import com.postyard.dispatch.application.port.out.OutboxRepositoryPort;
import com.postyard.dispatch.application.port.out.TransactionPort;
import com.postyard.dispatch.domain.model.OutboxEvent;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class OutboxRelayService implements RelayOutboxUseCase {

    private static final int PURGE_SLICE_LIMIT = 500;
    private static final int MAX_PURGE_SLICES_PER_RUN = 20;

    private final OutboxRepositoryPort outboxRepository;
    private final JobStreamPublisherPort jobStreamPublisher;
    private final DispatchMetricsPort metrics;
    private final TransactionPort transactionPort;
    private final Clock clock;

    public OutboxRelayService(
            OutboxRepositoryPort outboxRepository,
            JobStreamPublisherPort jobStreamPublisher,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock
    ) {
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.jobStreamPublisher = Objects.requireNonNull(jobStreamPublisher);
        this.metrics = Objects.requireNonNull(metrics);
        this.transactionPort = Objects.requireNonNull(transactionPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public int relayPending(int batchSize) {
        int safeBatchSize = Math.max(1, batchSize);
        int relayed = transactionPort.executeInTransaction(() -> {
            List<OutboxEvent> batch = outboxRepository.claimUnpublishedBatch(safeBatchSize);
            int publishedCount = 0;
            for (OutboxEvent event : batch) {
                try {
                    jobStreamPublisher.publish(event);
                    outboxRepository.markPublished(event.id(), clock.instant());
                    publishedCount++;
                } catch (RuntimeException ex) {
                    if (publishedCount == 0) {
                        throw ex;
                    }
                    // Commit events already pushed to Redis while leaving the failing row unpublished for retry.
                    break;
                }
            }
            return publishedCount;
        });

        if (relayed > 0) {
            metrics.recordOutboxRelayed(relayed);
        }
        return relayed;
    }

    @Override
    public int purgePublishedOlderThan(Duration retention) {
        Objects.requireNonNull(retention, "retention must not be null");
        Instant cutoff = clock.instant().minus(retention);
        int totalDeleted = 0;
        for (int slice = 0; slice < MAX_PURGE_SLICES_PER_RUN; slice++) {
            int deleted = transactionPort.executeInTransaction(() -> outboxRepository.deletePublishedBefore(cutoff));
            totalDeleted += deleted;
            if (deleted < PURGE_SLICE_LIMIT) {
                break;
            }
        }
        return totalDeleted;
    }
}
