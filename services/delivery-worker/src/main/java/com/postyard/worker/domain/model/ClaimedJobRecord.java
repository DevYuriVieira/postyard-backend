package com.postyard.worker.domain.model;

import java.util.Objects;

public record ClaimedJobRecord(
        String streamRecordId,
        DispatchJob job
) {
    public ClaimedJobRecord {
        Objects.requireNonNull(streamRecordId, "streamRecordId must not be null");
        Objects.requireNonNull(job, "job must not be null");
    }
}
