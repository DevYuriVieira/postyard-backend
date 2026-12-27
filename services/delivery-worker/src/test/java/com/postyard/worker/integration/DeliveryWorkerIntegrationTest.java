package com.postyard.worker.integration;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.in.PublishHeartbeatUseCase;
import com.postyard.worker.application.port.out.DeliveryDedupePort;
import com.postyard.worker.application.port.out.EmailTransportPort;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.infrastructure.messaging.EmailWorkerLoop;
import com.postyard.worker.infrastructure.messaging.WorkerMaintenanceScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "postyard.worker.heartbeat-interval-ms=600000",
        "postyard.worker.retry-promote-interval-ms=600000",
        "postyard.worker.reclaim-interval-ms=600000"
})
@Testcontainers(disabledWithoutDocker = true)
class DeliveryWorkerIntegrationTest {

    @Container
    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine")
    ).withExposedPorts(6379);

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @MockitoBean
    private EmailWorkerLoop emailWorkerLoop;
    @MockitoBean
    private WorkerMaintenanceScheduler workerMaintenanceScheduler;
    @MockitoBean
    private EmailTransportPort emailTransportPort;

    @Autowired
    private JobStreamPort jobStreamPort;
    @Autowired
    private DeliveryDedupePort dedupePort;
    @Autowired
    private ProcessDispatchJobUseCase processDispatchJobUseCase;
    @Autowired
    private PublishHeartbeatUseCase heartbeatUseCase;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldAutoCreateStreamGroupDeliverOnceReclaimOrphansPromoteRetriesAndRouteDlq() throws Exception {
        assertThat(jobStreamPort.readNewJobs(5, Duration.ofMillis(100))).isEmpty();

        DispatchJob job = new DispatchJob(
                UUID.randomUUID(), "corr-worker-it", "user@postyard.local",
                "Worker IT", "Hello", false, 1, 3, Instant.now()
        );
        pushJob(job);

        List<ClaimedJobRecord> read = jobStreamPort.readNewJobs(5, Duration.ofMillis(200));
        assertThat(read).hasSize(1);

        // Simulate orphan recovery on an unacknowledged PEL entry after minIdle elapses.
        Thread.sleep(60L);
        List<ClaimedJobRecord> reclaimed = jobStreamPort.reclaimOrphanJobs(Duration.ofMillis(30), 5);
        assertThat(reclaimed).hasSize(1);

        processDispatchJobUseCase.process(reclaimed.get(0));
        // Second invocation simulates redelivery after crash and must suppress duplicate SMTP while re-emitting SENT.
        processDispatchJobUseCase.process(reclaimed.get(0));

        verify(emailTransportPort, times(1)).send(job);
        assertThat(dedupePort.isAlreadySent(job.messageId(), 1)).isTrue();
        assertThat(redisTemplate.opsForStream().size("postyard:stream:outcomes")).isGreaterThanOrEqualTo(3L);

        DispatchJob retryJob = job.nextAttempt();
        jobStreamPort.enqueueRetry(retryJob, Instant.now().minusSeconds(1));
        assertThat(jobStreamPort.promoteDueRetries(Instant.now(), 10)).isEqualTo(1);
        assertThat(jobStreamPort.promoteDueRetries(Instant.now(), 10)).isZero();

        jobStreamPort.publishToDeadLetter(job, "worker-it", "Exhausted");
        assertThat(redisTemplate.opsForStream().size("postyard:stream:dlq")).isGreaterThanOrEqualTo(1L);

        heartbeatUseCase.publishHeartbeat();
        heartbeatUseCase.deregister();
    }

    private void pushJob(DispatchJob job) {
        redisTemplate.opsForStream().add(StreamRecords.string(Map.of(
                "messageId", job.messageId().toString(),
                "correlationId", job.correlationId(),
                "payload", objectMapper.writeValueAsString(job)
        )).withStreamKey("postyard:stream:jobs"));
    }
}
