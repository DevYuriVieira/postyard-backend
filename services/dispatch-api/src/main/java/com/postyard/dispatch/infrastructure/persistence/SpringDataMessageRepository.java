package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.domain.model.MessageStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataMessageRepository extends JpaRepository<MessageJpaEntity, UUID> {

    Optional<MessageJpaEntity> findByIdempotencyKey(String idempotencyKey);

    Page<MessageJpaEntity> findByStatusOrderByCreatedAtDesc(MessageStatus status, Pageable pageable);

    Page<MessageJpaEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("SELECT m.status AS status, COUNT(m) AS total FROM MessageJpaEntity m GROUP BY m.status")
    List<StatusCountProjection> countGroupedByStatus();

    interface StatusCountProjection {
        MessageStatus getStatus();

        long getTotal();
    }
}
