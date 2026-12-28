# Postyard Backend - Architecture Specification

## 1. Engineering Principles & Constraints

- **100% English:** Code, identifiers, schemas, HTTP contracts, logs, and documentation.
- **Enforced Clean Architecture & Clean Code:** Pure `domain` <- `application` <- `infrastructure`. **ArchUnit** tests enforce zero Spring/JPA imports inside `domain` and `application`.
- **True Microservices (Zero Monolith, Database-per-Service):** `dispatch-api` and `delivery-worker` are independently built, packaged, and deployed services with independent `pom.xml` and `Dockerfile` definitions and zero shared runtime JARs.
- **Max 500 LOC per File (CI-Enforced) & Minimal Comments:** Small cohesive units; comments allowed strictly for critical non-obvious invariants.
- **Pragmatic Boundary (Anti-Overengineering):** Uses only `PostgreSQL 17`, `Redis 7`, `Mailpit`, and `Nginx` — eliminating silent production failure modes without adding Kafka, Kubernetes, or Service Mesh bloat.

---

## 2. Microservices Boundaries & Clean Architecture Layout

### Service 1: `services/dispatch-api` (HTTP/SSE Ingestion, Outbox & State Owner)
- **Networks:** `edge_net`, `db_net`, `queue_net`
- **Owns:** PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), `Idempotency-Key`, Transactional Outbox relay (`FOR UPDATE SKIP LOCKED`), Redis Stream outcome consumer (`XREADGROUP` + monotonic state transitions with `@Version`), RFC 9457 `ProblemDetail` error handling, `X-Correlation-ID` propagation, Prometheus metrics, and SSE streaming (`/api/events`).

```text
services/dispatch-api/src/main/java/com/postyard/dispatch/
  DispatchApiApplication.java
  domain/
    model/
      Message.java
      DeliveryAttempt.java
      MessageStatus.java
      OutboxEvent.java
      WorkerHeartbeat.java
      QueueMetrics.java
    exception/
      DuplicateIdempotencyKeyException.java
      IdempotencyKeyPayloadMismatchException.java
      MessageNotFoundException.java
      InvalidReplayStateException.java
  application/
    port/in/
      DispatchMessageUseCase.java
      DispatchBatchUseCase.java
      QueryMessagesUseCase.java
      ReplayDeadLetterUseCase.java
      ApplyDeliveryOutcomeUseCase.java
      RelayOutboxUseCase.java
      QueryClusterStateUseCase.java
    port/out/
      MessageRepositoryPort.java
      OutboxRepositoryPort.java
      JobStreamPublisherPort.java
      RealtimeStreamPort.java
      WorkerRegistryPort.java
    service/
      DispatchMessageService.java
      OutboxRelayService.java
      DeliveryOutcomeService.java
      ReplayDeadLetterService.java
      ClusterQueryService.java
  infrastructure/
    persistence/                  # JPA entities (@Version), Spring Data repos, Flyway, adapters
    messaging/                    # Redis Stream XADD jobs + XREADGROUP outcomes consumer + worker hash reader
    web/                          # REST controllers, CorrelationIdFilter, RFC 9457 GlobalExceptionHandler, SSE emitter
    config/                       # Bean wiring, RedisConfig, OpenApiConfig
```

### Service 2: `services/delivery-worker` (Stateless Scalable SMTP Consumer)
- **Networks:** **`queue_net` ONLY** (zero DB credentials, zero `db_net`, zero HTTP port).
- **Owns:** Durable Redis Stream consumption (`XREADGROUP` + `XACK`), orphan job crash recovery (`XPENDING` + `XCLAIM` after `30s` idle), post-SMTP deduplication guard (`SET EX 300`), real SMTP delivery to Mailpit (deterministic `Message-ID`), Full-Jitter exponential backoff (`ZSET`), DLQ routing, bounded `MAXLEN ~` outcome emission (`XADD postyard:stream:outcomes`), graceful `SIGTERM` drain, JSON logging with `correlationId` MDC, and container heartbeats.

```text
services/delivery-worker/src/main/java/com/postyard/worker/
  DeliveryWorkerApplication.java
  domain/
    model/
      ClaimedJobRecord.java
      DispatchJob.java
      DeliveryOutcome.java
      RetryPolicy.java            # Pure Full-Jitter exponential backoff: random(0, min(cap, base * 2^attempt))
  application/
    port/in/
      ProcessDispatchJobUseCase.java
      ReclaimOrphanJobsUseCase.java
      PromoteDueRetriesUseCase.java
      PublishHeartbeatUseCase.java
    port/out/
      JobStreamPort.java
      DeliveryDedupePort.java
      EmailTransportPort.java
      OutcomeStreamPublisherPort.java
      HeartbeatPort.java
    service/
      ProcessDispatchJobService.java
      OrphanReclaimService.java
      RetryPromotionService.java
      HeartbeatService.java
  infrastructure/
    messaging/                    # Redis Stream XREADGROUP/XACK/XPENDING+XCLAIM, ZSET retry, post-SMTP dedupe, graceful SIGTERM hook
    smtp/                         # JavaMailSender adapter -> Mailpit :1025 with deterministic Message-ID
    config/                       # Bean wiring, RedisConfig, Virtual Threads executor
```

---

## 3. Data Model (Owned Exclusively by `dispatch-api` · PostgreSQL 17 + Flyway)

