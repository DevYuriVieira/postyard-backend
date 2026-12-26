package com.postyard.dispatch.application.service;

import com.postyard.dispatch.application.port.in.QueryClusterStateUseCase;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.WorkerRegistryPort;
import com.postyard.dispatch.application.port.out.WorkerRegistryPort.StreamQueueStats;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.domain.model.QueueMetrics;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class ClusterQueryService implements QueryClusterStateUseCase {

    private final MessageRepositoryPort messageRepository;
    private final WorkerRegistryPort workerRegistry;

    public ClusterQueryService(
            MessageRepositoryPort messageRepository,
            WorkerRegistryPort workerRegistry
    ) {
        this.messageRepository = Objects.requireNonNull(messageRepository);
        this.workerRegistry = Objects.requireNonNull(workerRegistry);
    }

    @Override
    public ClusterState getClusterState() {
        Map<MessageStatus, Long> counts = messageRepository.countByStatus();
        StreamQueueStats streamStats = workerRegistry.readStreamStats();
        List<WorkerHeartbeat> workers = workerRegistry.listActiveWorkers();

        QueueMetrics metrics = new QueueMetrics(
                counts.getOrDefault(MessageStatus.QUEUED, 0L),
                counts.getOrDefault(MessageStatus.PROCESSING, 0L),
                counts.getOrDefault(MessageStatus.RETRY_SCHEDULED, 0L),
                counts.getOrDefault(MessageStatus.SENT, 0L),
                counts.getOrDefault(MessageStatus.DEAD_LETTER, 0L),
                streamStats.jobsStreamLength(),
                streamStats.retryQueueSize(),
                streamStats.dlqStreamLength()
        );
        return new ClusterState(workers, metrics);
    }
}
