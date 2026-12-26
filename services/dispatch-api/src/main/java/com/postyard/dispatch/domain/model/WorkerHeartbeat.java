package com.postyard.dispatch.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkerHeartbeat(
        String hostname,
        Instant startedAt,
        Instant lastBeatAt,
        long processedCount
) {
    public WorkerHeartbeat {
        Objects.requireNonNull(hostname, "hostname must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        Objects.requireNonNull(lastBeatAt, "lastBeatAt must not be null");
    }
}
