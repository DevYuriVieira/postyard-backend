package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.in.PublishHeartbeatUseCase;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailWorkerLoopTest {

    @Mock
    private JobStreamPort jobStreamPort;
    @Mock
    private ProcessDispatchJobUseCase processUseCase;
    @Mock
    private PublishHeartbeatUseCase heartbeatUseCase;

    @Test
    void shouldPopulateMdcDrainInFlightJobOnStopAndDeregisterHeartbeat() throws Exception {
        WorkerProperties properties = new WorkerProperties(
                "noreply@postyard.local", 3, 30000L, 50L, 5, 5000L, 1000L, 50,
                3000L, 10L, 300L, 5000L, 1000L, 30000L, 10000L, 5000L,
                new WorkerProperties.Streams("jobs", "outcomes", "dlq"),
                new WorkerProperties.Queues("retry"),
                new WorkerProperties.Groups("workers"),
                "dedupe:", "worker:"
        );
        WorkerStatsTracker tracker = new WorkerStatsTracker("worker-drain-1", Instant.now());
        ClaimedJobRecord firstRecord = new ClaimedJobRecord(
                "1-0",
                new DispatchJob(UUID.randomUUID(), "corr-mdc-1", "a@b.com", "Hi", "Body", false, 1, 3, Instant.now())
        );
        ClaimedJobRecord secondRecord = new ClaimedJobRecord(
                "2-0",
                new DispatchJob(UUID.randomUUID(), "corr-mdc-2", "b@b.com", "Hi 2", "Body", false, 1, 3, Instant.now())
        );

        CountDownLatch enteredProcess = new CountDownLatch(1);
        CountDownLatch releaseProcess = new CountDownLatch(1);
        AtomicReference<String> observedCorrelation = new AtomicReference<>();
        AtomicReference<String> observedWorker = new AtomicReference<>();

        when(jobStreamPort.readNewJobs(anyInt(), any()))
                .thenReturn(List.of(firstRecord, secondRecord))
                .thenReturn(List.of());
        doAnswer(invocation -> {
            observedCorrelation.set(MDC.get("correlationId"));
            observedWorker.set(MDC.get("workerId"));
            enteredProcess.countDown();
            releaseProcess.await(2, TimeUnit.SECONDS);
            return null;
        }).when(processUseCase).process(firstRecord);

        EmailWorkerLoop loop = new EmailWorkerLoop(jobStreamPort, processUseCase, heartbeatUseCase, tracker, properties);
        loop.start();
        assertThat(loop.isRunning()).isTrue();
        assertThat(enteredProcess.await(3, TimeUnit.SECONDS)).isTrue();

        Thread stopper = Thread.ofPlatform().start(loop::stop);
        Thread.sleep(50L);
        releaseProcess.countDown();
        stopper.join(3000L);

        assertThat(loop.isRunning()).isFalse();
        assertThat(observedCorrelation.get()).isEqualTo("corr-mdc-1");
        assertThat(observedWorker.get()).isEqualTo("worker-drain-1");
        assertThat(MDC.get("correlationId")).isNull();
        verify(processUseCase).process(secondRecord);
        verify(jobStreamPort).deregisterConsumerIfIdle();
        verify(heartbeatUseCase).deregister();
    }
}
