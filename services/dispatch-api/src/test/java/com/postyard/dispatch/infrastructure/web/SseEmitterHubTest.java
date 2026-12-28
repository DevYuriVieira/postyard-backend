package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.domain.model.RealtimeEvent;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SseEmitterHubTest {

    @Test
    void shouldSubscribeBroadcastKeepAliveAndEnforceMaxSubscribers() {
        DispatchProperties properties = new DispatchProperties(
                3, 250L, 50, 24, 200L, 50, 30000L, 10000L, 60000L, 2,
                new DispatchProperties.Streams("jobs", "outcomes", "dlq"),
                new DispatchProperties.Queues("retry"),
                new DispatchProperties.Groups("workers", "api"),
                "worker:"
        );
        SseEmitterHub hub = new SseEmitterHub(properties);

        SseEmitter first = hub.subscribe();
        SseEmitter second = hub.subscribe();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(hub.activeSubscribers()).isEqualTo(2);

        assertThatThrownBy(hub::subscribe)
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503");

        hub.broadcast(new RealtimeEvent(
                "MESSAGE_SENT", UUID.randomUUID(), "corr-sse", MessageStatus.SENT, "worker-1", 1, 3, null, null, Instant.now()
        ));
        hub.sendKeepAlive();
        assertThat(hub.activeSubscribers()).isEqualTo(2);
    }
}
