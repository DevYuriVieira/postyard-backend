package com.postyard.dispatch.domain.model;

public record QueueMetrics(
        long queuedCount,
        long processingCount,
        long retryScheduledCount,
        long sentCount,
        long deadLetterCount,
        long jobsStreamLength,
        long retryQueueSize,
        long dlqStreamLength
) {
}
