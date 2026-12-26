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
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

@Configuration
@EnableConfigurationProperties(WorkerProperties.class)
public class WorkerBeanConfig {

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
            WorkerProperties properties
    ) {
        return new OrphanReclaimService(
                jobStreamPort,
                processDispatchJobUseCase,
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
