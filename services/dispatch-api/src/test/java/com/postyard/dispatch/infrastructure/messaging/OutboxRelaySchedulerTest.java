package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.in.RelayOutboxUseCase;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelaySchedulerTest {

    @Mock
    private RelayOutboxUseCase relayOutboxUseCase;

    private OutboxRelayScheduler scheduler;

    @BeforeEach
    void setUp() {
        DispatchProperties properties = new DispatchProperties(
                3, 250L, 50, 24, 200L, 50, 30000L, 10000L, 60000L, 200,
                new DispatchProperties.Streams("jobs", "outcomes", "dlq"),
                new DispatchProperties.Queues("retry"),
                new DispatchProperties.Groups("workers", "api"),
                "worker:"
        );
        scheduler = new OutboxRelayScheduler(relayOutboxUseCase, properties);
    }

    @Test
    void shouldRelayPendingAndSwallowTransientErrors() {
        when(relayOutboxUseCase.relayPending(50)).thenReturn(3);
        scheduler.pollAndRelay();
        verify(relayOutboxUseCase).relayPending(50);

        when(relayOutboxUseCase.relayPending(50)).thenThrow(new IllegalStateException("Redis unavailable"));
        scheduler.pollAndRelay();
    }

    @Test
    void shouldPurgePublishedEventsAndSwallowErrors() {
        when(relayOutboxUseCase.purgePublishedOlderThan(Duration.ofHours(24))).thenReturn(5);
        scheduler.purgePublishedEvents();
        verify(relayOutboxUseCase).purgePublishedOlderThan(Duration.ofHours(24));

        when(relayOutboxUseCase.purgePublishedOlderThan(Duration.ofHours(24)))
                .thenThrow(new RuntimeException("DB timeout"));
        scheduler.purgePublishedEvents();
    }
}
