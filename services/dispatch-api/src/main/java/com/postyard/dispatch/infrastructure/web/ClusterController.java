package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.application.port.in.QueryClusterStateUseCase;
import com.postyard.dispatch.infrastructure.web.dto.ClusterStateResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workers")
public class ClusterController {

    private final QueryClusterStateUseCase queryClusterStateUseCase;

    public ClusterController(QueryClusterStateUseCase queryClusterStateUseCase) {
        this.queryClusterStateUseCase = queryClusterStateUseCase;
    }

    @GetMapping
    public ClusterStateResponse getClusterState() {
        return ClusterStateResponse.fromDomain(queryClusterStateUseCase.getClusterState());
    }
}
