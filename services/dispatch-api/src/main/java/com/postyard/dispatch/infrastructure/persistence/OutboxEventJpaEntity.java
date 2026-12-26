package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.domain.model.OutboxEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEventJpaEntity {

    @Id
    private UUID id;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OutboxEventJpaEntity() {
    }

    public static OutboxEventJpaEntity fromDomain(OutboxEvent event) {
        OutboxEventJpaEntity entity = new OutboxEventJpaEntity();
        entity.id = event.id();
        entity.aggregateId = event.aggregateId();
        entity.correlationId = event.correlationId();
        entity.payload = event.payloadJson();
        entity.publishedAt = event.publishedAt();
        entity.createdAt = event.createdAt();
        return entity;
    }

    public OutboxEvent toDomain() {
        return new OutboxEvent(
                id,
                aggregateId,
                correlationId,
                payload,
                publishedAt,
                createdAt
        );
    }
}