### Table `messages`
- `id` (`UUID`, PK)
- `version` (`BIGINT`, NOT NULL — JPA `@Version` optimistic lock guarding monotonic state transitions)
- `correlation_id` (`VARCHAR(64)`, NOT NULL)
- `idempotency_key` (`VARCHAR(128)`, nullable, `UNIQUE`)
- `recipient` (`VARCHAR(255)`, NOT NULL)
- `subject` (`VARCHAR(200)`, NOT NULL)
- `body` (`TEXT`, NOT NULL)
- `simulate_failure` (`BOOLEAN`, NOT NULL, default `FALSE`)
- `status` (`VARCHAR(32)`, NOT NULL)
- `attempt_count` (`INT`, NOT NULL, default `0`)
- `max_attempts` (`INT`, NOT NULL, default `3`)
- `worker_id` (`VARCHAR(128)`, nullable — Docker container `HOSTNAME`)
- `last_error` (`TEXT`, nullable)
- `next_retry_at` (`TIMESTAMPTZ`, nullable)
- `created_at` (`TIMESTAMPTZ`, NOT NULL)
- `updated_at` (`TIMESTAMPTZ`, NOT NULL)
- `sent_at` (`TIMESTAMPTZ`, nullable)

### Table `delivery_attempts`
- `id` (`UUID`, PK)
- `message_id` (`UUID`, FK -> `messages.id` ON DELETE CASCADE)
- `attempt_number` (`INT`, NOT NULL)
- `worker_id` (`VARCHAR(128)`, NOT NULL)
- `correlation_id` (`VARCHAR(64)`, NOT NULL)
- `outcome` (`VARCHAR(32)`, NOT NULL — `SENT`, `FAILED`)
- `error_message` (`TEXT`, nullable)
- `duration_ms` (`BIGINT`, NOT NULL)
- `created_at` (`TIMESTAMPTZ`, NOT NULL)
- `UNIQUE (message_id, attempt_number)` — guarantees idempotent outcome persistence on redelivery

### Table `outbox_events`
- `id` (`UUID`, PK)
- `aggregate_id` (`UUID`, NOT NULL)
- `correlation_id` (`VARCHAR(64)`, NOT NULL)
- `payload` (`JSONB`, NOT NULL)
- `published_at` (`TIMESTAMPTZ`, nullable)
- `created_at` (`TIMESTAMPTZ`, NOT NULL)

---

## 4. End-to-End Delivery Invariants & Redis Stream Contracts

```mermaid
stateDiagram-v2
  [*] --> QUEUED: dispatch-api ACID commit (messages + outbox_events)
  QUEUED --> PROCESSING: OutboxRelay XADD -> worker XREADGROUP -> XADD outcome(PROCESSING)
  PROCESSING --> SENT: SMTP 250 OK -> XADD outcome(SENT) + XACK
  PROCESSING --> RETRY_SCHEDULED: Error & attempt < maxAttempts\nZADD retry (Full Jitter) + XADD outcome + XACK
  RETRY_SCHEDULED --> QUEUED: RetryPromoter -> XADD stream:jobs
  PROCESSING --> DEAD_LETTER: Error & attempt >= maxAttempts\nXADD stream:dlq + XADD outcome + XACK
  DEAD_LETTER --> QUEUED: POST /replay -> ACID outbox_events -> XADD stream:jobs
  SENT --> [*]
```

| Redis Key | Type | Role |
| :--- | :--- | :--- |
| `postyard:stream:jobs` | `STREAM` (group: `delivery-workers`, `MAXLEN ~ 10000`) | Durable at-least-once job delivery (`XADD` by Outbox relay, `XREADGROUP` / `XPENDING`+`XCLAIM 30s` / `XACK` by workers) |
| `postyard:stream:outcomes` | `STREAM` (group: `dispatch-api`, `MAXLEN ~ 10000`) | Durable delivery outcome feedback (`XADD` by workers, `XREADGROUP` / `XACK` by `dispatch-api`) |
| `postyard:stream:dlq` | `STREAM` (`MAXLEN ~ 5000`) | Dead-Letter Stream mirror for exhausted jobs |
| `postyard:queue:retry` | `ZSET` (score = due epoch ms) | Full-Jitter delayed retry queue promoted back into `postyard:stream:jobs` |
| `postyard:dedupe:{messageId}:{attempt}` | `STRING` (`EX 300`) | Post-SMTP delivery marker preventing duplicate sends after `XCLAIM` while re-emitting `SENT` if a worker died before `XACK` |
| `postyard:worker:{hostname}` | `HASH` (TTL 10s) | Active container heartbeats (`hostname`, `startedAt`, `lastBeatAt`, `processedCount`) |

---

## 5. Graceful Shutdown & Monotonic State Guarantees

- **Worker `SIGTERM` Drain & Consumer Cleanup:** On container scale-down or stop, `EmailWorkerLoop` stops polling `XREADGROUP`, drains any already-claimed micro-batch records within the `15s` shutdown deadline so scale-downs avoid `30s` PEL reclaim latency, and executes `XGROUP DELCONSUMER` once `pending == 0`.
- **Monotonic Transitions in `dispatch-api`:** Out-of-order redelivered events cannot regress a terminal `SENT` message back to `PROCESSING` or `RETRY_SCHEDULED`, protected by domain invariants + JPA `@Version` + `UNIQUE(message_id, attempt_number)`.
- **Strict Same-Origin Edge Boundary (Zero Wildcard CORS):** `dispatch-api` intentionally exposes no `@CrossOrigin` headers; all browser traffic enters through the same-origin Nginx reverse proxy (`:8088/api/*` -> `dispatch-api:8080/api/*`, mirrored locally via Angular CLI `proxy.conf.json`).
