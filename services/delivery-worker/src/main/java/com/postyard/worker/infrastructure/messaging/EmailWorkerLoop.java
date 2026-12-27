package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.in.PublishHeartbeatUseCase;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class EmailWorkerLoop implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(EmailWorkerLoop.class);

    private final JobStreamPort jobStreamPort;
    private final ProcessDispatchJobUseCase processDispatchJobUseCase;
    private final PublishHeartbeatUseCase heartbeatUseCase;
    private final WorkerStatsTracker statsTracker;
    private final WorkerProperties properties;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile CountDownLatch stoppedLatch = new CountDownLatch(0);
    private volatile long stopDeadlineNanos = Long.MAX_VALUE;

    public EmailWorkerLoop(
            JobStreamPort jobStreamPort,
            ProcessDispatchJobUseCase processDispatchJobUseCase,
            PublishHeartbeatUseCase heartbeatUseCase,
            WorkerStatsTracker statsTracker,
            WorkerProperties properties
    ) {
        this.jobStreamPort = jobStreamPort;
        this.processDispatchJobUseCase = processDispatchJobUseCase;
        this.heartbeatUseCase = heartbeatUseCase;
        this.statsTracker = statsTracker;
        this.properties = properties;
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        stoppedLatch = new CountDownLatch(1);
        stopDeadlineNanos = Long.MAX_VALUE;
        // Non-daemon platform thread keeps the headless JVM alive (virtual threads are always daemon in Java 21).
        Thread.ofPlatform()
                .daemon(false)
                .name("postyard-worker-loop")
                .start(this::runLoop);
        log.info("Started delivery worker loop as {}", statsTracker.workerId());
    }

    @Override
    public void stop() {
        stopDeadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(properties.drainTimeoutMs());
        if (!running.compareAndSet(true, false)) {
            return;
        }
        log.info("SIGTERM received on {}; draining in-flight batch before shutdown", statsTracker.workerId());
        try {
            boolean drained = stoppedLatch.await(properties.drainTimeoutMs(), TimeUnit.MILLISECONDS);
            if (!drained) {
                log.warn("Drain timeout ({}ms) elapsed before worker loop exited", properties.drainTimeoutMs());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        try {
            jobStreamPort.deregisterConsumerIfIdle();
        } catch (Exception ex) {
            log.debug("Could not deregister idle stream consumer during shutdown: {}", ex.getMessage());
        }
        try {
            heartbeatUseCase.deregister();
        } catch (Exception ex) {
            log.debug("Could not remove worker heartbeat during shutdown: {}", ex.getMessage());
        }
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    private void runLoop() {
        Duration blockTimeout = Duration.ofMillis(properties.pollBlockMs());
        try {
            while (running.get()) {
                try {
                    List<ClaimedJobRecord> records = jobStreamPort.readNewJobs(properties.pollBatchSize(), blockTimeout);
                    for (ClaimedJobRecord record : records) {
                        if (!running.get() && System.nanoTime() >= stopDeadlineNanos) {
                            break;
                        }
                        processWithMdc(record);
                    }
                } catch (Exception ex) {
                    if (running.get()) {
                        log.warn("Worker poll iteration failed; backing off briefly: {}", ex.getMessage());
                        sleepQuietly(1000L);
                    }
                }
            }
        } finally {
            stoppedLatch.countDown();
            log.info("Delivery worker loop stopped cleanly for {}", statsTracker.workerId());
        }
    }

    private void processWithMdc(ClaimedJobRecord record) {
        MDC.put("correlationId", record.job().correlationId());
        MDC.put("workerId", statsTracker.workerId());
        try {
            processDispatchJobUseCase.process(record);
            log.info(
                    "Processed job messageId={} attempt={}/{}",
                    record.job().messageId(),
                    record.job().attemptNumber(),
                    record.job().maxAttempts()
            );
        } finally {
            MDC.remove("correlationId");
            MDC.remove("workerId");
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
