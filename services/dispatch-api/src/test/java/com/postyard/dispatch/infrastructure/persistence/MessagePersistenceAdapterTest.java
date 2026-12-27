package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.domain.exception.DuplicateIdempotencyKeyException;
import com.postyard.dispatch.domain.model.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MessagePersistenceAdapterTest {

    @Mock
    private SpringDataMessageRepository messageRepository;
    @Mock
    private SpringDataDeliveryAttemptRepository attemptRepository;

    private MessagePersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new MessagePersistenceAdapter(messageRepository, attemptRepository);
    }

    @Test
    void shouldTranslateUniqueConstraintViolationWhenIdempotencyKeyIsPresent() {
        Message message = Message.createNew(
                UUID.randomUUID(), "corr-1", "idem-dup", "a@b.com", "Hi", "Body", false, 3, Instant.now()
        );
        when(messageRepository.saveAndFlush(any(MessageJpaEntity.class)))
                .thenThrow(new DataIntegrityViolationException("uq_messages_idempotency_key"));

        assertThatThrownBy(() -> adapter.save(message))
                .isInstanceOf(DuplicateIdempotencyKeyException.class)
                .hasMessageContaining("idem-dup");
    }

    @Test
    void shouldRethrowDataIntegrityViolationWhenNoIdempotencyKeyIsSet() {
        Message message = Message.createNew(
                UUID.randomUUID(), "corr-1", null, "a@b.com", "Hi", "Body", false, 3, Instant.now()
        );
        when(messageRepository.saveAndFlush(any(MessageJpaEntity.class)))
                .thenThrow(new DataIntegrityViolationException("other constraint"));

        assertThatThrownBy(() -> adapter.save(message))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
