package com.postyard.worker.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "postyard.worker")
public record WorkerProperties(
        String fromAddress,
        int defaultMaxAttempts,
        long claimIdleMs,
        long pollBlockMs,
        int pollBatchSize,
        long reclaimIntervalMs,
        long retryPromoteIntervalMs,
        int retryPromoteBatchSize,
        long heartbeatIntervalMs,
        long heartbeatTtlSeconds,
        long dedupeTtlSeconds,
        long drainTimeoutMs,
        long retryBaseDelayMs,
        long retryMaxDelayMs,
        long streamMaxLen,
        long dlqMaxLen,
        Streams streams,
        Queues queues,
        Groups groups,
        String dedupeKeyPrefix,
        String workerKeyPrefix
) {
    public record Streams(String jobs, String outcomes, String dlq) {
    }

    public record Queues(String retry) {
    }

    public record Groups(String workers) {
    }
}
