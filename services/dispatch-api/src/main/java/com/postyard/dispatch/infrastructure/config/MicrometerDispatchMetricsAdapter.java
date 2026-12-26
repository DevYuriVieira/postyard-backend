package com.postyard.dispatch.infrastructure.config;

import com.postyard.dispatch.application.port.out.DispatchMetricsPort;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class MicrometerDispatchMetricsAdapter implements DispatchMetricsPort {

    private final MeterRegistry meterRegistry;
    private final Counter dispatchedCounter;
    private final Counter deduplicatedCounter;
    private final Counter outboxRelayedCounter;
    private final Counter replayedCounter;

    public MicrometerDispatchMetricsAdapter(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.dispatchedCounter = Counter.builder("postyard.messages.dispatched")
                .description("Total messages accepted and persisted into transactional outbox")
                .register(meterRegistry);
        this.deduplicatedCounter = Counter.builder("postyard.messages.deduplicated")
                .description("Total duplicate dispatch requests absorbed by Idempotency-Key")
                .register(meterRegistry);
        this.outboxRelayedCounter = Counter.builder("postyard.outbox.relayed")
                .description("Total outbox events published to Redis Stream")
                .register(meterRegistry);
        this.replayedCounter = Counter.builder("postyard.messages.replayed")
                .description("Total dead-letter messages replayed")
                .register(meterRegistry);
    }

    @Override
    public void recordDispatched(int count) {
        dispatchedCounter.increment(count);
    }

    @Override
    public void recordDeduplicated() {
        deduplicatedCounter.increment();
    }

    @Override
    public void recordOutboxRelayed(int count) {
        outboxRelayedCounter.increment(count);
    }

    @Override
    public void recordOutcome(DeliveryOutcomeType outcomeType) {
        meterRegistry.counter("postyard.delivery.outcomes", "outcome", outcomeType.name()).increment();
    }

    @Override
    public void recordReplayed() {
        replayedCounter.increment();
    }
}
