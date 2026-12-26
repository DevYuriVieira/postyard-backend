package com.postyard.dispatch.application.port.in;

import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;

public interface ApplyDeliveryOutcomeUseCase {

    void apply(DeliveryOutcomeEvent outcome);
}
