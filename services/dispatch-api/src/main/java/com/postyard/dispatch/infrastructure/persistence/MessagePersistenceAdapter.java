package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessagePage;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.domain.exception.DuplicateIdempotencyKeyException;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class MessagePersistenceAdapter implements MessageRepositoryPort {

    private final SpringDataMessageRepository messageRepository;
    private final SpringDataDeliveryAttemptRepository attemptRepository;

    public MessagePersistenceAdapter(
            SpringDataMessageRepository messageRepository,
            SpringDataDeliveryAttemptRepository attemptRepository
    ) {
        this.messageRepository = messageRepository;
        this.attemptRepository = attemptRepository;
    }

    @Override
    public Message save(Message message) {
        try {
            MessageJpaEntity saved = messageRepository.saveAndFlush(MessageJpaEntity.fromDomain(message));
            return saved.toDomain();
        } catch (DataIntegrityViolationException ex) {
            if (message.getIdempotencyKey() != null) {
                throw new DuplicateIdempotencyKeyException(message.getIdempotencyKey(), ex);
            }
            throw ex;
        }
    }

    @Override
    public Optional<Message> findById(UUID id) {
        return messageRepository.findById(id).map(MessageJpaEntity::toDomain);
    }

    @Override
    public Optional<Message> findByIdempotencyKey(String idempotencyKey) {
        return messageRepository.findByIdempotencyKey(idempotencyKey).map(MessageJpaEntity::toDomain);
    }

    @Override
    public MessagePage findAll(MessageStatus status, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size);
        Page<MessageJpaEntity> result = status == null
                ? messageRepository.findAllByOrderByCreatedAtDesc(pageable)
                : messageRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        List<Message> items = result.getContent().stream().map(MessageJpaEntity::toDomain).toList();
        return new MessagePage(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public Map<MessageStatus, Long> countByStatus() {
        Map<MessageStatus, Long> counts = new EnumMap<>(MessageStatus.class);
        for (SpringDataMessageRepository.StatusCountProjection row : messageRepository.countGroupedByStatus()) {
            counts.put(row.getStatus(), row.getTotal());
        }
        return counts;
    }

    @Override
    public void saveDeliveryAttemptIfAbsent(DeliveryAttempt attempt) {
        attemptRepository.insertIfAbsent(
                attempt.id(),
                attempt.messageId(),
                attempt.attemptNumber(),
                attempt.workerId(),
                attempt.correlationId(),
                attempt.outcome().name(),
                attempt.errorMessage(),
                attempt.durationMs(),
                attempt.createdAt()
        );
    }

    @Override
    public List<DeliveryAttempt> findAttemptsByMessageId(UUID messageId) {
        return attemptRepository.findByMessageIdOrderByAttemptNumberAsc(messageId)
                .stream()
                .map(DeliveryAttemptJpaEntity::toDomain)
                .toList();
    }
}
