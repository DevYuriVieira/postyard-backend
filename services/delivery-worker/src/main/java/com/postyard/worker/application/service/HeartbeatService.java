package com.postyard.worker.application.service;

import com.postyard.worker.application.port.in.PublishHeartbeatUseCase;
import com.postyard.worker.application.port.out.HeartbeatPort;

import java.time.Clock;
import java.util.Objects;

public final class HeartbeatService implements PublishHeartbeatUseCase {

    private final HeartbeatPort heartbeatPort;
    private final WorkerStatsTracker statsTracker;
    private final Clock clock;

    public HeartbeatService(
            HeartbeatPort heartbeatPort,
            WorkerStatsTracker statsTracker,
            Clock clock
    ) {
        this.heartbeatPort = Objects.requireNonNull(heartbeatPort);
        this.statsTracker = Objects.requireNonNull(statsTracker);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public void publishHeartbeat() {
        heartbeatPort.publish(
                statsTracker.workerId(),
                statsTracker.startedAt(),
                clock.instant(),
                statsTracker.processedCount()
        );
    }

    @Override
    public void deregister() {
        heartbeatPort.remove(statsTracker.workerId());
    }
}
