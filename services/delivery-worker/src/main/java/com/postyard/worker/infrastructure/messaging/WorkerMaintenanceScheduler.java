package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.in.PromoteDueRetriesUseCase;
import com.postyard.worker.application.port.in.PublishHeartbeatUseCase;
import com.postyard.worker.application.port.in.ReclaimOrphanJobsUseCase;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class WorkerMaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(WorkerMaintenanceScheduler.class);

    private final PublishHeartbeatUseCase heartbeatUseCase;
    private final PromoteDueRetriesUseCase retryPromotionUseCase;
    private final ReclaimOrphanJobsUseCase orphanReclaimUseCase;
    private final EmailWorkerLoop workerLoop;
    private final WorkerProperties properties;

    public WorkerMaintenanceScheduler(
            PublishHeartbeatUseCase heartbeatUseCase,
            PromoteDueRetriesUseCase retryPromotionUseCase,
            ReclaimOrphanJobsUseCase orphanReclaimUseCase,
            EmailWorkerLoop workerLoop,
            WorkerProperties properties
    ) {
        this.heartbeatUseCase = heartbeatUseCase;
        this.retryPromotionUseCase = retryPromotionUseCase;
        this.orphanReclaimUseCase = orphanReclaimUseCase;
        this.workerLoop = workerLoop;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${postyard.worker.heartbeat-interval-ms:3000}")
    public void sendHeartbeat() {
        if (!workerLoop.isRunning()) {
            return;
        }
        try {
            heartbeatUseCase.publishHeartbeat();
        } catch (Exception ex) {
            log.warn("Heartbeat publish failed: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${postyard.worker.retry-promote-interval-ms:1000}")
    public void promoteDueRetries() {
        if (!workerLoop.isRunning()) {
            return;
        }
        try {
            int promoted = retryPromotionUseCase.promoteDueRetries(properties.retryPromoteBatchSize());
            if (promoted > 0) {
                log.info("Promoted {} due retry job(s) back to job stream", promoted);
            }
        } catch (Exception ex) {
            log.warn("Retry promotion tick failed: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${postyard.worker.reclaim-interval-ms:5000}")
    public void reclaimOrphanJobs() {
        if (!workerLoop.isRunning()) {
            return;
        }
        try {
            orphanReclaimUseCase.reclaimAndProcess(properties.pollBatchSize());
        } catch (Exception ex) {
            log.warn("Orphan reclaim tick failed: {}", ex.getMessage());
        }
    }
}
