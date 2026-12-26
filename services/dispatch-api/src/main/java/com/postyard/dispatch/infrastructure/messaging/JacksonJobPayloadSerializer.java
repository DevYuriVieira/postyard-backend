package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.out.JobPayloadSerializerPort;
import com.postyard.dispatch.domain.model.DispatchJobPayload;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class JacksonJobPayloadSerializer implements JobPayloadSerializerPort {

    private final ObjectMapper objectMapper;

    public JacksonJobPayloadSerializer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public String serialize(DispatchJobPayload payload) {
        return objectMapper.writeValueAsString(payload);
    }
}
