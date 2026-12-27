package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.in.PromoteDueRetriesUseCase;
import com.postyard.worker.application.port.in.PublishHeartbeatUseCase;
import com.postyard.worker.application.port.in.ReclaimOrphanJobsUseCase;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkerMaintenanceSchedulerTest {

    @Mock
    private PublishHeartbeatUseCase heartbeatUseCase;
    @Mock
    private PromoteDueRetriesUseCase retryPromotionUseCase;
    @Mock
    private ReclaimOrphanJobsUseCase orphanReclaimUseCase;
    @Mock
    private EmailWorkerLoop workerLoop;

    private WorkerMaintenanceScheduler scheduler;

    @BeforeEach
    void setUp() {
        WorkerProperties properties = new WorkerProperties(
                "noreply@postyard.local", 3, 30000L, 1000L, 10, 5000L, 1000L, 50,
                3000L, 10L, 300L, 15000L, 1000L, 30000L, 10000L, 5000L,
                new WorkerProperties.Streams("jobs", "outcomes", "dlq"),
                new WorkerProperties.Queues("retry"),
                new WorkerProperties.Groups("workers"),
                "dedupe:", "worker:"
        );
        scheduler = new WorkerMaintenanceScheduler(
                heartbeatUseCase, retryPromotionUseCase, orphanReclaimUseCase, workerLoop, properties
        );
    }

    @Test
    void shouldSkipAllTicksWhenWorkerLoopIsStopped() {
        when(workerLoop.isRunning()).thenReturn(false);

        scheduler.sendHeartbeat();
        scheduler.promoteDueRetries();
        scheduler.reclaimOrphanJobs();

        verify(heartbeatUseCase, never()).publishHeartbeat();
        verify(retryPromotionUseCase, never()).promoteDueRetries(50);
        verify(orphanReclaimUseCase, never()).reclaimAndProcess(10);
    }

    @Test
    void shouldExecuteMaintenanceTicksAndIsolateTransientErrors() {
        when(workerLoop.isRunning()).thenReturn(true);
        when(retryPromotionUseCase.promoteDueRetries(50)).thenReturn(2);
        when(orphanReclaimUseCase.reclaimAndProcess(10)).thenReturn(1);

        scheduler.sendHeartbeat();
        scheduler.promoteDueRetries();
        scheduler.reclaimOrphanJobs();

        verify(heartbeatUseCase).publishHeartbeat();
        verify(retryPromotionUseCase).promoteDueRetries(50);
        verify(orphanReclaimUseCase).reclaimAndProcess(10);

        doThrow(new RuntimeException("Redis timeout")).when(heartbeatUseCase).publishHeartbeat();
        when(retryPromotionUseCase.promoteDueRetries(50)).thenThrow(new RuntimeException("Redis timeout"));
        when(orphanReclaimUseCase.reclaimAndProcess(10)).thenThrow(new RuntimeException("Redis timeout"));

        scheduler.sendHeartbeat();
        scheduler.promoteDueRetries();
        scheduler.reclaimOrphanJobs();
    }
}
