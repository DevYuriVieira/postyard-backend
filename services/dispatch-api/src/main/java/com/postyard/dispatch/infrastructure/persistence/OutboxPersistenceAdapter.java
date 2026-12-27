package com.postyard.dispatch.infrastructure.persistence;

import com.postyard.dispatch.application.port.out.OutboxRepositoryPort;
import com.postyard.dispatch.domain.model.OutboxEvent;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class OutboxPersistenceAdapter implements OutboxRepositoryPort {

    private final SpringDataOutboxRepository outboxRepository;

    public OutboxPersistenceAdapter(SpringDataOutboxRepository outboxRepository) {
        this.outboxRepository = outboxRepository;
    }

    @Override
    public void save(OutboxEvent event) {
        outboxRepository.save(OutboxEventJpaEntity.fromDomain(event));
    }

    @Override
    public List<OutboxEvent> claimUnpublishedBatch(int batchSize) {
        return outboxRepository.claimUnpublishedBatch(batchSize)
                .stream()
                .map(OutboxEventJpaEntity::toDomain)
                .toList();
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        outboxRepository.markPublished(eventId, publishedAt);
    }

    @Override
    public int deletePublishedBefore(Instant cutoff) {
        return outboxRepository.deletePublishedBefore(cutoff);
    }
}
