package com.postyard.worker.infrastructure.config;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.out.DeliveryDedupePort;
import com.postyard.worker.application.port.out.EmailTransportPort;
import com.postyard.worker.application.port.out.HeartbeatPort;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.port.out.OutcomeStreamPublisherPort;
import com.postyard.worker.application.service.HeartbeatService;
import com.postyard.worker.application.service.OrphanReclaimService;
import com.postyard.worker.application.service.ProcessDispatchJobService;
import com.postyard.worker.application.service.RetryPromotionService;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.RetryPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

@Configuration
@EnableConfigurationProperties(WorkerProperties.class)
public class WorkerBeanConfig {

    private static final Logger log = LoggerFactory.getLogger(WorkerBeanConfig.class);

    @Bean
    Clock systemUtcClock() {
        return Clock.systemUTC();
    }

    @Bean
    WorkerStatsTracker workerStatsTracker(Clock clock) {
        String hostname = System.getenv("HOSTNAME");
        String workerId = (hostname != null && !hostname.isBlank())
                ? hostname.trim()
                : "worker-" + UUID.randomUUID().toString().substring(0, 8);
        return new WorkerStatsTracker(workerId, clock.instant());
    }

    @Bean
    RetryPolicy retryPolicy(WorkerProperties properties) {
        return new RetryPolicy(properties.retryBaseDelayMs(), properties.retryMaxDelayMs());
    }

    @Bean
    ProcessDispatchJobService processDispatchJobService(
            JobStreamPort jobStreamPort,
            DeliveryDedupePort dedupePort,
            EmailTransportPort emailTransport,
            OutcomeStreamPublisherPort outcomePublisher,
            RetryPolicy retryPolicy,
            WorkerStatsTracker statsTracker,
            Clock clock
    ) {
        return new ProcessDispatchJobService(
                jobStreamPort,
                dedupePort,
                emailTransport,
                outcomePublisher,
                retryPolicy,
                statsTracker,
                clock
        );
    }

    @Bean
    OrphanReclaimService orphanReclaimService(
            JobStreamPort jobStreamPort,
            ProcessDispatchJobUseCase processDispatchJobUseCase,
            WorkerStatsTracker statsTracker,
            WorkerProperties properties
    ) {
        ProcessDispatchJobUseCase mdcWrapped = record -> {
            MDC.put("correlationId", record.job().correlationId());
            MDC.put("workerId", statsTracker.workerId());
            try {
                processDispatchJobUseCase.process(record);
                log.info(
                        "Processed reclaimed job messageId={} attempt={}/{}",
                        record.job().messageId(),
                        record.job().attemptNumber(),
                        record.job().maxAttempts()
                );
            } finally {
                MDC.remove("correlationId");
                MDC.remove("workerId");
            }
        };
        return new OrphanReclaimService(
                jobStreamPort,
                mdcWrapped,
                Duration.ofMillis(properties.claimIdleMs())
        );
    }

    @Bean
    RetryPromotionService retryPromotionService(JobStreamPort jobStreamPort, Clock clock) {
        return new RetryPromotionService(jobStreamPort, clock);
    }

    @Bean
    HeartbeatService heartbeatService(
            HeartbeatPort heartbeatPort,
            WorkerStatsTracker statsTracker,
            Clock clock
    ) {
        return new HeartbeatService(heartbeatPort, statsTracker, clock);
    }
}
