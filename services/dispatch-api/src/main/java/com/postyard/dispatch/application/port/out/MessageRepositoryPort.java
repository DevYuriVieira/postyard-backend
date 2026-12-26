package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessagePage;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepositoryPort {

    Message save(Message message);

    Optional<Message> findById(UUID id);

    Optional<Message> findByIdempotencyKey(String idempotencyKey);

    MessagePage findAll(MessageStatus status, int page, int size);

    Map<MessageStatus, Long> countByStatus();

    void saveDeliveryAttemptIfAbsent(DeliveryAttempt attempt);

    List<DeliveryAttempt> findAttemptsByMessageId(UUID messageId);
}
