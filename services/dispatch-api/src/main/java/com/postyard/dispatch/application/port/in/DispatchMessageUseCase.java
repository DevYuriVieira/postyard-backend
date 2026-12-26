package com.postyard.dispatch.application.port.in;

import com.postyard.dispatch.domain.model.Message;

import java.util.Objects;

public interface DispatchMessageUseCase {

    DispatchResult dispatch(DispatchMessageCommand command);

    record DispatchMessageCommand(
            String recipient,
            String subject,
            String body,
            boolean simulateFailure,
            String idempotencyKey,
            String correlationId
    ) {
        public DispatchMessageCommand {
            Objects.requireNonNull(recipient, "recipient must not be null");
            Objects.requireNonNull(subject, "subject must not be null");
            Objects.requireNonNull(body, "body must not be null");
            Objects.requireNonNull(correlationId, "correlationId must not be null");
        }
    }

    record DispatchResult(Message message, boolean deduplicated) {
    }
}
