package com.postyard.dispatch.application.port.in;

import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;

import java.util.List;
import java.util.UUID;

public interface QueryMessagesUseCase {

    MessagePage listMessages(MessageStatus status, int page, int size);

    MessageDetail getMessageDetail(UUID messageId);

    record MessagePage(
            List<Message> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
    }

    record MessageDetail(
            Message message,
            List<DeliveryAttempt> attempts
    ) {
    }
}
