package com.postyard.dispatch.infrastructure.web.dto;

import com.postyard.dispatch.application.port.in.QueryClusterStateUseCase.ClusterState;
import com.postyard.dispatch.domain.model.QueueMetrics;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;

import java.util.List;

public record ClusterStateResponse(
        List<WorkerHeartbeat> workers,
        QueueMetrics metrics
) {
    public static ClusterStateResponse fromDomain(ClusterState state) {
        return new ClusterStateResponse(state.workers(), state.metrics());
    }
}
