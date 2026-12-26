package com.postyard.worker.application;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.out.HeartbeatPort;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.service.HeartbeatService;
import com.postyard.worker.application.service.OrphanReclaimService;
import com.postyard.worker.application.service.RetryPromotionService;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DispatchJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkerMaintenanceServicesTest {

    private static final Instant NOW = Instant.parse("2026-12-26T16:45:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private JobStreamPort jobStreamPort;
    @Mock
    private ProcessDispatchJobUseCase processDispatchJobUseCase;
    @Mock
    private HeartbeatPort heartbeatPort;

    @Test
    void shouldReclaimAndProcessAllOrphanRecords() {
        ClaimedJobRecord first = new ClaimedJobRecord("1-0", sampleJob());
        ClaimedJobRecord second = new ClaimedJobRecord("2-0", sampleJob());
        when(jobStreamPort.reclaimOrphanJobs(Duration.ofSeconds(30), 10)).thenReturn(List.of(first, second));

        OrphanReclaimService service = new OrphanReclaimService(
                jobStreamPort, processDispatchJobUseCase, Duration.ofSeconds(30)
        );

        int count = service.reclaimAndProcess(10);

        assertThat(count).isEqualTo(2);
        verify(processDispatchJobUseCase).process(first);
        verify(processDispatchJobUseCase).process(second);
    }

    @Test
    void shouldDelegateDueRetryPromotion() {
        when(jobStreamPort.promoteDueRetries(NOW, 25)).thenReturn(4);
        RetryPromotionService service = new RetryPromotionService(jobStreamPort, FIXED_CLOCK);

        assertThat(service.promoteDueRetries(25)).isEqualTo(4);
    }

    @Test
    void shouldPublishAndDeregisterWorkerHeartbeat() {
        WorkerStatsTracker tracker = new WorkerStatsTracker("worker-node-7", NOW.minusSeconds(10));
        tracker.incrementProcessed();
        HeartbeatService service = new HeartbeatService(heartbeatPort, tracker, FIXED_CLOCK);

        service.publishHeartbeat();
        service.deregister();

        verify(heartbeatPort).publish("worker-node-7", NOW.minusSeconds(10), NOW, 1L);
        verify(heartbeatPort).remove("worker-node-7");
    }

    private static DispatchJob sampleJob() {
        return new DispatchJob(UUID.randomUUID(), "corr-1", "a@b.com", "Subj", "Body", false, 1, 3, NOW);
    }
}
