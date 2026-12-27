# ADR-003: Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter Backoff & Idempotent Delivery

- **Status:** Accepted
- **Date:** 2026-12-25
- **Context:** Naive `RPUSH`/`BLPOP` + `Pub/Sub` designs lose in-flight messages if a worker is killed (`SIGKILL`/OOM) before SMTP completes, drop outcome events if `dispatch-api` restarts, and suffer from dual-write drift between PostgreSQL and Redis.

## Decision

Keep **Redis 7 (AOF)** as the single lightweight messaging broker (avoiding Kafka/RabbitMQ operational bloat) and enforce **production-grade durability and idempotency invariants** across all delivery paths:

1. **Zero Dual-Write via Transactional Outbox (`dispatch-api`):**
   - Persist `messages` and `outbox_events` in the same PostgreSQL ACID transaction. A lightweight poller using `FOR UPDATE SKIP LOCKED` publishes to `postyard:stream:jobs` (`XADD`) and marks `published_at`.
2. **Durable Bounded At-Least-Once Streams (`XREADGROUP` + `XACK` + `XPENDING`/`XCLAIM` + `MAXLEN ~`):**
   - `postyard:stream:jobs` (group `delivery-workers`, `MAXLEN ~ 10000`): If a worker dies mid-SMTP before `XACK`, peer workers automatically reclaim idle pending entries after `30s` via `XPENDING`/`XCLAIM`.
   - `postyard:stream:outcomes` (group `dispatch-api`, `MAXLEN ~ 10000`): Outcomes survive `dispatch-api` restarts and are acknowledged only after PostgreSQL commits.
3. **End-to-End Idempotency & Monotonicity:**
   - Producer side: `Idempotency-Key` enforced by PostgreSQL `UNIQUE` constraint, resolving concurrent duplicate races cleanly to `200 OK`.
   - Worker side: Post-SMTP Redis marker `SET postyard:dedupe:{messageId}:{attempt} {workerId} EX 300` + deterministic SMTP `Message-ID` prevents duplicate sends on `XCLAIM` redelivery while re-emitting `SENT` if the prior worker crashed before `XACK` (and retrying SMTP if it crashed before SMTP succeeded).
   - State-owner side: `UNIQUE(message_id, attempt_number)` + `@Version` optimistic locking + monotonic state transitions prevent out-of-order regression from terminal `SENT`.
4. **Full-Jitter Exponential Backoff + Graceful `SIGTERM` + Manual DLQ Replay:**
   - Retry delay uses Full Jitter `random(0, min(cap, base * 2^attempt))` in `postyard:queue:retry` (`ZSET`) to prevent thundering herds.
   - Exhausted jobs route to `postyard:stream:dlq` and support one-click `POST /api/messages/{id}/replay`.
   - Workers intercept `SIGTERM`, stop reading new jobs, drain in-flight SMTP delivery, emit outcome + `XACK`, and exit cleanly.

## Consequences

- **Positive:** Eliminates silent message loss across worker crashes, API restarts, and dual-writes — provable via automated `docker kill` chaos testing — while keeping the exact lean Redis 7 + PostgreSQL 17 footprint.
- **Trade-off:** Adds `outbox_events` polling (~250ms) and stream consumer-group initialization, both compact and well within the 500 LOC/file budget.
