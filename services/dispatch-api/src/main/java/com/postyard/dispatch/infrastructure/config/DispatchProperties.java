package com.postyard.dispatch.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "postyard.dispatch")
public record DispatchProperties(
        int defaultMaxAttempts,
        long outboxPollIntervalMs,
        int outboxBatchSize,
        long outcomePollIntervalMs,
        int outcomeBatchSize,
        long outcomeClaimIdleMs,
        long sseTimeoutMs,
        Streams streams,
        Queues queues,
        Groups groups,
        String workerKeyPrefix
) {
    public record Streams(String jobs, String outcomes, String dlq) {
    }

    public record Queues(String retry) {
    }

    public record Groups(String workers, String api) {
    }
}
