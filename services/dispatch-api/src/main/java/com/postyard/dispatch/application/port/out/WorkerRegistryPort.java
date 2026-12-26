package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.domain.model.WorkerHeartbeat;

import java.util.List;

public interface WorkerRegistryPort {

    List<WorkerHeartbeat> listActiveWorkers();

    StreamQueueStats readStreamStats();

    record StreamQueueStats(
            long jobsStreamLength,
            long retryQueueSize,
            long dlqStreamLength
    ) {
    }
}
