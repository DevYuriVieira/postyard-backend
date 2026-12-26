package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.domain.model.OutboxEvent;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxRepositoryPort {

    void save(OutboxEvent event);

    List<OutboxEvent> claimUnpublishedBatch(int batchSize);

    void markPublished(UUID eventId, Instant publishedAt);

    int deletePublishedBefore(Instant cutoff);
}
