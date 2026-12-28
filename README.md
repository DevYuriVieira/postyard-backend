# Postyard Backend

<div align="center">

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Virtual Threads](https://img.shields.io/badge/Virtual%20Threads-Project%20Loom-437291?logo=openjdk&logoColor=white)](https://openjdk.org/projects/loom/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17%20Alpine-336791?logo=postgresql&logoColor=white)](#en-6-persistence)
[![Redis 7 Streams](https://img.shields.io/badge/Redis-7%20Streams%20%26%20ZSET-DC382D?logo=redis&logoColor=white)](#en-8-redis-streams)
[![Flyway](https://img.shields.io/badge/Flyway-V1--V2%20Migrations-CC0202?logo=flyway&logoColor=white)](#en-6-persistence)
[![ArchUnit](https://img.shields.io/badge/ArchUnit-5%20Rules%20Passing-0A66C2)](#en-4-clean-architecture)
[![Tests](https://img.shields.io/badge/Tests-56%20Surefire%20%7C%200%20Failures-brightgreen?logo=junit5&logoColor=white)](#en-15-testing)
[![JaCoCo](https://img.shields.io/badge/JaCoCo-92.66%25%20API%20%7C%2088.94%25%20Worker-brightgreen)](#en-15-testing)
[![Trivy](https://img.shields.io/badge/Trivy%20OCI-0%20Critical%20%7C%200%20High-brightgreen?logo=aquasec&logoColor=white)](#en-16-docker)
[![Docker](https://img.shields.io/badge/Docker-3%20Isolated%20Networks-2496ED?logo=docker&logoColor=white)](#en-16-docker)
[![Postyard Backend CI](https://github.com/DevYuriVieira/postyard-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/DevYuriVieira/postyard-backend/actions/workflows/ci.yml)

**Event-Driven Microservices Platform for Asynchronous Email Dispatch & Scalable Worker Orchestration**<br>
*Two independent Java 21 + Spring Boot 4.2.1 microservices (`dispatch-api` & `delivery-worker`) engineered with ArchUnit-enforced Clean Architecture, PostgreSQL 17 Transactional Outbox (`FOR UPDATE SKIP LOCKED`), Redis 7 Streams (`XPENDING`/`XCLAIM`), Full-Jitter exponential backoff, post-SMTP deduplication, RFC 9457 `ProblemDetail`, real-time SSE, hardened non-root containers across 3 isolated Docker networks, and reproducible `SIGKILL` chaos recovery.*

Companion front-end console: **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** *(Angular 22 100% TypeScript SFCs + Hardened Non-Root Alpine 3.24 / Nginx 1.30 Reverse Proxy)*

[🇺🇸 English](#-english) &nbsp;•&nbsp; [🇧🇷 Português](#-português)

</div>

---

<a name="-english"></a>
# 🇺🇸 English

## Executive Engineering Summary

| Engineering Area | Implementation in Postyard Backend |
|---|---|
| **Architectural Style** | **2 Independent Microservices** (`services/dispatch-api` + `services/delivery-worker`) with independent `pom.xml`, independent multi-stage `Dockerfile`, zero shared runtime JARs, and strict **Database-per-Service** isolation |
| **Clean Architecture Governance** | Strict `domain` &larr; `application` &larr; `infrastructure` dependency inversion enforced at build time by **5 ArchUnit rules** (`CleanArchitectureTest` + `WorkerCleanArchitectureTest`), proving zero Spring/JPA/Web dependencies inside `domain`/`application` and zero DB/Web dependencies inside `delivery-worker` |
| **Runtime & Platform** | **Java 21 LTS** with **Project Loom Virtual Threads** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.1** (Spring Framework 7, Hibernate 7.4, Jackson 3 `tools.jackson.*`) |
| **Relational Persistence** | **PostgreSQL 17 Alpine** owned exclusively by `dispatch-api` + **Flyway (`V1`–`V2`)**, `ddl-auto: validate`, `open-in-view: false`, UTC JDBC timezone, JPA `@Version` optimistic locking, and `UNIQUE(message_id, attempt_number)` |
| **Zero Dual-Write Outbox** | **Transactional Outbox** (`messages` + `outbox_events` committed in the same ACID transaction), multi-instance polling via `FOR UPDATE SKIP LOCKED`, partial index on `published_at IS NULL`, and bounded 500-row retention purge (`V2` partial index) |
| **Durable Stream Messaging** | **Redis 7 (AOF)** Streams (`postyard:stream:jobs`, `postyard:stream:outcomes`, `postyard:stream:dlq`) with `XREADGROUP`, post-commit `XACK`, `XPENDING`/`XCLAIM` orphan recovery (`30s` default idle), and bounded `MAXLEN ~` trimming |
| **Retries, Backoff & DLQ** | **Full-Jitter Exponential Backoff** (`random(0, min(30s, 1s * 2^attempt))`) scheduled in Redis `ZSET` (`postyard:queue:retry`), atomic `ZREM` promotion across scaled workers, DLQ routing, and one-click `POST /api/messages/{id}/replay` |
| **End-to-End Idempotency** | Producer: `Idempotency-Key` (`UNIQUE` + concurrent race recovery to `200 OK` + `X-Idempotency-Replayed: true`, `422 Unprocessable Content` on payload mismatch). Worker: post-SMTP marker (`SET EX 300`) with `SENT` re-emission + deterministic SMTP `Message-ID`. State owner: monotonic state machine + `@Version` |
| **Graceful `SIGTERM` Drain** | Headless worker (`web-application-type: none`) runs its loop on a non-daemon platform thread; on `SIGTERM`, stops polling new records, drains the already-claimed micro-batch within `15s`, removes its heartbeat, and prunes idle consumers via `XGROUP DELCONSUMER` |
| **Real-Time Telemetry & SSE** | Named **Server-Sent Events** (`GET /api/events` — `CONNECTED`, `HEARTBEAT`, `MESSAGE_*`) via thread-safe `SseEmitterHub` (per-emitter sync, 200 subscriber cap -> `503`), plus live container heartbeats (`postyard:worker:{hostname}`, `TTL 10s`) |
| **Observability & Error Contract** | End-to-end **`X-Correlation-ID`** propagation (HTTP &rarr; Outbox &rarr; Redis Streams &rarr; SMTP headers &rarr; MDC), **Logstash JSON** console logs, **RFC 9457 `ProblemDetail`** (`GlobalExceptionHandler`), **OpenAPI 3** (`/api/docs`, `/api/swagger-ui.html`), and **Micrometer/Prometheus** (`/actuator/prometheus`) |
| **Email Delivery Verification** | Real **SMTP delivery** (`JavaMailSender` with overridden `MimeMessage.updateMessageID()`) captured in **Mailpit** (`:1025` SMTP / `:8025` Web UI) |
| **3-Network Docker Hardening** | 3 explicit networks (`edge_net`, internal `db_net`, internal `queue_net`), zero exposed DB/Redis ports in base `compose.yaml`, multi-stage Alpine JRE 21 images running as **non-root `UID/GID 1001:1001`**, `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true`, and `mem_limit`/`cpus` |
| **Automated Testing & Coverage** | **56 Surefire tests** (`33` `dispatch-api` + `23` `delivery-worker`, `0` failures) across Unit, Mockito, ArchUnit, Bilateral JSON Contract, `@WebMvcTest`, and **Testcontainers** (`PostgreSQL 17` + `Redis 7`). **JaCoCo** (gate `&ge; 80%` enforced): **`92.66%` lines** (`dispatch-api`) & **`88.94%` lines** (`delivery-worker`) |
| **CI/CD, Hygiene & Chaos Proof** | SHA-pinned `.github/workflows/ci.yml`: `<= 500 LOC/file` gate (`scripts/check-loc.sh`), Maven + ArchUnit + Testcontainers + JaCoCo, **Trivy OCI scan** (`0` `CRITICAL`/`HIGH`), and automated **30-email `SIGKILL` chaos recovery proof** (`scripts/verify-chaos.sh`) |

---

## Table of Contents

<details open>
<summary><b>Click to expand / collapse full table of contents (22 sections)</b></summary>

### Part I: Origin, Architecture & Domain Invariants
- [1. Overview & Cod3r Modernization Reference](#en-1-overview)
- [2. Microservices Boundaries & Core Capabilities](#en-2-capabilities)
- [3. System Architecture (3 Isolated Docker Networks)](#en-3-architecture)
- [4. Clean Architecture & ArchUnit Guardrails](#en-4-clean-architecture)
- [5. Domain Model & Monotonic State Machine](#en-5-domain-model)
- [6. PostgreSQL 17 Persistence & Flyway Migrations (V1–V2)](#en-6-persistence)

### Part II: Outbox, Redis Streams, Idempotency & Fault Tolerance
- [7. Transactional Outbox & Bounded Retention Lifecycle](#en-7-outbox)
- [8. Redis 7 Streams, Orphan Recovery & Full-Jitter Retries](#en-8-redis-streams)
- [9. Bilateral Stream JSON Contracts & End-to-End Sequence](#en-9-contracts)
- [10. End-to-End Idempotency & Graceful SIGTERM Shutdown](#en-10-idempotency)
- [11. Failure Scenarios Matrix & Observed Guarantees](#en-11-failures)

### Part III: API Surface, Error Handling, Observability & Quality Gates
- [12. Complete REST API & SSE Inventory with JSON & cURL](#en-12-api)
- [13. RFC 9457 ProblemDetail, Same-Origin Edge & Correlation Tracing](#en-13-errors-tracing)
- [14. Observability: Logstash JSON, Micrometer & Prometheus](#en-14-observability)
- [15. Automated Testing Strategy, 23 Test Suites & JaCoCo Coverage](#en-15-testing)

### Part IV: Containers, Chaos Proof, Operations, ADRs & SRE Runbooks
- [16. Container Hardening, 3-Network Compose & Trivy CI](#en-16-docker)
- [17. Reproducible SIGKILL Chaos Recovery Proof](#en-17-chaos)
- [18. Repository Layout & Complete Technology Stack](#en-18-layout-stack)
- [19. Getting Started & Full Configuration Reference](#en-19-getting-started)
- [20. Architecture Decision Records & Deliberate Scope](#en-20-adrs)
- [21. Operational SRE Runbooks](#en-21-runbooks)
- [22. Roadmap & Author](#en-22-author)

</details>

---

<a id="en-1-overview"></a>
## 1. Overview & Cod3r Modernization Reference

**Postyard Backend** is inspired by the capstone architecture (**Chapter 6: Multi-Container Email Sender with Scalable Workers**) from the classic **Curso de Docker** by **Cod3r** (*Juracy Filho & Leonardo Leitão*, v1.0, 2017).

Asynchronous email dispatch appears deceptively simple in tutorials (`RPUSH`/`BLPOP` + `Pub/Sub`), yet naive implementations silently lose customer communications under four production realities:

1. **Dual-Write Drift Between Database and Broker:** If `dispatch-api` commits a message to PostgreSQL and crashes (or Redis drops) before publishing to the queue, the email remains stuck in `QUEUED` forever. Postyard eliminates dual-writes via a **Transactional Outbox** (`messages` + `outbox_events` in one ACID transaction) relayed with `FOR UPDATE SKIP LOCKED`.
2. **Silent Job Loss on Worker `SIGKILL` / OOM:** With Redis `BLPOP`, popping an item removes it from the queue immediately; if the container dies mid-SMTP, the email vanishes. Postyard uses **Redis 7 Streams** (`XREADGROUP` + `XACK` + `XPENDING`/`XCLAIM`) so surviving worker replicas automatically reclaim orphaned pending jobs.
3. **Duplicate Emails on Crash After SMTP:** At-least-once stream recovery introduces redelivery when a worker crashes *after* SMTP `250 OK` but *before* `XACK`. Postyard pairs a **post-SMTP Redis delivery marker** (`SET EX 300`, re-emitting `SENT` without re-sending SMTP) with a **deterministic SMTP `Message-ID`** header and database `UNIQUE(message_id, attempt_number)` + `@Version` monotonicity.
4. **Thundering Herd on SMTP Recovery & Lost Status Events:** Fixed retry delays hammer recovering mail servers simultaneously, while Redis `Pub/Sub` drops status updates whenever `dispatch-api` restarts. Postyard applies **Full-Jitter exponential backoff** in a Redis `ZSET` (`postyard:queue:retry`) and streams all worker outcomes durably over `postyard:stream:outcomes`.

| Dimension | Original Cod3r Apostila (2017) | Postyard Modernization (2026) |
|---|---|---|
| **Architecture** | Python 3.6 scripts (`Bottle` + `worker.py`) | **2 Independent Microservices** (`dispatch-api` + `delivery-worker`) in **Java 21 + Spring Boot 4.2.1** (Clean Architecture + ArchUnit) |
| **Front-End & Edge** | Static HTML + `nginx:1.13` | **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** (Angular 22 100% TS SFCs · Zoneless Signals) + **Hardened Non-Root Alpine 3.24 / Nginx 1.30** (`UID 1001`, CSP, Rate Limit, `X-Correlation-ID`, Zero-Buffer SSE) |
| **Database & Consistency** | `postgres:9.6` + manual `init.sql` | **PostgreSQL 17** owned solely by `dispatch-api` + **Flyway (`V1`–`V2`)** + **Transactional Outbox (`SKIP LOCKED`)** + optimistic `@Version` |
| **Messaging & Reliability** | `redis:3.2` (`RPUSH`/`BLPOP`) + `sleep(15)` | **Redis 7 Streams (`XREADGROUP`/`XACK`/`XPENDING`/`XCLAIM` + `MAXLEN ~`)** + **Full-Jitter Exponential Backoff** + **Post-SMTP Dedupe** + **DLQ Replay** + **Graceful `SIGTERM`** |
| **Observability & Errors** | Unstructured `print()` | End-to-end **`X-Correlation-ID`**, Logstash JSON logs, **RFC 9457 `ProblemDetail`**, `/actuator/prometheus`, live Worker Heartbeats |
| **Email Delivery** | Simulated console output | Real **SMTP delivery** with deterministic `Message-ID` captured in **Mailpit** (`:8025`) |
| **Docker & Security** | `docker-compose` v1, root containers | **Compose V2**, 3 isolated networks, `UID 1001:1001`, `read_only`, `cap_drop: [ALL]`, `no-new-privileges`, `mem_limit`/`cpus`, **Trivy** CI + `SIGKILL` chaos proof |

---

<a id="en-2-capabilities"></a>
## 2. Microservices Boundaries & Core Capabilities

### Service 1: `services/dispatch-api` (HTTP/SSE Ingestion, Outbox & State Owner)
- **Networks:** `edge_net`, `db_net`, `queue_net`
- **Owns:** PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), single & batch (`1..100`) email ingestion, `Idempotency-Key` deduplication and payload-mismatch validation (`422`), Transactional Outbox relay (`FOR UPDATE SKIP LOCKED`) and sliced retention purge, durable Redis Stream outcome consumer (`XREADGROUP` + `XPENDING`/`XCLAIM`), manual DLQ replay, RFC 9457 `ProblemDetail` error handling, OpenAPI 3 documentation, Prometheus metrics, and SSE broadcasting (`/api/events`).

### Service 2: `services/delivery-worker` (Headless Scalable SMTP Consumer)
- **Networks:** **`queue_net` ONLY** (zero database credentials, zero `db_net`, zero HTTP port, `web-application-type: none`).
- **Owns:** Durable Redis Stream consumption (`XREADGROUP` + `XACK`), orphan job recovery (`XPENDING` + `XCLAIM` after `30s` idle), post-SMTP deduplication marker (`SET EX 300`) with `SENT` re-emission, real SMTP delivery against Mailpit `:1025` with deterministic `Message-ID`, Full-Jitter exponential backoff (`ZSET` retry queue + atomic `ZREM` promotion), DLQ stream routing, bounded `SIGTERM` micro-batch drain + idle consumer pruning (`XGROUP DELCONSUMER`), and container `HOSTNAME` heartbeats.

---

<a id="en-3-architecture"></a>
## 3. System Architecture (3 Isolated Docker Networks)

```mermaid
flowchart LR
  User["Browser / Client"] -->|"HTTP :8088"| Nginx["postyard-frontend\n(Angular 22 + Hardened Nginx UID 1001)\nCSP + Rate Limit + X-Correlation-ID + SSE"]

  subgraph edge_net["Network: edge_net (postyard_edge_net)"]
    Nginx -->|"/api/* & /api/events"| API["dispatch-api\n(Spring Boot 4.2.1 · Clean Arch · UID 1001)"]
  end

  subgraph db_net["Network: db_net (internal · API & DB only)"]
    API -->|"ACID Messages + Outbox\n(FOR UPDATE SKIP LOCKED)"| PG[("PostgreSQL 17 Alpine\nmessages · delivery_attempts · outbox_events")]
  end

  subgraph queue_net["Network: queue_net (internal)"]
    API -->|"XADD stream:jobs\nXREADGROUP stream:outcomes"| Redis[("Redis 7 Alpine (AOF)\nstream:jobs · stream:outcomes\nretry ZSET · dlq · dedupe · heartbeats")]
    Redis -->|"XREADGROUP + XPENDING/XCLAIM\nXADD stream:outcomes"| W1["delivery-worker-1"]
    Redis -->|"XREADGROUP + XPENDING/XCLAIM\nXADD stream:outcomes"| W2["delivery-worker-2"]
    Redis -->|"XREADGROUP + XPENDING/XCLAIM\nXADD stream:outcomes"| W3["delivery-worker-3"]
    W1 -->|"SMTP :1025"| Mailpit["Mailpit\n(SMTP Sink :1025 + Web UI :8025)"]
    W2 -->|"SMTP :1025"| Mailpit
    W3 -->|"SMTP :1025"| Mailpit
  end
```

---

<a id="en-4-clean-architecture"></a>
## 4. Clean Architecture & ArchUnit Guardrails

Both microservices enforce strict inward-pointing dependencies verified automatically on every `mvn test` execution:

```text
  ┌─────────────────────────────────────────────────────────────────────┐
  │  infrastructure (REST, SSE, JPA, Flyway, Redis Streams, SMTP, Bean) │
  │  - Implements outbound ports and adapts external I/O                │
  └───────────────────────────────┬─────────────────────────────────────┘
                                  │ calls inbound ports / implements outbound ports
  ┌───────────────────────────────▼─────────────────────────────────────┐
  │  application (Use Case Interfaces, Ports, Application Services)     │
  │  - Orchestrates transactions, metrics, and domain state transitions │
  │  - Zero Spring / JPA / Jackson / Jakarta Mail imports               │
  └───────────────────────────────┬─────────────────────────────────────┘
                                  │ operates on
  ┌───────────────────────────────▼─────────────────────────────────────┐
  │  domain (Pure Models, Enums, RetryPolicy, Domain Exceptions)        │
  │  - Pure Java 21 only — zero framework or outer-layer dependencies   │
  └─────────────────────────────────────────────────────────────────────┘
```

| # | Service | ArchUnit Rule | Governance Objective |
|---|---|---|---|
| **1** | `dispatch-api` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Blocks `org.springframework..`, `jakarta.persistence..`, `org.hibernate..`, `tools.jackson..`, `com.fasterxml.jackson..`, `..application..`, and `..infrastructure..` from `..domain..` |
| **2** | `dispatch-api` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Keeps use cases pure Java with zero Spring/JPA/Jackson/adapter coupling |
| **3** | `delivery-worker` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Isolates `DispatchJob`, `DeliveryOutcome`, `ClaimedJobRecord`, and `RetryPolicy` from Spring, Jakarta Mail, and Jackson |
| **4** | `delivery-worker` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Keeps worker orchestration (`ProcessDispatchJobService`, `OrphanReclaimService`, `RetryPromotionService`, `HeartbeatService`) framework-free |
| **5** | `delivery-worker` | `workerMustNotDependOnDatabaseOrWebFrameworks` | Enforces **Database-per-Service** mechanically: forbids `jakarta.persistence..`, `org.hibernate..`, `javax.sql..`, `java.sql..`, `org.postgresql..`, `org.springframework.web..`, and `org.springframework.data.jpa..` anywhere in `com.postyard.worker..` |

---

<a id="en-5-domain-model"></a>
## 5. Domain Model & Monotonic State Machine

### Domain Models (`dispatch-api` & `delivery-worker`)

```mermaid
classDiagram
    class Message {
        +UUID id
        +Long version
        +String correlationId
        +String idempotencyKey
        +String recipient
        +String subject
        +String body
        +boolean simulateFailure
        +MessageStatus status
        +int attemptCount
        +int maxAttempts
        +String workerId
        +String lastError
        +Instant nextRetryAt
        +Instant createdAt
        +Instant updatedAt
        +Instant sentAt
        +applyDeliveryOutcome(DeliveryOutcomeEvent, Instant) boolean
        +replay(String, int, Instant) void
        +matchesIdempotentPayload(String, String, String, boolean) boolean
    }

    class DeliveryAttempt {
        +UUID id
        +UUID messageId
        +int attemptNumber
        +String workerId
        +String correlationId
        +AttemptOutcome outcome
        +String errorMessage
        +long durationMs
        +Instant createdAt
    }

    class OutboxEvent {
        +UUID id
        +UUID aggregateId
        +String correlationId
        +String payload
        +Instant publishedAt
        +Instant createdAt
    }

    class DispatchJob {
        +UUID messageId
        +String correlationId
        +String recipient
        +String subject
        +String body
        +boolean simulateFailure
        +int attemptNumber
        +int maxAttempts
        +Instant createdAt
        +nextAttempt() DispatchJob
        +deterministicMessageId() String
    }

    class RetryPolicy {
        +long baseDelayMs
        +long maxDelayMs
        +canRetry(int, int) boolean
        +computeDelay(int) Duration
    }

    Message "1" *-- "0..*" DeliveryAttempt : audit trail
    Message "1" --> "1..*" OutboxEvent : transactional outbox
    OutboxEvent ..> DispatchJob : JSON payload over stream:jobs
    DispatchJob ..> RetryPolicy : Full-Jitter backoff
```

### Monotonic Message Lifecycle (`MessageStatus`)

```mermaid
stateDiagram-v2
  [*] --> QUEUED: dispatch-api ACID commit (messages + outbox_events)
  QUEUED --> PROCESSING: OutboxRelay XADD -> worker XREADGROUP -> XADD outcome(PROCESSING)
  PROCESSING --> SENT: SMTP 250 OK -> marker EX 300 -> XADD outcome(SENT) + XACK
  PROCESSING --> RETRY_SCHEDULED: Error & attempt < maxAttempts\nZADD retry (Full Jitter) + XADD outcome + XACK
  RETRY_SCHEDULED --> QUEUED: RetryPromoter (atomic ZREM) -> XADD stream:jobs
  PROCESSING --> DEAD_LETTER: Error & attempt >= maxAttempts\nXADD stream:dlq + XADD outcome + XACK
  DEAD_LETTER --> QUEUED: POST /replay -> ACID outbox_events -> XADD stream:jobs
  SENT --> [*]
```

- **Monotonic Transition Guard (`Message.applyDeliveryOutcome`):** Terminal `SENT` messages never regress on late or out-of-order redelivered stream events, and events carrying an `attemptNumber < this.attemptCount` are silently ignored.
- **Audit-Preserving Replay (`Message.replay`):** Replaying a `DEAD_LETTER` message keeps `attemptCount` monotonic and increases `maxAttempts` by `replayAdditionalAttempts`, preserving `UNIQUE(message_id, attempt_number)` and the full historical SMTP failure trail.

---

<a id="en-6-persistence"></a>
## 6. PostgreSQL 17 Persistence & Flyway Migrations (V1–V2)

Schema ownership belongs exclusively to `services/dispatch-api` with `hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false`, and UTC JDBC timezone:

```sql
-- V1__create_postyard_schema.sql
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

-- V2__add_outbox_published_index.sql
CREATE INDEX idx_outbox_events_published
    ON outbox_events (published_at ASC)
    WHERE published_at IS NOT NULL;
```

---

<a id="en-7-outbox"></a>
## 7. Transactional Outbox & Bounded Retention Lifecycle

- **Atomic Commit:** `DispatchMessageService` and `ReplayDeadLetterService` persist `Message` and `OutboxEvent` inside the exact same PostgreSQL ACID transaction (`TransactionPort`). If Redis is unreachable during HTTP ingestion, accepted requests remain durably queued in `outbox_events`.
- **Contention-Free Multi-Instance Relay:** `OutboxRelayService` polls unpublished rows in batches of `50` every `250ms` using `SELECT * FROM outbox_events WHERE published_at IS NULL ORDER BY created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED`, publishes each entry via `XADD postyard:stream:jobs`, and marks `published_at` per row. If Redis fails mid-batch, already-published rows still commit their `published_at` timestamp instead of rolling back and causing duplicate stream pushes.
- **Bounded 500-Row Retention Purge:** Hourly cleanup deletes published outbox rows older than `24h` in bounded `500`-row slices (`ctid IN (SELECT ctid FROM outbox_events WHERE published_at IS NOT NULL AND published_at < :cutoff ORDER BY published_at ASC LIMIT 500)`), backed by `idx_outbox_events_published` (`V2`) so retention never causes long table locks or vacuum spikes.

---

<a id="en-8-redis-streams"></a>
## 8. Redis 7 Streams, Orphan Recovery & Full-Jitter Retries

| Redis Key | Type | Role & Bounds |
|---|---|---|
| `postyard:stream:jobs` | `STREAM` (group: `delivery-workers`, `MAXLEN ~ 10000`) | Durable at-least-once job delivery (`XADD` by Outbox relay, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` by workers) |
| `postyard:stream:outcomes` | `STREAM` (group: `dispatch-api`, `MAXLEN ~ 10000`) | Durable outcome feedback (`XADD` by workers, `XREADGROUP` / `XPENDING`+`XCLAIM` / post-commit `XACK` by `dispatch-api`) |
| `postyard:stream:dlq` | `STREAM` (`MAXLEN ~ 5000`) | Dead-Letter Stream mirror for exhausted jobs (`attemptNumber >= maxAttempts`) |
| `postyard:queue:retry` | `ZSET` (score = due epoch ms) | Full-Jitter delayed retry queue (`random(0, min(30s, 1s * 2^attempt))`); atomic `ZREM` claims single promotion ownership across scaled workers |
| `postyard:dedupe:{messageId}:{attempt}` | `STRING` (`EX 300`) | Post-SMTP delivery marker preventing duplicate sends after `XCLAIM` while re-emitting `SENT` if a worker crashed before `XACK` |
| `postyard:worker:{hostname}` | `HASH` (`TTL 10s`) | Active container heartbeats (`hostname`, `startedAt`, `lastBeatAt`, `processedCount`) published every `3s` |

---

<a id="en-9-contracts"></a>
## 9. Bilateral Stream JSON Contracts & End-to-End Sequence

Because `dispatch-api` and `delivery-worker` share **zero runtime JARs**, both services validate their wire payloads independently via dedicated contract tests (`DispatchStreamContractTest` and `StreamPayloadContractTest`).

### `postyard:stream:jobs` Payload (`DispatchJobPayload` <-> `DispatchJob`)
```json
{
  "messageId": "9c6f8364-53d0-4d34-9c9c-39e2b38c6d12",
  "correlationId": "trace-demo-001",
  "recipient": "ops@postyard.dev",
  "subject": "Welcome",
  "body": "Hello from Postyard",
  "simulateFailure": false,
  "attemptNumber": 1,
  "maxAttempts": 3,
  "createdAt": "2026-12-27T18:00:00Z"
}
```

### `postyard:stream:outcomes` Payload (`DeliveryOutcome` <-> `DeliveryOutcomeEvent`)
```json
{
  "messageId": "9c6f8364-53d0-4d34-9c9c-39e2b38c6d12",
  "correlationId": "trace-demo-001",
  "workerId": "delivery-worker-2",
  "outcomeType": "SENT",
  "attemptNumber": 1,
  "errorMessage": null,
  "durationMs": 18,
  "nextRetryAt": null,
  "occurredAt": "2026-12-27T18:00:01Z"
}
```

### End-to-End Dispatch Sequence

```mermaid
sequenceDiagram
  autonumber
  participant C as Browser / Nginx Edge
  participant A as dispatch-api
  participant PG as PostgreSQL 17
  participant R as Redis 7 Streams
  participant W as delivery-worker (1..N)
  participant M as Mailpit SMTP

  C->>A: POST /api/messages (Idempotency-Key, X-Correlation-ID)
  A->>PG: BEGIN -> INSERT messages + INSERT outbox_events -> COMMIT
  A-->>C: 202 Accepted + SSE MESSAGE_QUEUED
  A->>PG: SELECT outbox_events FOR UPDATE SKIP LOCKED
  A->>R: XADD postyard:stream:jobs (MAXLEN ~ 10000)
  A->>PG: UPDATE outbox_events SET published_at = NOW()
  W->>R: XREADGROUP delivery-workers (BLOCK 1s)
  W->>R: XADD postyard:stream:outcomes (PROCESSING)
  W->>M: SMTP SEND (deterministic Message-ID + X-Correlation-ID)
  M-->>W: 250 OK
  W->>R: SET postyard:dedupe:{id}:{attempt} {workerId} EX 300
  W->>R: XADD postyard:stream:outcomes (SENT) + XACK jobs
  A->>R: XREADGROUP dispatch-api (stream:outcomes)
  A->>PG: BEGIN -> INSERT delivery_attempts (ON CONFLICT DO NOTHING) + UPDATE messages (@Version) -> COMMIT
  A->>R: XACK postyard:stream:outcomes
  A-->>C: SSE event:MESSAGE_SENT
```

---

<a id="en-10-idempotency"></a>
## 10. End-to-End Idempotency & Graceful SIGTERM Shutdown

1. **HTTP Ingestion (`dispatch-api`):** Optional `Idempotency-Key` header enforced by `UNIQUE(idempotency_key)`. Exact payload replay (including concurrent insert races caught via `DuplicateIdempotencyKeyException`) returns `200 OK` with `X-Idempotency-Replayed: true`. Reusing a key with a different recipient, subject, body, or `simulateFailure` flag returns `422 Unprocessable Content` (`urn:postyard:error:idempotency-key-payload-mismatch`).
2. **SMTP Execution (`delivery-worker`):** The worker writes `postyard:dedupe:{messageId}:{attempt}` **only after SMTP succeeds** (`EX 300`) and overrides `MimeMessage.updateMessageID()` with `<postyard.{messageId}.attempt-{attempt}@postyard.local>`. If a worker crashes before SMTP, the peer retries SMTP cleanly; if it crashes after SMTP and before `XACK`, the peer detects the marker, skips duplicate SMTP, re-emits `SENT`, and `XACK`s.
3. **Graceful `SIGTERM` Drain & Consumer Pruning:** Headless `delivery-worker` (`web-application-type: none`) runs `EmailWorkerLoop` on a non-daemon platform thread (`Thread.ofPlatform().daemon(false)`). On `SIGTERM` (`stop_grace_period: 20s`), it stops polling `XREADGROUP`, finishes draining every record in its already-claimed micro-batch within the `15s` shutdown deadline, removes its heartbeat key, and calls `XGROUP DELCONSUMER` once `pending == 0` so scaled container churn never leaks stale Redis consumer metadata.

---

<a id="en-11-failures"></a>
## 11. Failure Scenarios Matrix & Observed Guarantees

| Failure Scenario | System Behavior | Observed Guarantee |
|---|---|---|
| **Worker killed (`SIGKILL`/OOM) mid-SMTP** | Unacknowledged job stays in Redis PEL; surviving worker reclaims it via `XPENDING`/`XCLAIM` after `WORKER_CLAIM_IDLE_MS` | **Zero message loss** (verified by `scripts/verify-chaos.sh`: `30/30` in Mailpit) |
| **Worker killed after SMTP `250 OK` but before `XACK`** | Surviving worker reclaims job, hits `postyard:dedupe:{messageId}:{attempt}`, skips duplicate SMTP, re-emits `SENT`, and `XACK`s | **Zero duplicate emails** + state converges to `SENT` |
| **Redis unavailable during `POST /api/messages`** | `dispatch-api` commits `messages` + `outbox_events` in PostgreSQL; `OutboxRelayService` retries every `250ms` once Redis returns | **Zero dual-write loss** |
| **Redis fails halfway through an Outbox batch** | Already-published rows keep their `published_at` commit; unpublished rows stay eligible for the next `SKIP LOCKED` poll | **No rollback amplification** |
| **`dispatch-api` restarts while workers emit outcomes** | Outcomes persist in `postyard:stream:outcomes`; consumer group `dispatch-api` resumes and `XACK`s only after PostgreSQL commit | **Zero stuck `PROCESSING` records** |
| **Transient SMTP outage across many messages** | Workers schedule Full-Jitter backoff in `postyard:queue:retry` (`ZSET`), spreading retry spikes; exhausted jobs route to `DEAD_LETTER` | **No thundering herd** + one-click DLQ replay |
| **Concurrent duplicate `POST /api/messages` with same `Idempotency-Key`** | Losing transaction catches `DuplicateIdempotencyKeyException`, reloads winner, validates payload (`200 OK` or `422`) | **Exactly-once message creation** |
| **Out-of-order / redelivered outcome event** | `Message.applyDeliveryOutcome` rejects regression from `SENT` or lower attempt; `UNIQUE(message_id, attempt_number)` ignores duplicate attempts | **Strict state monotonicity** |
| **Concurrent `@Version` conflict during state update** | Hibernate throws `ObjectOptimisticLockingFailureException`; HTTP callers get `409 Conflict` (`urn:postyard:error:optimistic-lock-conflict`) and stream consumer leaves record pending for clean retry | **Zero lost updates** |
| **SSE subscriber burst (> 200 clients)** | `SseEmitterHub` rejects excess connections with `503 Service Unavailable` and synchronizes `SseEmitter.send()` per emitter | **Bounded memory & thread-safe SSE** |

---

<a id="en-12-api"></a>
## 12. Complete REST API & SSE Inventory with JSON & cURL

| Method & Endpoint | Status Codes | Description |
|---|---|---|
| `POST /api/messages` | `202` / `200` / `400` / `422` | Queue a single email (`Idempotency-Key`, `X-Correlation-ID`, optional `simulateFailure`). Returns `200` + `X-Idempotency-Replayed: true` on exact replay, `422` on payload mismatch |
| `POST /api/messages/batch` | `202` / `400` | Queue `1..100` emails atomically in a single transaction (`recipient` up to 255 chars with safe local-part clamping for indexed `+N` suffixes) |
| `GET /api/messages` | `200` | Paginated message list (`?status=QUEUED\|PROCESSING\|RETRY_SCHEDULED\|SENT\|DEAD_LETTER&page=0&size=20`, max `size=100`) |
| `GET /api/messages/{id}` | `200` / `404` | Detailed message view with `message` and chronologically ordered `attempts[]` SMTP audit trail |
| `POST /api/messages/{id}/replay` | `202` / `404` / `409` | Re-enqueue a `DEAD_LETTER` message via transactional outbox (`409` with `currentStatus` if not `DEAD_LETTER`) |
| `GET /api/workers` | `200` | Active scaled `delivery-worker` containers (`workers[]`) + PostgreSQL status counts & Redis stream/retry `metrics` |
| `GET /api/events` | `200` (`text/event-stream`) | Named SSE events: `CONNECTED`, `HEARTBEAT`, `MESSAGE_QUEUED`, `MESSAGE_PROCESSING`, `MESSAGE_RETRY_SCHEDULED`, `MESSAGE_SENT`, `MESSAGE_DEAD_LETTER`, `MESSAGE_REPLAYED` |
| `GET /api/docs` · `/api/swagger-ui.html` | `200` | OpenAPI 3 specification and interactive Swagger UI |
| `GET /actuator/health` · `/actuator/prometheus` | `200` | Liveness/readiness probes and Prometheus metrics scrape endpoint |

### Sample Responses

**`POST /api/messages` (`202 Accepted`)**
```json
{
  "id": "9c6f8364-53d0-4d34-9c9c-39e2b38c6d12",
  "correlationId": "trace-demo-001",
  "idempotencyKey": "order-2026-0001",
  "recipient": "ops@postyard.dev",
  "subject": "Welcome",
  "body": "Hello from Postyard",
  "simulateFailure": false,
  "status": "QUEUED",
  "attemptCount": 0,
  "maxAttempts": 3,
  "workerId": null,
  "lastError": null,
  "nextRetryAt": null,
  "createdAt": "2026-12-27T18:00:00Z",
  "updatedAt": "2026-12-27T18:00:00Z",
  "sentAt": null
}
```

**`GET /api/events` (`text/event-stream`)**
```text
event:CONNECTED
data:{"timestamp":"2026-12-27T18:00:00Z"}

event:MESSAGE_SENT
data:{"eventType":"MESSAGE_SENT","messageId":"9c6f8364-53d0-4d34-9c9c-39e2b38c6d12","correlationId":"trace-demo-001","status":"SENT","workerId":"delivery-worker-2","attemptCount":1,"maxAttempts":3,"lastError":null,"nextRetryAt":null,"timestamp":"2026-12-27T18:00:01Z"}
```

### End-to-End cURL Walkthrough
```bash
# 1. Dispatch a single email with Idempotency-Key and X-Correlation-ID
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -H "X-Correlation-ID: trace-demo-001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 2. Replay the exact same key (returns HTTP 200 + X-Idempotency-Replayed: true)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 3. Dispatch a 30-email batch across 3 scaled workers
curl -sS -X POST http://localhost:8080/api/messages/batch \
  -H "Content-Type: application/json" \
  -d '{"recipient":"load@postyard.dev","subject":"Scale Test","body":"Fan-out check","count":30,"simulateFailure":false}'

# 4. Inspect active worker heartbeats and queue/stream metrics
curl -sS http://localhost:8080/api/workers

# 5. Subscribe to real-time SSE transitions
curl -N http://localhost:8080/api/events
```

---

<a id="en-13-errors-tracing"></a>
## 13. RFC 9457 ProblemDetail, Same-Origin Edge & Correlation Tracing

- **`CorrelationIdFilter`:** Accepts incoming `X-Correlation-ID` (trimmed and capped at 64 chars) or generates a UUID, echoes it in the response header, binds it to SLF4J MDC (`correlationId`), and propagates it through `outbox_events`, Redis Stream fields, worker MDC logs, `delivery_attempts`, and SMTP `X-Correlation-ID` headers.
- **`GlobalExceptionHandler` (`application/problem+json`):** Translates all errors into sanitized RFC 9457 `ProblemDetail` payloads with zero stacktrace or SQL leakage:
  - `400` (`urn:postyard:error:validation-failed` + `errors` map, or `urn:postyard:error:bad-request`)
  - `404` (`urn:postyard:error:message-not-found`)
  - `409` (`urn:postyard:error:invalid-replay-state` + `currentStatus`, `urn:postyard:error:conflict`, or `urn:postyard:error:optimistic-lock-conflict`)
  - `422` (`urn:postyard:error:idempotency-key-payload-mismatch` + `idempotencyKey`)
  - `503` (`urn:postyard:error:http-503` when `SseEmitterHub` reaches max subscribers)
  - `500` (`urn:postyard:error:internal-error`)
- **Strict Same-Origin Edge Boundary:** `dispatch-api` intentionally exposes zero wildcard `@CrossOrigin` headers; browser traffic enters through `postyard-frontend`'s same-origin Nginx edge proxy (`:8088/api/*` -> `dispatch-api:8080/api/*`).

```json
{
  "type": "urn:postyard:error:idempotency-key-payload-mismatch",
  "title": "Idempotency Key Payload Mismatch",
  "status": 422,
  "detail": "Idempotency-Key 'order-2026-0001' was already used with a different payload.",
  "instance": "/api/messages",
  "correlationId": "trace-demo-002",
  "timestamp": "2026-12-27T18:01:00Z",
  "idempotencyKey": "order-2026-0001"
}
```

---

<a id="en-14-observability"></a>
## 14. Observability: Logstash JSON, Micrometer & Prometheus

- **Structured Console Logs:** Both microservices emit **Logstash JSON** (`logging.structured.format.console: logstash`) with `correlationId` in MDC for cross-service log stitching across `dispatch-api` and all scaled `delivery-worker` replicas.
- **Custom Micrometer / Prometheus Counters (`/actuator/prometheus`):**
  - `postyard_messages_dispatched_total` — messages accepted and persisted into the transactional outbox
  - `postyard_messages_deduplicated_total` — duplicate HTTP dispatches absorbed by `Idempotency-Key`
  - `postyard_outbox_relayed_total` — outbox rows published to `postyard:stream:jobs`
  - `postyard_messages_replayed_total` — dead-letter messages replayed into the outbox
  - `postyard_delivery_outcomes_total{outcome="PROCESSING|SENT|RETRY_SCHEDULED|DEAD_LETTER"}` — worker delivery outcomes persisted by `dispatch-api`
- **Health Probes:** `/actuator/health`, `/actuator/health/liveness`, and `/actuator/health/readiness` (`management.endpoint.health.probes.enabled: true`).

---

<a id="en-15-testing"></a>
## 15. Automated Testing Strategy, 23 Test Suites & JaCoCo Coverage

| Service | Test Classes | Surefire Tests | JaCoCo Line Coverage (Gate &ge; 80%) | JaCoCo Instructions | JaCoCo Branches |
|---|---|---|---|---|---|
| **`dispatch-api`** | **13 suites** | **33 passing** (`0` failures) | **`92.66%`** (`858/926`) | **`91.91%`** (`3,818/4,154`) | **`63.10%`** (`118/187`) |
| **`delivery-worker`** | **10 suites** | **23 passing** (`0` failures) | **`88.94%`** (`418/470`) | **`91.28%`** (`1,894/2,075`) | **`63.73%`** (`65/102`) |
| **Total** | **23 suites** | **56 passing** | **Both gates met (`>= 80%`)** | **`91.70%` combined** | **`63.32%` combined** |

### Test Suite Inventory
- **`dispatch-api` (13 classes):** `CleanArchitectureTest` (ArchUnit), `MessageStateMachineTest`, `DispatchServicesTest`, `ClusterQueryServiceTest`, `DispatchStreamContractTest`, `MessageControllerWebTest` (`@WebMvcTest` + RFC 9457), `SseEmitterHubTest`, `OutboxRelaySchedulerTest`, `RedisOutcomeStreamConsumerTest`, `RedisWorkerRegistryAdapterTest`, `MessagePersistenceAdapterTest`, `MicrometerDispatchMetricsAdapterTest`, and `DispatchApiIntegrationTest` (**Testcontainers PostgreSQL 17 + Redis 7**).
- **`delivery-worker` (10 classes):** `WorkerCleanArchitectureTest` (ArchUnit), `RetryPolicyTest`, `ProcessDispatchJobServiceTest`, `WorkerMaintenanceServicesTest`, `StreamPayloadContractTest`, `EmailWorkerLoopTest`, `RedisJobStreamAdapterTest`, `WorkerMaintenanceSchedulerTest`, `MailpitSmtpTransportAdapterTest`, and `DeliveryWorkerIntegrationTest` (**Testcontainers Redis 7** orphan reclaim + retry promotion).

---

<a id="en-16-docker"></a>
## 16. Container Hardening, 3-Network Compose & Trivy CI

| Hardening Control | `dispatch-api` | `delivery-worker` | Rationale |
|---|---|---|---|
| **Base Runtime** | `eclipse-temurin:21-jre-alpine` + `apk upgrade --no-cache` | `eclipse-temurin:21-jre-alpine` + `apk upgrade --no-cache` | Minimal attack surface, `0` `CRITICAL`/`HIGH` Trivy CVEs |
| **Non-Root Identity** | `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`) | `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`) | Matches `postyard-frontend` and satisfies numeric `runAsNonRoot` policies |
| **Immutable Root FS** | `read_only: true` + `tmpfs: [/tmp]` | `read_only: true` + `tmpfs: [/tmp]` | Prevents runtime binary/filesystem tampering (`-Djava.io.tmpdir=/tmp`) |
| **Linux Capabilities** | `cap_drop: [ALL]` + `no-new-privileges:true` | `cap_drop: [ALL]` + `no-new-privileges:true` | Least-privilege kernel posture |
| **Resource Ceilings** | `mem_limit: 512m`, `cpus: 1.0`, `-XX:MaxRAMPercentage=75.0` | `mem_limit: 384m`, `cpus: 0.75`, `-XX:MaxRAMPercentage=75.0` | Prevents noisy-neighbor OOM storms |
| **Network Isolation** | `edge_net`, `db_net` (internal), `queue_net` (internal) | **`queue_net` (internal) ONLY** | Enforces Database-per-Service at the network layer; zero DB/Redis host ports in `compose.yaml` |
| **CI Supply Chain** | All GitHub Actions pinned by immutable commit SHA + `aquasecurity/trivy-action` (`exit-code: 1`, `CRITICAL,HIGH`) | Same matrix job + `scripts/check-loc.sh` (`<= 500 LOC/file`) | Reproducible, tamper-resistant CI pipeline |

---

<a id="en-17-chaos"></a>
## 17. Reproducible SIGKILL Chaos Recovery Proof

Rather than claiming fault tolerance on paper, [`scripts/verify-chaos.sh`](scripts/verify-chaos.sh) runs automatically on every push and PR in GitHub Actions:

1. Resets Docker Compose cleanly (`docker compose down -v --remove-orphans`) and boots the full stack with `--scale delivery-worker=3` (`WORKER_CLAIM_IDLE_MS=5000`).
2. Polls `GET /api/workers` until all **3 scaled worker replicas** report live Redis heartbeats.
3. Dispatches a **30-email batch** (`POST /api/messages/batch`) and immediately executes **`docker kill` + `docker rm -f`** on one active `delivery-worker` container mid-flight.
4. Polls PostgreSQL (`GET /api/workers`) and Mailpit (`GET /api/v1/messages`) until asserting **`DB SENT = 30/30`**, **`DB DLQ = 0`**, and **`Mailpit = 30/30`** — proving `XPENDING`/`XCLAIM` crash recovery with zero lost and zero duplicate emails.

---

<a id="en-18-layout-stack"></a>
## 18. Repository Layout & Complete Technology Stack

```text
postyard-backend/
├── .github/workflows/ci.yml              # SHA-pinned CI: LOC gate, Maven, ArchUnit, JaCoCo, Trivy, Chaos Proof
├── compose.yaml                          # 3-network hardened production Compose V2 topology
├── compose.override.yaml                 # Local developer port bindings (5432, 6379, 8080)
├── .env.example                          # Environment defaults
├── docs/
│   ├── ARCHITECTURE.md                   # Detailed architecture specification & Redis contracts
│   ├── IMPLEMENTATION_PLAN.md            # Phased delivery checklist
│   └── adr/                              # ADR-001 (Networks), ADR-002 (Microservices), ADR-003 (Outbox & Streams)
├── scripts/
│   ├── check-loc.sh                      # <= 500 LOC/file hygiene gate (CI-enforced)
│   └── verify-chaos.sh                   # Reproducible 30-email SIGKILL -> XCLAIM chaos proof
└── services/
    ├── dispatch-api/                     # Microservice 1: REST/SSE, PostgreSQL 17, Flyway, Outbox, Outcome consumer
    │   ├── Dockerfile                    # Multi-stage Alpine JRE 21 (non-root UID/GID 1001:1001)
    │   ├── pom.xml                       # Independent Maven descriptor + JaCoCo >= 80% check
    │   └── src/{main,test}/java/com/postyard/dispatch/{domain,application,infrastructure}
    └── delivery-worker/                  # Microservice 2: Headless Redis Streams + Mailpit SMTP worker
        ├── Dockerfile                    # Multi-stage Alpine JRE 21 (non-root UID/GID 1001:1001)
        ├── pom.xml                       # Independent Maven descriptor (zero DB/Web deps) + JaCoCo >= 80% check
        └── src/{main,test}/java/com/postyard/worker/{domain,application,infrastructure}
```

**Technology Stack:** Java 21 LTS (Virtual Threads) · Spring Boot `4.2.1` (Spring WebMVC, Spring Data JPA, Spring Data Redis, Spring Mail, Spring Validation, Spring Boot Actuator) · Hibernate `7.4` · Jackson 3 (`tools.jackson`) · PostgreSQL `17` Alpine · Flyway · Redis `7` Alpine (Streams + ZSET + AOF) · Mailpit `v1.22` · Springdoc OpenAPI · Micrometer + Prometheus · Logstash Structured JSON Logging · JUnit 5 · Mockito · AssertJ · ArchUnit · Testcontainers · JaCoCo · Docker Compose V2 · Trivy · GitHub Actions.

---

<a id="en-19-getting-started"></a>
## 19. Getting Started & Full Configuration Reference

### Run Full Microservices Stack (3 Scaled Workers)
```bash
cp .env.example .env

# Start PostgreSQL 17, Redis 7, Mailpit, dispatch-api, and 3 delivery-worker replicas
docker compose up --build --scale delivery-worker=3
```
- **Dispatch API:** `http://localhost:8080` (`compose.override.yaml` exposes local dev ports)
- **Swagger UI:** `http://localhost:8080/api/swagger-ui.html`
- **Prometheus Metrics:** `http://localhost:8080/actuator/prometheus`
- **Mailpit Inbox UI:** `http://localhost:8025`

### Local Verification Commands
```bash
# Enforce <= 500 LOC/file hygiene gate
bash scripts/check-loc.sh

# Run full test suites (JUnit 5 + Mockito + ArchUnit + Testcontainers + JaCoCo >= 80% gate)
mvn -B -f services/dispatch-api/pom.xml test
mvn -B -f services/delivery-worker/pom.xml test

# Run reproducible 30-email SIGKILL chaos recovery proof
bash scripts/verify-chaos.sh
```

### Environment Variables Reference

| Variable | Default | Service | Purpose |
|---|---|---|---|
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | `postyard` / `postyard` / `postyard_secret` | `db`, `dispatch-api` | PostgreSQL 17 credentials (isolated on `db_net`) |
| `DB_HOST` / `DB_PORT` | `db` / `5432` | `dispatch-api` | PostgreSQL service host & port |
| `REDIS_HOST` / `REDIS_PORT` | `queue` / `6379` | `dispatch-api`, `delivery-worker` | Redis 7 Streams host & port (`queue_net`) |
| `SMTP_HOST` / `SMTP_PORT` | `mailpit` / `1025` | `delivery-worker` | Mailpit SMTP target (`queue_net`) |
| `MAILPIT_UI_PORT` | `8025` | `mailpit` | Host port for Mailpit Web Inbox UI |
| `WORKER_MAX_ATTEMPTS` | `3` | `dispatch-api`, `delivery-worker` | Max delivery attempts before routing to `DEAD_LETTER` |
| `WORKER_CLAIM_IDLE_MS` | `30000` | `delivery-worker` | Idle threshold before `XPENDING`/`XCLAIM` orphan recovery |
| `POSTYARD_FROM_ADDRESS` | `noreply@postyard.local` | `delivery-worker` | Envelope sender used by `MailpitSmtpTransportAdapter` |
| `SERVER_PORT` | `8080` | `dispatch-api` | HTTP/SSE listen port |

---

<a id="en-20-adrs"></a>
## 20. Architecture Decision Records & Deliberate Scope

- [Architecture Specification](docs/ARCHITECTURE.md)
- [Implementation Plan](docs/IMPLEMENTATION_PLAN.md)
- [ADR-001: Docker 3-Network Segmentation & Production Container Hardening](docs/adr/ADR-001-docker-network-segmentation.md)
- [ADR-002: Independent Microservices Boundary & Enforced Clean Architecture](docs/adr/ADR-002-microservices-boundary-and-clean-architecture.md)
- [ADR-003: Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter Backoff & Idempotent Delivery](docs/adr/ADR-003-redis-queue-retry-backoff-dlq.md)

**Deliberate Scope (Anti-Overengineering):** Postyard intentionally avoids Kafka, Kubernetes, Helm, Istio, or shared runtime JARs. Two cohesive microservices over PostgreSQL 17 and Redis 7 Streams solve dual-writes, worker crashes, duplicate delivery, and live telemetry while keeping local startup and operational footprint lean.

---

<a id="en-21-runbooks"></a>
## 21. Operational SRE Runbooks

- **Worker Crash / Rising PEL Backlog (`jobsStreamLength` or `processingCount` elevated):**
  1. Check `GET /api/workers` to verify active replicas and `lastBeatAt` freshness (`TTL 10s`).
  2. Inspect pending stream entries via `docker compose exec queue redis-cli XPENDING postyard:stream:jobs delivery-workers`.
  3. Surviving replicas automatically reclaim entries idle `>= WORKER_CLAIM_IDLE_MS` (`30s`); scale horizontally with `docker compose up -d --scale delivery-worker=3` if all replicas were stopped.
- **Dead-Letter Queue Spike (`deadLetterCount > 0`):**
  1. Query `GET /api/messages?status=DEAD_LETTER` and inspect `GET /api/messages/{id}` for `attempts[].errorMessage` and `correlationId`.
  2. Verify Mailpit/SMTP health (`http://localhost:8025/readyz`) and search container logs by `correlationId`.
  3. Trigger `POST /api/messages/{id}/replay` once the downstream SMTP issue is resolved.
- **Outbox Growth During Redis Outage:**
  1. Verify Redis AOF health via `docker compose exec queue redis-cli ping`.
  2. Once Redis recovers, `OutboxRelayService` drains unpublished rows automatically every `250ms` in `FOR UPDATE SKIP LOCKED` batches of `50` with zero manual intervention.

---

<a id="en-22-author"></a>
## 22. Roadmap & Author

- [x] Independent `dispatch-api` & `delivery-worker` microservices with ArchUnit, Flyway `V1`–`V2`, Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter retries, and Mailpit SMTP.
- [x] Reproducible `SIGKILL` chaos recovery proof, `>= 80%` JaCoCo gates, SHA-pinned Trivy CI, and companion Angular 22 frontend (`postyard-frontend`).
- [ ] Optional OpenTelemetry OTLP trace export alongside `X-Correlation-ID` for multi-hop Jaeger visualization.
- [ ] Bulk DLQ replay endpoint with rate-limited batch throttling.

**Author:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. All Rights Reserved.

---

<a name="-português"></a>
# 🇧🇷 Português

## Resumo Executivo de Engenharia

| Área de Engenharia | Implementação no Postyard Backend |
|---|---|
| **Estilo Arquitetural** | **2 Microserviços Independentes** (`services/dispatch-api` + `services/delivery-worker`) com `pom.xml` próprio, `Dockerfile` multi-stage próprio, zero JAR compartilhado em runtime e isolamento real **Database-per-Service** |
| **Governança Clean Architecture** | Inversão estrita `domain` &larr; `application` &larr; `infrastructure` imposta em tempo de build por **5 regras ArchUnit** (`CleanArchitectureTest` + `WorkerCleanArchitectureTest`), bloqueando qualquer dependência de Spring/JPA/Web em `domain`/`application` e qualquer dependência de banco/web no `delivery-worker` |
| **Runtime & Plataforma** | **Java 21 LTS** com **Virtual Threads (Project Loom)** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.1** (Spring Framework 7, Hibernate 7.4, Jackson 3 `tools.jackson.*`) |
| **Persistência Relacional** | **PostgreSQL 17 Alpine** pertencente exclusivamente ao `dispatch-api` + **Flyway (`V1`–`V2`)**, `ddl-auto: validate`, `open-in-view: false`, timezone JDBC em UTC, lock otimista `@Version` e `UNIQUE(message_id, attempt_number)` |
| **Transactional Outbox (Zero Dual-Write)** | `messages` + `outbox_events` gravados na mesma transação ACID; relay multi-instância via `FOR UPDATE SKIP LOCKED`, índice parcial em `published_at IS NULL` e expurgo fatiado em lotes de 500 linhas (`V2`) |
| **Mensageria Durável (Redis Streams)** | **Redis 7 (AOF)** Streams (`postyard:stream:jobs`, `postyard:stream:outcomes`, `postyard:stream:dlq`) com `XREADGROUP`, `XACK` pós-commit, resgate de órfãos `XPENDING`/`XCLAIM` (`30s` padrão) e `MAXLEN ~` |
| **Retries, Backoff & DLQ** | **Full-Jitter Exponential Backoff** (`random(0, min(30s, 1s * 2^attempt))`) agendado em Redis `ZSET` (`postyard:queue:retry`), promoção atômica com `ZREM` entre réplicas, roteamento DLQ e `POST /api/messages/{id}/replay` |
| **Idempotência Ponta a Ponta** | Produtor: `Idempotency-Key` (`UNIQUE` + recuperação de corrida concorrente para `200 OK` + `X-Idempotency-Replayed: true`, `422 Unprocessable Content` se o payload divergir). Worker: marker pós-SMTP (`SET EX 300`) com reemissão de `SENT` + `Message-ID` SMTP determinístico. Estado: máquina monotônica + `@Version` |
| **Shutdown Gracioso (`SIGTERM`)** | Worker headless (`web-application-type: none`) em platform thread não-daemon; no `SIGTERM`, para de ler novos registros, drena o micro-batch já reivindicado dentro de `15s`, remove o heartbeat e limpa o consumidor ocioso via `XGROUP DELCONSUMER` |
| **Telemetria em Tempo Real (SSE)** | Eventos nomeados **Server-Sent Events** (`GET /api/events` — `CONNECTED`, `HEARTBEAT`, `MESSAGE_*`) via `SseEmitterHub` thread-safe (sincronização por emitter, limite de 200 assinantes -> `503`), além de heartbeats vivos (`postyard:worker:{hostname}`, `TTL 10s`) |
| **Observabilidade & Erros** | Propagação ponta a ponta de **`X-Correlation-ID`** (HTTP &rarr; Outbox &rarr; Redis Streams &rarr; cabeçalhos SMTP &rarr; MDC), logs **Logstash JSON**, **RFC 9457 `ProblemDetail`** (`GlobalExceptionHandler`), **OpenAPI 3** (`/api/docs`, `/api/swagger-ui.html`) e **Micrometer/Prometheus** (`/actuator/prometheus`) |
| **Verificação Real de Entrega SMTP** | Envio **SMTP real** (`JavaMailSender` sobrescrevendo `MimeMessage.updateMessageID()`) capturado no **Mailpit** (`:1025` SMTP / `:8025` Web UI) |
| **Hardening Docker (3 Redes)** | 3 redes explícitas (`edge_net`, `db_net` interna, `queue_net` interna), zero portas de DB/Redis expostas no `compose.yaml` base, imagens Alpine JRE 21 **non-root `UID/GID 1001:1001`**, `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true` e limites `mem_limit`/`cpus` |
| **Testes Automatizados & Cobertura** | **56 testes Surefire** (`33` `dispatch-api` + `23` `delivery-worker`, `0` falhas) em 23 suítes (Unitários, Mockito, ArchUnit, Contrato JSON bilateral, `@WebMvcTest` e **Testcontainers** `PostgreSQL 17` + `Redis 7`). **JaCoCo** (gate `&ge; 80%`): **`92.66%` linhas** (`dispatch-api`) e **`88.94%` linhas** (`delivery-worker`) |
| **CI/CD, Higiene & Prova de Caos** | `.github/workflows/ci.yml` com Actions pinadas por SHA: gate `<= 500 LOC/arquivo` (`scripts/check-loc.sh`), Maven + ArchUnit + Testcontainers + JaCoCo, **Trivy OCI** (`0` `CRITICAL`/`HIGH`) e **prova automatizada de recuperação `SIGKILL` com 30 e-mails** (`scripts/verify-chaos.sh`) |

---

## Sumário

<details open>
<summary><b>Clique para expandir / recolher o sumário completo (22 seções)</b></summary>

### Parte I: Origem, Arquitetura & Invariantes de Domínio
- [1. Visão Geral & Referência de Modernização (Cod3r)](#pt-1-overview)
- [2. Fronteiras dos Microserviços & Capacidades Principais](#pt-2-capabilities)
- [3. Arquitetura do Sistema (3 Redes Docker Isoladas)](#pt-3-architecture)
- [4. Clean Architecture & Guardrails ArchUnit](#pt-4-clean-architecture)
- [5. Modelo de Domínio & Máquina de Estados Monotônica](#pt-5-domain-model)
- [6. Persistência PostgreSQL 17 & Migrações Flyway (V1–V2)](#pt-6-persistence)

### Parte II: Outbox, Redis Streams, Idempotência & Tolerância a Falhas
- [7. Transactional Outbox & Ciclo de Retenção Fatiado](#pt-7-outbox)
- [8. Redis 7 Streams, Resgate de Órfãos & Retries Full-Jitter](#pt-8-redis-streams)
- [9. Contratos JSON Bilaterais & Fluxo Ponta a Ponta](#pt-9-contracts)
- [10. Idempotência Ponta a Ponta & Shutdown Gracioso SIGTERM](#pt-10-idempotency)
- [11. Matriz de Cenários de Falha & Garantias Observadas](#pt-11-failures)

### Parte III: Contratos API, Tratamento de Erros, Observabilidade & Qualidade
- [12. Inventário Completo REST & SSE com Exemplos cURL](#pt-12-api)
- [13. RFC 9457 ProblemDetail, Borda Same-Origin & Correlation ID](#pt-13-errors-tracing)
- [14. Observabilidade: Logstash JSON, Micrometer & Prometheus](#pt-14-observability)
- [15. Estratégia de Testes, 23 Suítes & Cobertura JaCoCo](#pt-15-testing)

### Parte IV: Containers, Engenharia do Caos, Operações, ADRs & SRE
- [16. Hardening de Containers, Compose 3 Redes & Trivy CI](#pt-16-docker)
- [17. Prova Reproduzível de Recuperação de Caos (SIGKILL)](#pt-17-chaos)
- [18. Estrutura do Repositório & Stack Tecnológica](#pt-18-layout-stack)
- [19. Como Executar & Referência Completa de Variáveis](#pt-19-getting-started)
- [20. Architecture Decision Records & Escopo Deliberado](#pt-20-adrs)
- [21. Runbooks Operacionais de SRE](#pt-21-runbooks)
- [22. Roadmap & Autor](#pt-22-author)

</details>

---

<a id="pt-1-overview"></a>
## 1. Visão Geral & Referência de Modernização (Cod3r)

O **Postyard Backend** é inspirado na arquitetura do projeto integrador (**Capítulo 6: Envio de E-mails Multi-Container com Workers Escaláveis**) do clássico **Curso de Docker** da **Cod3r** (*Juracy Filho & Leonardo Leitão*, v1.0, 2017).

Sistemas assíncronos de disparo de e-mails parecem simples em tutoriais com `RPUSH`/`BLPOP` e `Pub/Sub`, mas implementações ingênuas perdem comunicações silenciosamente diante de quatro falhas reais de produção:

1. **Deriva de Dual-Write entre Banco e Broker:** se o `dispatch-api` grava no PostgreSQL e cai (ou o Redis oscila) antes de enfileirar, o e-mail fica preso em `QUEUED` indefinidamente. O Postyard elimina o dual-write com **Transactional Outbox** (`messages` + `outbox_events` na mesma transação ACID) e relay com `FOR UPDATE SKIP LOCKED`.
2. **Perda Silenciosa em `SIGKILL` / OOM de Worker:** com `BLPOP`, o item sai da fila no instante da leitura; se o container morrer no meio do SMTP, o e-mail desaparece. O Postyard usa **Redis 7 Streams** (`XREADGROUP` + `XACK` + `XPENDING`/`XCLAIM`) para que réplicas sobreviventes resgatem jobs órfãos automaticamente.
3. **Envio Duplicado em Queda Pós-SMTP:** entregas *at-least-once* geram reentrega quando um worker morre *depois* do SMTP `250 OK` e *antes* do `XACK`. O Postyard combina um **marker pós-SMTP no Redis** (`SET EX 300`, reemitindo `SENT` sem reenviar SMTP), cabeçalho **`Message-ID` determinístico** e `UNIQUE(message_id, attempt_number)` + `@Version` no PostgreSQL.
4. **Thundering Herd & Perda de Eventos de Status:** retentativas com atraso fixo bombardeiam servidores SMTP em recuperação simultaneamente, e `Pub/Sub` perde eventos se o `dispatch-api` reiniciar. O Postyard usa **Full-Jitter exponential backoff** em `ZSET` e stream durável `postyard:stream:outcomes`.

| Dimensão | Apostila Original Cod3r (2017) | Modernização Postyard (2026) |
|---|---|---|
| **Arquitetura** | Scripts Python 3.6 (`Bottle` + `worker.py`) | **2 Microserviços Independentes** (`dispatch-api` + `delivery-worker`) em **Java 21 + Spring Boot 4.2.1** (Clean Architecture + ArchUnit) |
| **Front-End & Borda** | HTML estático + `nginx:1.13` | **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** (Angular 22 100% TS SFCs · Zoneless Signals) + **Alpine 3.24 / Nginx 1.30 Non-Root** (`UID 1001`, CSP, Rate Limit, `X-Correlation-ID`, SSE sem buffer) |
| **Banco & Consistência** | `postgres:9.6` + `init.sql` manual | **PostgreSQL 17** exclusivo do `dispatch-api` + **Flyway (`V1`–`V2`)** + **Transactional Outbox (`SKIP LOCKED`)** + `@Version` |
| **Mensageria & Resiliência** | `redis:3.2` (`RPUSH`/`BLPOP`) + `sleep(15)` | **Redis 7 Streams (`XREADGROUP`/`XACK`/`XPENDING`/`XCLAIM` + `MAXLEN ~`)** + **Full-Jitter Backoff** + **Dedupe pós-SMTP** + **DLQ Replay** + **Graceful `SIGTERM`** |
| **Observabilidade & Erros** | `print()` não estruturado | **`X-Correlation-ID`** ponta a ponta, logs Logstash JSON, **RFC 9457 `ProblemDetail`**, `/actuator/prometheus` e Heartbeats vivos |
| **Entrega de E-mail** | Saída simulada no console | Envio **SMTP real** com `Message-ID` determinístico capturado no **Mailpit** (`:8025`) |
| **Docker & Segurança** | `docker-compose` v1, containers root | **Compose V2**, 3 redes isoladas, `UID 1001:1001`, `read_only`, `cap_drop: [ALL]`, `no-new-privileges`, `mem_limit`/`cpus`, **Trivy** CI + prova de caos `SIGKILL` |

---

<a id="pt-2-capabilities"></a>
## 2. Fronteiras dos Microserviços & Capacidades Principais

### Serviço 1: `services/dispatch-api` (Ingestão HTTP/SSE, Outbox & Dono do Estado)
- **Redes:** `edge_net`, `db_net`, `queue_net`
- **Responsabilidades:** único proprietário do PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), ingestão unitária e em lote (`1..100`), deduplicação via `Idempotency-Key` e rejeição de divergência de payload (`422`), relay do Transactional Outbox (`FOR UPDATE SKIP LOCKED`) + expurgo fatiado, consumidor durável de resultados (`XREADGROUP` + `XPENDING`/`XCLAIM`), replay manual de DLQ, erros RFC 9457, OpenAPI 3, métricas Prometheus e transmissão SSE (`/api/events`).

### Serviço 2: `services/delivery-worker` (Consumidor SMTP Headless Escalável)
- **Redes:** **somente `queue_net`** (zero credenciais de banco, zero `db_net`, zero porta HTTP, `web-application-type: none`).
- **Responsabilidades:** consumo durável de Redis Streams (`XREADGROUP` + `XACK`), resgate de jobs órfãos (`XPENDING` + `XCLAIM` após `30s` ociosos), marker de deduplicação pós-SMTP (`SET EX 300`) com reemissão de `SENT`, entrega SMTP real no Mailpit `:1025` com `Message-ID` determinístico, backoff exponencial Full-Jitter (`ZSET` + `ZREM` atômico), roteamento para DLQ, drain gracioso de micro-batch no `SIGTERM` + limpeza de consumidor ocioso (`XGROUP DELCONSUMER`) e heartbeats por `HOSTNAME`.

---

<a id="pt-3-architecture"></a>
## 3. Arquitetura do Sistema (3 Redes Docker Isoladas)

O diagrama Mermaid da topologia completa (`edge_net`, `db_net` interna exclusiva da API e `queue_net` interna com workers escalados e Mailpit) está ilustrado na [Seção 3 em inglês](#en-3-architecture).

---

<a id="pt-4-clean-architecture"></a>
## 4. Clean Architecture & Guardrails ArchUnit

Ambos os microserviços impõem inversão de dependência estrita (`domain` &larr; `application` &larr; `infrastructure`) validada automaticamente em todo `mvn test`:

| # | Serviço | Regra ArchUnit | Objetivo de Governança |
|---|---|---|---|
| **1** | `dispatch-api` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Proíbe Spring, JPA, Hibernate, Jackson, `application` e `infrastructure` dentro de `domain` |
| **2** | `dispatch-api` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Mantém casos de uso em Java puro sem acoplamento a frameworks ou adapters |
| **3** | `delivery-worker` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Isola `DispatchJob`, `DeliveryOutcome`, `ClaimedJobRecord` e `RetryPolicy` de Spring, Jakarta Mail e Jackson |
| **4** | `delivery-worker` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Mantém a orquestração do worker desacoplada de bibliotecas externas |
| **5** | `delivery-worker` | `workerMustNotDependOnDatabaseOrWebFrameworks` | Impõe **Database-per-Service** mecanicamente: proíbe `jakarta.persistence`, `org.hibernate`, `javax.sql`, `java.sql`, `org.postgresql`, `spring.web` e `spring.data.jpa` em todo o serviço |

---

<a id="pt-5-domain-model"></a>
## 5. Modelo de Domínio & Máquina de Estados Monotônica

Os diagramas `classDiagram` e `stateDiagram-v2` estão na [Seção 5 em inglês](#en-5-domain-model). Os dois invariantes centrais do agregado `Message` garantem:
- **Monotonicidade (`Message.applyDeliveryOutcome`):** eventos atrasados ou reentregues nunca regridem uma mensagem terminal `SENT` nem sobrescrevem uma tentativa mais recente por um `attemptNumber` inferior.
- **Replay com Auditoria Preservada (`Message.replay`):** o replay de uma mensagem `DEAD_LETTER` mantém `attemptCount` monotônico e incrementa `maxAttempts`, preservando `UNIQUE(message_id, attempt_number)` e todo o histórico de falhas SMTP.

---

<a id="pt-6-persistence"></a>
## 6. Persistência PostgreSQL 17 & Migrações Flyway (V1–V2)

O schema é versionado exclusivamente pelo `dispatch-api` (`ddl-auto: validate`, `open-in-view: false`, timezone UTC). O DDL SQL completo está na [Seção 6 em inglês](#en-6-persistence):
- **`V1__create_postyard_schema.sql`:** cria `messages` (com `version`, `idempotency_key UNIQUE`, checks de status e tentativas), `delivery_attempts` (`UNIQUE(message_id, attempt_number)` com `ON DELETE CASCADE`) e `outbox_events` (com índice parcial `idx_outbox_events_unpublished WHERE published_at IS NULL`).
- **`V2__add_outbox_published_index.sql`:** cria índice parcial `idx_outbox_events_published` (`WHERE published_at IS NOT NULL`) para suportar expurgo de retenção fatiado sem full table scan.

---

<a id="pt-7-outbox"></a>
## 7. Transactional Outbox & Ciclo de Retenção Fatiado

- **Commit Atômico:** `DispatchMessageService` e `ReplayDeadLetterService` gravam `Message` e `OutboxEvent` na mesma transação PostgreSQL ACID.
- **Relay Sem Contenção:** `OutboxRelayService` busca lotes de `50` registros a cada `250ms` via `FOR UPDATE SKIP LOCKED`, publica em `postyard:stream:jobs` e marca `published_at` item a item — se o Redis falhar no meio do lote, os itens já publicados preservam seu commit.
- **Expurgo Fatiado:** limpeza horária remove eventos publicados há mais de `24h` em fatias limitadas a `500` linhas (`LIMIT 500` via `ctid`), evitando locks prolongados de tabela.

---

<a id="pt-8-redis-streams"></a>
## 8. Redis 7 Streams, Resgate de Órfãos & Retries Full-Jitter

| Chave Redis | Tipo | Papel & Limites |
|---|---|---|
| `postyard:stream:jobs` | `STREAM` (grupo: `delivery-workers`, `MAXLEN ~ 10000`) | Entrega durável *at-least-once* de jobs (`XADD` pelo Outbox, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` pelos workers) |
| `postyard:stream:outcomes` | `STREAM` (grupo: `dispatch-api`, `MAXLEN ~ 10000`) | Retorno durável de resultados (`XADD` pelos workers, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` pós-commit no `dispatch-api`) |
| `postyard:stream:dlq` | `STREAM` (`MAXLEN ~ 5000`) | Espelho de Dead-Letter Stream para jobs esgotados |
| `postyard:queue:retry` | `ZSET` (score = epoch ms) | Fila de retentativa com **Full-Jitter** (`random(0, min(30s, 1s * 2^attempt))`); `ZREM` atômico garante promoção única entre réplicas |
| `postyard:dedupe:{messageId}:{attempt}` | `STRING` (`EX 300`) | Marker pós-SMTP evitando envio duplicado após `XCLAIM` e reemitindo `SENT` se o worker caiu antes do `XACK` |
| `postyard:worker:{hostname}` | `HASH` (`TTL 10s`) | Heartbeats dos containers ativos (`hostname`, `startedAt`, `lastBeatAt`, `processedCount`) a cada `3s` |

---

<a id="pt-9-contracts"></a>
## 9. Contratos JSON Bilaterais & Fluxo Ponta a Ponta

Sem nenhum JAR compartilhado em runtime, os contratos JSON de `postyard:stream:jobs` e `postyard:stream:outcomes` são validados independentemente nos dois repositórios por `DispatchStreamContractTest` e `StreamPayloadContractTest`. Os payloads exatos e o diagrama de sequência ponta a ponta estão na [Seção 9 em inglês](#en-9-contracts).

---

<a id="pt-10-idempotency"></a>
## 10. Idempotência Ponta a Ponta & Shutdown Gracioso SIGTERM

1. **Ingestão HTTP (`dispatch-api`):** `Idempotency-Key` garantido por `UNIQUE(idempotency_key)` + recuperação de corrida concorrente (`DuplicateIdempotencyKeyException`) retornando `200 OK` + `X-Idempotency-Replayed: true` para payload idêntico, ou `422 Unprocessable Content` se o payload divergir.
2. **Execução SMTP (`delivery-worker`):** gravação do marker `postyard:dedupe:{messageId}:{attempt}` (`EX 300`) **somente após o sucesso SMTP** + `Message-ID` determinístico via override de `MimeMessage.updateMessageID()`.
3. **Drain Gracioso (`SIGTERM`):** `EmailWorkerLoop` roda em platform thread não-daemon (`web-application-type: none`); ao receber `SIGTERM`, interrompe novos polls, drena o micro-batch já reivindicado dentro do limite de `15s`, apaga o heartbeat e executa `XGROUP DELCONSUMER` quando `pending == 0`.

---

<a id="pt-11-failures"></a>
## 11. Matriz de Cenários de Falha & Garantias Observadas

| Cenário de Falha | Comportamento do Sistema | Garantia Observada |
|---|---|---|
| **Worker morto (`SIGKILL`/OOM) durante SMTP** | Job permanece na PEL do Redis; réplica sobrevivente resgata via `XPENDING`/`XCLAIM` após `WORKER_CLAIM_IDLE_MS` | **Zero perda de e-mails** (`scripts/verify-chaos.sh`: `30/30` no Mailpit) |
| **Worker morto após SMTP `250 OK` e antes do `XACK`** | Réplica encontra `postyard:dedupe:{messageId}:{attempt}`, pula SMTP duplicado, reemite `SENT` e executa `XACK` | **Zero e-mails duplicados** + convergência para `SENT` |
| **Redis indisponível durante `POST /api/messages`** | `dispatch-api` commita `messages` + `outbox_events` no PostgreSQL; `OutboxRelayService` retoma automaticamente a cada `250ms` | **Zero perda por dual-write** |
| **Restart do `dispatch-api` com workers emitindo outcomes** | Resultados persistem em `postyard:stream:outcomes`; `XACK` ocorre somente após commit PostgreSQL | **Zero registros travados em `PROCESSING`** |
| **Queda transitória de SMTP em lote** | Backoff **Full-Jitter** espalha retentativas no `ZSET`; esgotados seguem para `DEAD_LETTER` | **Sem thundering herd** + replay manual em 1 clique |
| **Requisições concorrentes com mesma `Idempotency-Key`** | Transação perdedora captura `DuplicateIdempotencyKeyException`, recarrega o registro vencedor e valida o payload (`200 OK` ou `422`) | **Criação exatamente única** |
| **Evento de status fora de ordem ou duplicado** | `Message.applyDeliveryOutcome` rejeita regressão de `SENT`; `UNIQUE(message_id, attempt_number)` ignora duplicatas | **Monotonicidade estrita de estado** |

---

<a id="pt-12-api"></a>
## 12. Inventário Completo REST & SSE com Exemplos cURL

| Método & Endpoint | Status | Descrição |
|---|---|---|
| `POST /api/messages` | `202` / `200` / `400` / `422` | Enfileira e-mail único (`Idempotency-Key`, `X-Correlation-ID`, `simulateFailure` opcional) |
| `POST /api/messages/batch` | `202` / `400` | Enfileira `1..100` e-mails atomicamente para distribuir entre workers escalados |
| `GET /api/messages` | `200` | Lista paginada com filtro por status (`QUEUED`, `PROCESSING`, `RETRY_SCHEDULED`, `SENT`, `DEAD_LETTER`) |
| `GET /api/messages/{id}` | `200` / `404` | Detalhes da mensagem + trilha cronológica completa de `attempts[]` |
| `POST /api/messages/{id}/replay` | `202` / `404` / `409` | Reenfileira mensagem `DEAD_LETTER` via outbox transacional |
| `GET /api/workers` | `200` | Réplicas ativas do `delivery-worker` (`workers[]`) + métricas de banco e Redis Streams (`metrics`) |
| `GET /api/events` | `200` (`text/event-stream`) | Stream SSE com eventos nomeados (`CONNECTED`, `HEARTBEAT`, `MESSAGE_*`) |
| `GET /api/docs` · `/api/swagger-ui.html` | `200` | Especificação OpenAPI 3 e Swagger UI |
| `GET /actuator/health` · `/actuator/prometheus` | `200` | Probes de saúde e métricas Prometheus |

Exemplos completos de payloads JSON e comandos `cURL` estão na [Seção 12 em inglês](#en-12-api).

---

<a id="pt-13-errors-tracing"></a>
## 13. RFC 9457 ProblemDetail, Borda Same-Origin & Correlation ID

- `CorrelationIdFilter` preserva ou gera `X-Correlation-ID` (máx. 64 chars), injeta no MDC SLF4J e propaga até `outbox_events`, Redis Streams, logs JSON do worker, `delivery_attempts` e cabeçalhos SMTP.
- `GlobalExceptionHandler` padroniza erros em **RFC 9457 `ProblemDetail`** (`400`, `404`, `409`, `422`, `503`, `500`) sem vazamento de SQL ou stacktrace.
- Zero `@CrossOrigin` curinga: todo tráfego de navegador passa pela borda same-origin do Nginx do `postyard-frontend`.

---

<a id="pt-14-observability"></a>
## 14. Observabilidade: Logstash JSON, Micrometer & Prometheus

- Logs estruturados em **Logstash JSON** nos dois microserviços com `correlationId` no MDC.
- Contadores Prometheus em `/actuator/prometheus`: `postyard_messages_dispatched_total`, `postyard_messages_deduplicated_total`, `postyard_outbox_relayed_total`, `postyard_messages_replayed_total` e `postyard_delivery_outcomes_total{outcome=...}`.
- Probes `/actuator/health/liveness` e `/actuator/health/readiness` habilitados.

---

<a id="pt-15-testing"></a>
## 15. Estratégia de Testes, 23 Suítes & Cobertura JaCoCo

| Serviço | Suítes | Testes Surefire | Cobertura de Linhas JaCoCo (Gate &ge; 80%) | Instruções | Branches |
|---|---|---|---|---|---|
| **`dispatch-api`** | **13 suítes** | **33 passando** (`0` falhas) | **`92.66%`** (`858/926`) | **`91.91%`** | **`63.10%`** |
| **`delivery-worker`** | **10 suítes** | **23 passando** (`0` falhas) | **`88.94%`** (`418/470`) | **`91.28%`** | **`63.73%`** |
| **Total** | **23 suítes** | **56 passando** | **Ambos os gates aprovados (`>= 80%`)** | **`91.70%`** | **`63.32%`** |

Cobertura completa incluindo Unitários, Mockito, ArchUnit (`5` regras), Contrato JSON bilateral, `@WebMvcTest` (RFC 9457) e **Testcontainers** reais (`PostgreSQL 17` + `Redis 7`).

---

<a id="pt-16-docker"></a>
## 16. Hardening de Containers, Compose 3 Redes & Trivy CI

- Imagens multi-stage `eclipse-temurin:21-jre-alpine` com `apk upgrade --no-cache`, executando como usuário **non-root `UID/GID 1001:1001`** (`/sbin/nologin`, `-H`) em paridade com o `postyard-frontend`.
- Controles runtime no `compose.yaml`: `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true`, limites `mem_limit`/`cpus`, zero portas de banco/Redis no compose base e `delivery-worker` isolado apenas na `queue_net`.
- CI com todas as GitHub Actions **pinadas por SHA imutável** e scan **Trivy OCI** bloqueando qualquer vulnerabilidade `CRITICAL` ou `HIGH`.

---

<a id="pt-17-chaos"></a>
## 17. Prova Reproduzível de Recuperação de Caos (SIGKILL)

O script [`scripts/verify-chaos.sh`](scripts/verify-chaos.sh) roda automaticamente em todo push e PR no GitHub Actions: sobe `--scale delivery-worker=3`, aguarda 3 heartbeats vivos, dispara um lote de **30 e-mails**, executa **`docker kill` + `docker rm -f`** em um worker ativo no meio do processamento e comprova **`DB SENT = 30/30`**, **`DB DLQ = 0`** e **`Mailpit = 30/30`** via `XPENDING`/`XCLAIM`.

---

<a id="pt-18-layout-stack"></a>
## 18. Estrutura do Repositório & Stack Tecnológica

Java 21 LTS (Virtual Threads) · Spring Boot `4.2.1` · Hibernate `7.4` · Jackson 3 · PostgreSQL `17` Alpine · Flyway · Redis `7` Alpine (Streams + ZSET + AOF) · Mailpit `v1.22` · Springdoc OpenAPI · Micrometer + Prometheus · Logstash JSON · JUnit 5 · Mockito · AssertJ · ArchUnit · Testcontainers · JaCoCo · Docker Compose V2 · Trivy · GitHub Actions. A árvore de diretórios completa está na [Seção 18 em inglês](#en-18-layout-stack).

---

<a id="pt-19-getting-started"></a>
## 19. Como Executar & Referência Completa de Variáveis

```bash
cp .env.example .env

# Subir PostgreSQL 17, Redis 7, Mailpit, dispatch-api e 3 réplicas do delivery-worker
docker compose up --build --scale delivery-worker=3

# Gate de higiene (<= 500 LOC/arquivo) + suítes Maven/Testcontainers/JaCoCo
bash scripts/check-loc.sh
mvn -B -f services/dispatch-api/pom.xml test
mvn -B -f services/delivery-worker/pom.xml test

# Prova automatizada de recuperação SIGKILL (30/30 e-mails no Mailpit)
bash scripts/verify-chaos.sh
```

A tabela completa de variáveis de ambiente (`POSTGRES_*`, `REDIS_*`, `SMTP_*`, `WORKER_MAX_ATTEMPTS`, `WORKER_CLAIM_IDLE_MS`, `POSTYARD_FROM_ADDRESS`) está na [Seção 19 em inglês](#en-19-getting-started).

---

<a id="pt-20-adrs"></a>
## 20. Architecture Decision Records & Escopo Deliberado

- [Especificação de Arquitetura](docs/ARCHITECTURE.md) · [Plano de Implementação](docs/IMPLEMENTATION_PLAN.md)
- [ADR-001: Segmentação em 3 Redes Docker & Hardening](docs/adr/ADR-001-docker-network-segmentation.md)
- [ADR-002: Fronteiras de Microserviços & Clean Architecture](docs/adr/ADR-002-microservices-boundary-and-clean-architecture.md)
- [ADR-003: Transactional Outbox, Redis Streams, Backoff & Idempotência](docs/adr/ADR-003-redis-queue-retry-backoff-dlq.md)

**Escopo Deliberado (Anti-Overengineering):** evita intencionalmente Kafka, Kubernetes, Helm, Istio ou JARs compartilhados em runtime, resolvendo todos os modos reais de falha distribuída com apenas 2 microserviços coesos sobre PostgreSQL 17 e Redis 7 Streams.

---

<a id="pt-21-runbooks"></a>
## 21. Runbooks Operacionais de SRE

- **Queda de Worker / Crescimento da PEL:** verifique `GET /api/workers` (heartbeats com `TTL 10s`), inspecione `docker compose exec queue redis-cli XPENDING postyard:stream:jobs delivery-workers` e escale com `docker compose up -d --scale delivery-worker=3` caso todas as réplicas tenham caído.
- **Pico na Dead-Letter Queue (`deadLetterCount > 0`):** consulte `GET /api/messages?status=DEAD_LETTER` e `GET /api/messages/{id}` para auditar `attempts[].errorMessage` e `correlationId`; após normalizar o SMTP, execute `POST /api/messages/{id}/replay`.
- **Acúmulo no Outbox durante oscilação do Redis:** valide `docker compose exec queue redis-cli ping`; ao retornar, `OutboxRelayService` drena automaticamente em lotes de `50` (`FOR UPDATE SKIP LOCKED`) a cada `250ms`.

---

<a id="pt-22-author"></a>
## 22. Roadmap & Autor

- [x] Microserviços independentes `dispatch-api` e `delivery-worker` com ArchUnit, Flyway `V1`–`V2`, Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter e Mailpit SMTP.
- [x] Prova reproduzível de caos `SIGKILL`, gates JaCoCo `>= 80%`, CI com Trivy e Actions pinadas por SHA, além do front-end Angular 22 (`postyard-frontend`).
- [ ] Exportação opcional de traces OpenTelemetry OTLP em conjunto com `X-Correlation-ID` para visualização multi-hop no Jaeger.
- [ ] Endpoint de replay em lote de DLQ com throttling configurável.

**Autor:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. Todos os Direitos Reservados (proibida cópia, modificação ou redistribuição sem autorização por escrito).
