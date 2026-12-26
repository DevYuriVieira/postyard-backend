package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.domain.model.DeliveryOutcomeType;

public interface DispatchMetricsPort {

    void recordDispatched(int count);

    void recordDeduplicated();

    void recordOutboxRelayed(int count);

    void recordOutcome(DeliveryOutcomeType outcomeType);

    void recordReplayed();
}
