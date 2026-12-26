package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.domain.model.DispatchJobPayload;

public interface JobPayloadSerializerPort {

    String serialize(DispatchJobPayload payload);
}
