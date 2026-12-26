package com.postyard.worker.application.service;

import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

public final class WorkerStatsTracker {

    private final String workerId;
    private final Instant startedAt;
    private final AtomicLong processedCount = new AtomicLong(0);

    public WorkerStatsTracker(String workerId, Instant startedAt) {
        this.workerId = Objects.requireNonNull(workerId, "workerId must not be null");
        this.startedAt = Objects.requireNonNull(startedAt, "startedAt must not be null");
    }

    public String workerId() {
        return workerId;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public long incrementProcessed() {
        return processedCount.incrementAndGet();
    }

    public long processedCount() {
        return processedCount.get();
    }
}
