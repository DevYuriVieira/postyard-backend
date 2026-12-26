package com.postyard.dispatch.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface SpringDataDeliveryAttemptRepository extends JpaRepository<DeliveryAttemptJpaEntity, UUID> {

    List<DeliveryAttemptJpaEntity> findByMessageIdOrderByAttemptNumberAsc(UUID messageId);

    @Modifying
    @Query(value = """
            INSERT INTO delivery_attempts (
                id, message_id, attempt_number, worker_id, correlation_id,
                outcome, error_message, duration_ms, created_at
            )
            VALUES (
                :id, :messageId, :attemptNumber, :workerId, :correlationId,
                :outcome, CAST(:errorMessage AS TEXT), :durationMs, :createdAt
            )
            ON CONFLICT (message_id, attempt_number) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("messageId") UUID messageId,
            @Param("attemptNumber") int attemptNumber,
            @Param("workerId") String workerId,
            @Param("correlationId") String correlationId,
            @Param("outcome") String outcome,
            @Param("errorMessage") String errorMessage,
            @Param("durationMs") long durationMs,
            @Param("createdAt") Instant createdAt
    );
}
