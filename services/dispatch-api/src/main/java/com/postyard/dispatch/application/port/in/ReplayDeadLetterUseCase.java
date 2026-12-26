package com.postyard.dispatch.application.port.in;

import com.postyard.dispatch.domain.model.Message;

import java.util.UUID;

public interface ReplayDeadLetterUseCase {

    Message replay(UUID messageId, String correlationId);
}
