CREATE INDEX idx_outbox_events_published
    ON outbox_events (published_at ASC)
    WHERE published_at IS NOT NULL;
