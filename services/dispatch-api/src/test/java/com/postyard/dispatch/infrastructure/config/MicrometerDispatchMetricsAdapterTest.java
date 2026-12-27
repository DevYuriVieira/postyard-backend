package com.postyard.dispatch.infrastructure.config;

import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerDispatchMetricsAdapterTest {

    @Test
    void shouldRecordDispatchDedupeOutboxReplayAndOutcomeCounters() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerDispatchMetricsAdapter adapter = new MicrometerDispatchMetricsAdapter(registry);

        adapter.recordDispatched(3);
        adapter.recordDeduplicated();
        adapter.recordOutboxRelayed(2);
        adapter.recordReplayed();
        adapter.recordOutcome(DeliveryOutcomeType.SENT);
        adapter.recordOutcome(DeliveryOutcomeType.DEAD_LETTER);

        assertThat(registry.counter("postyard.messages.dispatched").count()).isEqualTo(3.0);
        assertThat(registry.counter("postyard.messages.deduplicated").count()).isEqualTo(1.0);
        assertThat(registry.counter("postyard.outbox.relayed").count()).isEqualTo(2.0);
        assertThat(registry.counter("postyard.messages.replayed").count()).isEqualTo(1.0);
        assertThat(registry.counter("postyard.delivery.outcomes", "outcome", "SENT").count()).isEqualTo(1.0);
        assertThat(registry.counter("postyard.delivery.outcomes", "outcome", "DEAD_LETTER").count()).isEqualTo(1.0);
    }
}
