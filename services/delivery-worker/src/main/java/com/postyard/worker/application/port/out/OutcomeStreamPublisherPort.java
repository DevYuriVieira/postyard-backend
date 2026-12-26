package com.postyard.worker.application.port.out;

import com.postyard.worker.domain.model.DeliveryOutcome;

public interface OutcomeStreamPublisherPort {

    void publish(DeliveryOutcome outcome);
}
