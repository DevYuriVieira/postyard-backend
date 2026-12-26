CREATE TABLE messages (
    id UUID PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    correlation_id VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128),
    recipient VARCHAR(255) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    simulate_failure BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(32) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 3,
    worker_id VARCHAR(128),
    last_error TEXT,
    next_retry_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    CONSTRAINT uq_messages_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT chk_messages_status CHECK (status IN ('QUEUED', 'PROCESSING', 'RETRY_SCHEDULED', 'SENT', 'DEAD_LETTER')),
    CONSTRAINT chk_messages_attempts CHECK (attempt_count >= 0 AND max_attempts >= 1)
);

CREATE INDEX idx_messages_status_created_at ON messages (status, created_at DESC);
CREATE INDEX idx_messages_created_at ON messages (created_at DESC);
CREATE INDEX idx_messages_correlation_id ON messages (correlation_id);

CREATE TABLE delivery_attempts (
    id UUID PRIMARY KEY,
    message_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    attempt_number INT NOT NULL,
    worker_id VARCHAR(128) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    outcome VARCHAR(32) NOT NULL,
    error_message TEXT,
    duration_ms BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_delivery_attempts_message_attempt UNIQUE (message_id, attempt_number),
    CONSTRAINT chk_delivery_attempts_outcome CHECK (outcome IN ('SENT', 'FAILED')),
    CONSTRAINT chk_delivery_attempts_number CHECK (attempt_number >= 1)
);

CREATE INDEX idx_delivery_attempts_message_id ON delivery_attempts (message_id, attempt_number ASC);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    correlation_id VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_outbox_events_unpublished ON outbox_events (created_at ASC) WHERE published_at IS NULL;
