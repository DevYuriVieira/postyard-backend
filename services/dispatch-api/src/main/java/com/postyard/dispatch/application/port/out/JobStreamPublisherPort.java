package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.domain.model.OutboxEvent;

public interface JobStreamPublisherPort {

    String publish(OutboxEvent event);
}
