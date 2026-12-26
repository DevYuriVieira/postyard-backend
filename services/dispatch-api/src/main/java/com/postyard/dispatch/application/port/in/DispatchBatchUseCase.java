package com.postyard.dispatch.application.port.in;

import com.postyard.dispatch.domain.model.Message;

import java.util.List;
import java.util.Objects;

public interface DispatchBatchUseCase {

    List<Message> dispatchBatch(DispatchBatchCommand command);

    record DispatchBatchCommand(
            String recipient,
            String subject,
            String body,
            int count,
            boolean simulateFailure,
            String correlationId
    ) {
        public DispatchBatchCommand {
            Objects.requireNonNull(recipient, "recipient must not be null");
            Objects.requireNonNull(subject, "subject must not be null");
            Objects.requireNonNull(body, "body must not be null");
            Objects.requireNonNull(correlationId, "correlationId must not be null");
            if (count < 1 || count > 100) {
                throw new IllegalArgumentException("count must be between 1 and 100");
            }
        }
    }
}
