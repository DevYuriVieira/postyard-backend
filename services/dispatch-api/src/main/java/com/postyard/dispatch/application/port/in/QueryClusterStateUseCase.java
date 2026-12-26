package com.postyard.dispatch.application.port.in;

import com.postyard.dispatch.domain.model.QueueMetrics;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;

import java.util.List;

public interface QueryClusterStateUseCase {

    ClusterState getClusterState();

    record ClusterState(
            List<WorkerHeartbeat> workers,
            QueueMetrics metrics
    ) {
    }
}
