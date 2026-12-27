package com.postyard.worker.application.port.out;

import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DispatchJob;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

public interface JobStreamPort {

    List<ClaimedJobRecord> readNewJobs(int batchSize, Duration blockTimeout);

    List<ClaimedJobRecord> reclaimOrphanJobs(Duration minIdle, int batchSize);

    void acknowledge(String recordId);

    void enqueueRetry(DispatchJob nextJob, Instant dueAt);

    int promoteDueRetries(Instant now, int batchSize);

    void publishToDeadLetter(DispatchJob job, String workerId, String errorMessage);

    void deregisterConsumerIfIdle();
}
