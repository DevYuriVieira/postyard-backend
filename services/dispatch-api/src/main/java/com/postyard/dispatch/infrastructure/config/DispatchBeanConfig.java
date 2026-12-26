package com.postyard.dispatch.infrastructure.config;

import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.application.port.out.JobPayloadSerializerPort;
import com.postyard.dispatch.application.port.out.JobStreamPublisherPort;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.OutboxRepositoryPort;
import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.application.port.out.TransactionPort;
import com.postyard.dispatch.application.port.out.WorkerRegistryPort;
import com.postyard.dispatch.application.service.ClusterQueryService;
import com.postyard.dispatch.application.service.DeliveryOutcomeService;
import com.postyard.dispatch.application.service.DispatchMessageService;
import com.postyard.dispatch.application.service.OutboxRelayService;
import com.postyard.dispatch.application.service.ReplayDeadLetterService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties(DispatchProperties.class)
public class DispatchBeanConfig {

    @Bean
    Clock systemUtcClock() {
        return Clock.systemUTC();
    }

    @Bean
    DispatchMessageService dispatchMessageService(
            MessageRepositoryPort messageRepository,
            OutboxRepositoryPort outboxRepository,
            JobPayloadSerializerPort payloadSerializer,
            RealtimeStreamPort realtimeStream,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock,
            DispatchProperties properties
    ) {
        return new DispatchMessageService(
                messageRepository,
                outboxRepository,
                payloadSerializer,
                realtimeStream,
                metrics,
                transactionPort,
                clock,
                properties.defaultMaxAttempts()
        );
    }

    @Bean
    OutboxRelayService outboxRelayService(
            OutboxRepositoryPort outboxRepository,
            JobStreamPublisherPort jobStreamPublisher,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock
    ) {
        return new OutboxRelayService(
                outboxRepository,
                jobStreamPublisher,
                metrics,
                transactionPort,
                clock
        );
    }

    @Bean
    DeliveryOutcomeService deliveryOutcomeService(
            MessageRepositoryPort messageRepository,
            RealtimeStreamPort realtimeStream,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock
    ) {
        return new DeliveryOutcomeService(
                messageRepository,
                realtimeStream,
                metrics,
                transactionPort,
                clock
        );
    }

    @Bean
    ReplayDeadLetterService replayDeadLetterService(
            MessageRepositoryPort messageRepository,
            OutboxRepositoryPort outboxRepository,
            JobPayloadSerializerPort payloadSerializer,
            RealtimeStreamPort realtimeStream,
            DispatchMetricsPort metrics,
            TransactionPort transactionPort,
            Clock clock,
            DispatchProperties properties
    ) {
        return new ReplayDeadLetterService(
                messageRepository,
                outboxRepository,
                payloadSerializer,
                realtimeStream,
                metrics,
                transactionPort,
                clock,
                properties.defaultMaxAttempts()
        );
    }

    @Bean
    ClusterQueryService clusterQueryService(
            MessageRepositoryPort messageRepository,
            WorkerRegistryPort workerRegistry
    ) {
        return new ClusterQueryService(messageRepository, workerRegistry);
    }
}
