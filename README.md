# Postyard Backend

<div align="center">

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Virtual Threads](https://img.shields.io/badge/Virtual%20Threads-Project%20Loom-437291?logo=openjdk&logoColor=white)](https://openjdk.org/projects/loom/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17%20Alpine-336791?logo=postgresql&logoColor=white)](#en-6-persistence)
[![Redis 7 Streams](https://img.shields.io/badge/Redis-7%20Streams%20%26%20ZSET-DC382D?logo=redis&logoColor=white)](#en-8-redis-streams)
[![Flyway](https://img.shields.io/badge/Flyway-V1--V2%20Migrations-CC0202?logo=flyway&logoColor=white)](#en-6-persistence)
[![ArchUnit](https://img.shields.io/badge/ArchUnit-5%20Rules%20Passing-0A66C2)](#en-4-clean-architecture)
[![Tests](https://img.shields.io/badge/Tests-56%20Surefire%20%7C%200%20Failures-brightgreen?logo=junit5&logoColor=white)](#en-14-testing)
[![JaCoCo](https://img.shields.io/badge/JaCoCo-92.7%25%20API%20%7C%2088.9%25%20Worker-brightgreen)](#en-14-testing)
[![Trivy](https://img.shields.io/badge/Trivy%20OCI-0%20Critical%20%7C%200%20High-brightgreen?logo=aquasec&logoColor=white)](#en-15-docker)
[![Docker](https://img.shields.io/badge/Docker-3%20Isolated%20Networks-2496ED?logo=docker&logoColor=white)](#en-15-docker)
[![Postyard Backend CI](https://github.com/DevYuriVieira/postyard-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/DevYuriVieira/postyard-backend/actions/workflows/ci.yml)

**Event-Driven Microservices Platform for Asynchronous Email Dispatch & Scalable Worker Orchestration**<br>
*Two independent Java 21 + Spring Boot 4.2.1 microservices (`dispatch-api` & `delivery-worker`) built with ArchUnit-enforced Clean Architecture, PostgreSQL 17 Transactional Outbox (`FOR UPDATE SKIP LOCKED`), Redis 7 Streams (`XPENDING`/`XCLAIM`), Full-Jitter exponential backoff, post-SMTP deduplication, RFC 9457 `ProblemDetail`, real-time SSE, hardened non-root containers across 3 isolated Docker networks, and reproducible `SIGKILL` chaos recovery.*

Companion front-end console: **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** *(Angular 22 100% TypeScript SFCs + Hardened Non-Root Alpine 3.24 / Nginx 1.30 Reverse Proxy)*

[🇺🇸 English](#-english) &nbsp;•&nbsp; [🇧🇷 Português](#-português)

</div>

---

<a name="-english"></a>
# 🇺🇸 English

## Executive Engineering Summary

| Engineering Area | Implementation in Postyard Backend |
|---|---|
| **Architectural Style** | **2 Independent Microservices** (`services/dispatch-api` + `services/delivery-worker`) with independent `pom.xml`, independent `Dockerfile`, zero shared runtime JARs, and strict **Database-per-Service** isolation |
| **Clean Architecture Governance** | Strict `domain` &larr; `application` &larr; `infrastructure` dependency inversion enforced at build time by **5 ArchUnit rules** (`CleanArchitectureTest` + `WorkerCleanArchitectureTest`), proving zero Spring/JPA/Web dependencies inside `domain`/`application` and zero DB/Web dependencies in `delivery-worker` |
| **Runtime & Platform** | **Java 21 LTS** with **Project Loom Virtual Threads** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.1** (Spring Framework 7, Hibernate 7.4, Jackson 3 `tools.jackson.*`) |
| **Relational Persistence** | **PostgreSQL 17 Alpine** owned exclusively by `dispatch-api` + **Flyway (`V1`–`V2`)**, `ddl-auto: validate`, `open-in-view: false`, UTC JDBC timezone, `@Version` optimistic locking, and `UNIQUE(message_id, attempt_number)` |
| **Zero Dual-Write Outbox** | **Transactional Outbox** (`messages` + `outbox_events` committed in the same ACID transaction), multi-instance polling via `FOR UPDATE SKIP LOCKED`, partial index on `published_at IS NULL`, and bounded 500-row retention purge (`V2` partial index) |
| **Durable Stream Messaging** | **Redis 7 (AOF)** Streams (`postyard:stream:jobs`, `postyard:stream:outcomes`, `postyard:stream:dlq`) with `XREADGROUP`, post-commit `XACK`, `XPENDING`/`XCLAIM` orphan recovery (`30s` default idle), and bounded `MAXLEN ~` trimming |
| **Retries, Backoff & DLQ** | **Full-Jitter Exponential Backoff** (`random(0, min(cap, base * 2^attempt))`) scheduled in Redis `ZSET` (`postyard:queue:retry`), atomic `ZREM` promotion across scaled workers, DLQ routing, and one-click `POST /api/messages/{id}/replay` |
| **End-to-End Idempotency** | Producer: `Idempotency-Key` (`UNIQUE` + concurrent race recovery to `200 OK` + `X-Idempotency-Replayed: true`, `422 Unprocessable Content` on payload mismatch). Worker: post-SMTP marker (`SET EX 300`) with `SENT` re-emission + deterministic SMTP `Message-ID`. State owner: monotonic state machine + `@Version` |
| **Graceful `SIGTERM` Drain** | Headless worker (`web-application-type: none`) runs its loop on a non-daemon platform thread; on `SIGTERM`, stops polling new records, drains the already-claimed micro-batch within `15s`, and prunes idle consumers via `XGROUP DELCONSUMER` |
| **Real-Time Telemetry & SSE** | Named **Server-Sent Events** (`GET /api/events` — `CONNECTED`, `HEARTBEAT`, `MESSAGE_*`) via thread-safe `SseEmitterHub` (per-emitter sync, 200 subscriber cap -> `503`), plus live container heartbeats (`postyard:worker:{hostname}`, `TTL 10s`) |
| **Observability & Error Contract** | End-to-end **`X-Correlation-ID`** propagation (HTTP &rarr; Outbox &rarr; Redis Streams &rarr; SMTP headers &rarr; MDC), **Logstash JSON** console logs, **RFC 9457 `ProblemDetail`** (`GlobalExceptionHandler`), **OpenAPI 3** (`/api/docs`, `/api/swagger-ui.html`), and **Micrometer/Prometheus** (`/actuator/prometheus`) |
| **Email Delivery Verification** | Real **SMTP delivery** (`JavaMailSender` with custom `MimeMessage.updateMessageID()`) captured in **Mailpit** (`:1025` SMTP / `:8025` Web UI) |
| **3-Network Docker Hardening** | 3 explicit networks (`edge_net`, internal `db_net`, internal `queue_net`), zero exposed DB/Redis ports in base `compose.yaml`, multi-stage Alpine JRE 21 images running as **non-root `UID/GID 1001:1001`**, `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true`, and `mem_limit`/`cpus` |
| **Automated Testing & Coverage** | **56 Surefire tests** (`33` `dispatch-api` + `23` `delivery-worker`, `0` failures) across Unit, Mockito, ArchUnit, Bilateral JSON Contract, MockMvc, and **Testcontainers** (`PostgreSQL 17` + `Redis 7`). **JaCoCo** (gate `&ge; 80%` enforced): **`92.66%` lines** (`dispatch-api`) & **`88.94%` lines** (`delivery-worker`) |
| **CI/CD, Hygiene & Chaos Proof** | SHA-pinned `.github/workflows/ci.yml`: `<= 500 LOC/file` gate (`scripts/check-loc.sh`), Maven + ArchUnit + Testcontainers + JaCoCo, **Trivy OCI scan** (`0` `CRITICAL`/`HIGH`), and automated **30-email `SIGKILL` chaos recovery proof** (`scripts/verify-chaos.sh`) |

---

## Table of Contents

<details open>
<summary><b>Click to expand / collapse full table of contents</b></summary>

### Part I: Origin, Architecture & Domain Invariants
- [1. Overview & Cod3r Modernization Reference](#en-1-overview)
- [2. Microservices Boundaries & Core Capabilities](#en-2-capabilities)
- [3. System Architecture (3 Isolated Docker Networks)](#en-3-architecture)
- [4. Clean Architecture & ArchUnit Guardrails](#en-4-clean-architecture)
- [5. Domain Model & Monotonic State Machine](#en-5-domain-model)
- [6. PostgreSQL 17 Persistence & Flyway Migrations](#en-6-persistence)

### Part II: Outbox, Redis Streams, Idempotency & Fault Tolerance
- [7. Transactional Outbox & Retention Lifecycle](#en-7-outbox)
- [8. Redis 7 Streams, Orphan Recovery & Full-Jitter Retries](#en-8-redis-streams)
- [9. End-to-End Idempotency & Graceful SIGTERM Shutdown](#en-9-idempotency)
- [10. Failure Scenarios Matrix](#en-10-failures)

### Part III: API Surface, Observability & Verification
- [11. Complete REST API & SSE Contract Inventory](#en-11-api)
- [12. RFC 9457 ProblemDetail & End-to-End Correlation Tracing](#en-12-errors-tracing)
- [13. Repository Layout](#en-13-layout)
- [14. Automated Testing Strategy & JaCoCo Coverage](#en-14-testing)

### Part IV: Containers, Chaos Engineering, Operations & ADRs
- [15. Container Hardening, 3-Network Compose & Trivy CI](#en-15-docker)
- [16. Reproducible SIGKILL Chaos Recovery Proof](#en-16-chaos)
- [17. Complete Technology Stack](#en-17-stack)
- [18. Getting Started & Configuration Reference](#en-18-getting-started)
- [19. Architecture Decision Records & Deliberate Scope](#en-19-adrs)
- [20. Roadmap & Author](#en-20-author)

</details>

---

<a id="en-1-overview"></a>
## 1. Overview & Cod3r Modernization Reference

**Postyard Backend** is inspired by the capstone architecture (**Chapter 6: Multi-Container Email Sender with Scalable Workers**) from the classic **Curso de Docker** by **Cod3r** (*Juracy Filho & Leonardo Leitão*, v1.0, 2017).

It preserves the exact 3-network container isolation diagram from Chapter 6 and modernizes every layer into a **2026 event-driven microservices platform** that eliminates silent distributed failure modes without introducing unnecessary infrastructure bloat:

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
- **Owns:** PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), `Idempotency-Key` deduplication and payload-mismatch validation (`422`), batch fan-out (`1..100` emails), Transactional Outbox relay & sliced retention purge, durable Redis Stream outcome consumer (`XREADGROUP` + `XPENDING`/`XCLAIM`), manual DLQ replay, RFC 9457 error handling, OpenAPI 3 docs, Prometheus metrics, and SSE broadcasting (`/api/events`).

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

Both microservices enforce strict inward-pointing dependencies verified automatically on every Maven build:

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

### Enforced ArchUnit Rules (5 Rules across both services)
1. **`dispatch-api` `domain` isolation:** Zero imports from `org.springframework..`, `jakarta.persistence..`, `org.hibernate..`, `tools.jackson..`, `com.fasterxml.jackson..`, `..application..`, or `..infrastructure..`.
2. **`dispatch-api` `application` isolation:** Zero imports from Spring, JPA, Hibernate, Jackson, or `..infrastructure..`.
3. **`delivery-worker` `domain` isolation:** Zero imports from Spring, Jakarta Mail, Jackson, `..application..`, or `..infrastructure..`.
4. **`delivery-worker` `application` isolation:** Zero imports from Spring, Jakarta Mail, Jackson, or `..infrastructure..`.
5. **`delivery-worker` Database-per-Service boundary:** Entire `com.postyard.worker..` package is forbidden from depending on `jakarta.persistence..`, `org.hibernate..`, `javax.sql..`, `java.sql..`, `org.postgresql..`, `org.springframework.web..`, or `org.springframework.data.jpa..`.

---

<a id="en-5-domain-model"></a>
## 5. Domain Model & Monotonic State Machine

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

- **Monotonic Transition Guard (`Message.applyDeliveryOutcome`):** Under at-least-once delivery, out-of-order redelivered events can never regress a terminal `SENT` message or overwrite a higher `attemptCount` with an older attempt.
- **Audit-Preserving Replay (`Message.replay`):** Replaying a `DEAD_LETTER` message keeps `attemptCount` monotonic and increases `maxAttempts` by `replayAdditionalAttempts`, preserving `UNIQUE(message_id, attempt_number)` and the complete SMTP failure audit trail.

---

<a id="en-6-persistence"></a>
## 6. PostgreSQL 17 Persistence & Flyway Migrations

Schema ownership belongs exclusively to `services/dispatch-api` via versioned Flyway migrations (`ddl-auto: validate`, `open-in-view: false`):

| Migration | Tables & Indexes | Key Invariants |
|---|---|---|
| `V1__create_postyard_schema.sql` | `messages`, `delivery_attempts`, `outbox_events` | `messages.version` (`@Version` optimistic lock), `messages.idempotency_key UNIQUE`, `delivery_attempts UNIQUE(message_id, attempt_number)` with `ON DELETE CASCADE`, partial index `idx_outbox_unpublished` (`WHERE published_at IS NULL`) |
| `V2__add_outbox_published_index.sql` | `idx_outbox_published_at` on `outbox_events(published_at)` | Partial index (`WHERE published_at IS NOT NULL`) enabling index-only bounded 500-row retention purges without table scans |

---

<a id="en-7-outbox"></a>
## 7. Transactional Outbox & Retention Lifecycle

- **Atomic Commit:** `DispatchMessageService` and `ReplayDeadLetterService` persist `Message` and `OutboxEvent` inside the same PostgreSQL ACID transaction (`TransactionPort`). If Redis is unavailable during ingestion, accepted requests remain durably stored in `outbox_events`.
- **Contention-Free Relay:** `OutboxRelayService` claims pending rows in batches of `50` (`250ms` interval) using `SELECT ... FOR UPDATE SKIP LOCKED`, publishes each record via `XADD postyard:stream:jobs`, and marks `published_at` per record. If Redis fails mid-batch, already-published rows still commit their `published_at` marker.
- **Bounded Retention Purge:** Hourly cleanup deletes published outbox rows older than `24h` in `500`-row slices (`LIMIT 500` via `ctid` subquery) backed by `V2__add_outbox_published_index.sql` to avoid long-running table locks.

---

<a id="en-8-redis-streams"></a>
## 8. Redis 7 Streams, Orphan Recovery & Full-Jitter Retries

| Redis Key | Type | Role |
|---|---|---|
| `postyard:stream:jobs` | `STREAM` (group: `delivery-workers`, `MAXLEN ~ 10000`) | Durable at-least-once job delivery (`XADD` by Outbox relay, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` by workers) |
| `postyard:stream:outcomes` | `STREAM` (group: `dispatch-api`, `MAXLEN ~ 10000`) | Durable outcome feedback (`XADD` by workers, `XREADGROUP` / `XPENDING`+`XCLAIM` / post-commit `XACK` by `dispatch-api`) |
| `postyard:stream:dlq` | `STREAM` (`MAXLEN ~ 5000`) | Dead-Letter Stream mirror for exhausted jobs |
| `postyard:queue:retry` | `ZSET` (score = due epoch ms) | Full-Jitter delayed retry queue (`random(0, min(30s, 1s * 2^attempt))`); atomic `ZREM` guarantees single promotion across scaled workers |
| `postyard:dedupe:{messageId}:{attempt}` | `STRING` (`EX 300`) | Post-SMTP delivery marker preventing duplicate sends after `XCLAIM` while re-emitting `SENT` if a worker crashed before `XACK` |
| `postyard:worker:{hostname}` | `HASH` (`TTL 10s`) | Active container heartbeats (`hostname`, `startedAt`, `lastBeatAt`, `processedCount`) |

---

<a id="en-9-idempotency"></a>
## 9. End-to-End Idempotency & Graceful SIGTERM Shutdown

1. **HTTP Ingestion (`dispatch-api`):** Optional `Idempotency-Key` header enforced by `UNIQUE(idempotency_key)`. Exact payload replay (including concurrent race recovery on `DuplicateIdempotencyKeyException`) returns `200 OK` with `X-Idempotency-Replayed: true`. Reusing a key with a different recipient/subject/body/flag returns `422 Unprocessable Content` (`urn:postyard:error:idempotency-key-payload-mismatch`).
2. **SMTP Execution (`delivery-worker`):** The worker sets `postyard:dedupe:{messageId}:{attempt}` **only after SMTP succeeds** (`EX 300`) and overrides `MimeMessage.updateMessageID()` with a deterministic `<postyard.{messageId}.attempt-{attempt}@postyard.local>`. If a worker dies before SMTP, the peer retries SMTP cleanly; if it dies after SMTP and before `XACK`, the peer detects the marker, skips duplicate SMTP, re-emits `SENT`, and `XACK`s.
3. **Graceful `SIGTERM` Drain:** On scale-down or stop (`stop_grace_period: 20s`), `EmailWorkerLoop` stops polling `XREADGROUP`, finishes processing the already-claimed micro-batch within the `15s` drain budget, removes its heartbeat key, and executes `XGROUP DELCONSUMER` once `pending == 0`.

---

<a id="en-10-failures"></a>
## 10. Failure Scenarios Matrix

| Failure Scenario | System Behavior | Observed Guarantee |
|---|---|---|
| **Worker killed (`SIGKILL`/OOM) mid-SMTP** | Unacknowledged job stays in Redis PEL; surviving worker reclaims it via `XPENDING`/`XCLAIM` after `WORKER_CLAIM_IDLE_MS` | **Zero message loss** (verified by `scripts/verify-chaos.sh`: `30/30` in Mailpit) |
| **Worker killed after SMTP `250 OK` but before `XACK`** | Surviving worker reclaims job, hits `postyard:dedupe:{messageId}:{attempt}`, skips duplicate SMTP, re-emits `SENT`, and `XACK`s | **Zero duplicate emails** + state converges to `SENT` |
| **Redis unavailable during `POST /api/messages`** | `dispatch-api` commits `messages` + `outbox_events` in PostgreSQL; `OutboxRelayService` retries every `250ms` once Redis returns | **Zero dual-write loss** |
| **`dispatch-api` restarts while workers emit outcomes** | Outcomes persist in `postyard:stream:outcomes`; consumer group `dispatch-api` resumes and `XACK`s only after PostgreSQL commit | **Zero stuck `PROCESSING` records** |
| **Transient SMTP outage across many messages** | Workers schedule Full-Jitter backoff in `postyard:queue:retry` (`ZSET`), spreading retry spikes; exhausted jobs route to `DEAD_LETTER` | **No thundering herd** + one-click DLQ replay |
| **Concurrent duplicate `POST /api/messages` with same `Idempotency-Key`** | Losing transaction catches `DuplicateIdempotencyKeyException`, reloads winner, validates payload (`200 OK` or `422`) | **Exactly-once message creation** |
| **Out-of-order / redelivered outcome event** | `Message.applyDeliveryOutcome` rejects regression from `SENT` or lower attempt; `UNIQUE(message_id, attempt_number)` ignores duplicate attempts | **Strict state monotonicity** |

---

<a id="en-11-api"></a>
## 11. Complete REST API & SSE Contract Inventory

| Method & Endpoint | Status | Description |
|---|---|---|
| `POST /api/messages` | `202` / `200` / `422` | Queue a single email (`Idempotency-Key`, `X-Correlation-ID`, optional `simulateFailure`). Returns `200` + `X-Idempotency-Replayed: true` on exact replay, `422` on payload mismatch |
| `POST /api/messages/batch` | `202` | Queue `1..100` emails atomically in a single transaction to observe scaled worker fan-out |
| `GET /api/messages` | `200` | Paginated message list (`?status=QUEUED\|PROCESSING\|RETRY_SCHEDULED\|SENT\|DEAD_LETTER&page=0&size=20`) |
| `GET /api/messages/{id}` | `200` / `404` | Detailed message view with `message` and full `attempts` SMTP audit trail |
| `POST /api/messages/{id}/replay` | `202` / `404` / `409` | Re-enqueue a `DEAD_LETTER` message via transactional outbox (`409` with `currentStatus` if not `DEAD_LETTER`) |
| `GET /api/workers` | `200` | Active scaled `delivery-worker` containers (`workers[]`) + PostgreSQL/Redis stream & retry queue `metrics` |
| `GET /api/events` | `200` (`text/event-stream`) | Named SSE events: `CONNECTED`, `HEARTBEAT`, `MESSAGE_QUEUED`, `MESSAGE_PROCESSING`, `MESSAGE_RETRY_SCHEDULED`, `MESSAGE_SENT`, `MESSAGE_DEAD_LETTER`, `MESSAGE_REPLAYED` |
| `GET /api/docs` · `/api/swagger-ui.html` | `200` | OpenAPI 3 specification and interactive Swagger UI |
| `GET /actuator/health` · `/actuator/prometheus` | `200` | Liveness/readiness probes and Prometheus metrics scrape endpoint |

### Quick cURL Walkthrough
```bash
# 1. Dispatch a single email with Idempotency-Key and X-Correlation-ID
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -H "X-Correlation-ID: trace-demo-001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 2. Dispatch a 30-email batch across 3 scaled workers
curl -sS -X POST http://localhost:8080/api/messages/batch \
  -H "Content-Type: application/json" \
  -d '{"recipient":"load@postyard.dev","subject":"Scale Test","body":"Fan-out check","count":30,"simulateFailure":false}'

# 3. Inspect active worker heartbeats and stream depths
curl -sS http://localhost:8080/api/workers

# 4. Subscribe to real-time SSE transitions
curl -N http://localhost:8080/api/events
```

---

<a id="en-12-errors-tracing"></a>
## 12. RFC 9457 ProblemDetail & End-to-End Correlation Tracing

- **`CorrelationIdFilter`:** Accepts incoming `X-Correlation-ID` (trimmed and capped at 64 chars) or generates a UUID, echoes it in the response header, binds it to SLF4J MDC (`correlationId`), and propagates it through `outbox_events`, Redis Stream fields, worker MDC logs, `delivery_attempts`, and SMTP `X-Correlation-ID` headers.
- **`GlobalExceptionHandler`:** Translates every error into sanitized **RFC 9457 `ProblemDetail`** payloads (`application/problem+json`) with `type` URN (`urn:postyard:error:*`), `title`, `status`, `detail`, `instance`, `correlationId`, and `timestamp` — mapping validation (`400` + `errors`), not found (`404`), invalid replay / unique / `@Version` conflicts (`409`), idempotency payload mismatch (`422` + `idempotencyKey`), SSE cap (`503`), and sanitized unexpected errors (`500`).
- **Strict Same-Origin Edge Boundary:** `dispatch-api` exposes zero wildcard `@CrossOrigin` headers; browser traffic enters through `postyard-frontend`'s same-origin Nginx edge proxy (`:8088/api/*` -> `dispatch-api:8080/api/*`).

---

<a id="en-13-layout"></a>
## 13. Repository Layout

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

---

<a id="en-14-testing"></a>
## 14. Automated Testing Strategy & JaCoCo Coverage

| Service | Surefire Tests | Test Layers Covered | JaCoCo Line Coverage (Gate &ge; 80%) | JaCoCo Instructions | JaCoCo Branches |
|---|---|---|---|---|---|
| **`dispatch-api`** | **33 passing** (`0` failures) | Domain state machine, Mockito application & infrastructure unit tests, ArchUnit (`2` rules), JSON stream contract, `@WebMvcTest` RFC 9457, `SseEmitterHub`, and **Testcontainers** (`PostgreSQL 17` + `Redis 7`) | **`92.66%`** (`858/926`) | **`91.91%`** (`3,818/4,154`) | **`63.10%`** (`118/187`) |
| **`delivery-worker`** | **23 passing** (`0` failures) | `RetryPolicy` Full-Jitter bounds, Mockito worker/loop/scheduler/SMTP tests, ArchUnit (`3` rules), bilateral JSON contract, and **Testcontainers** (`Redis 7` orphan reclaim + retry promotion) | **`88.94%`** (`418/470`) | **`91.28%`** (`1,894/2,075`) | **`63.73%`** (`65/102`) |
| **Total** | **56 passing** | Unit + Mockito + ArchUnit + Contract + WebMvc + Testcontainers | **Both gates met (`>= 80%`)** | **`91.70%` combined** | **`63.32%` combined** |

---

<a id="en-15-docker"></a>
## 15. Container Hardening, 3-Network Compose & Trivy CI

- **Non-Root Runtime Images:** Both services build with `maven:3.9.12-eclipse-temurin-21-alpine` and run on `eclipse-temurin:21-jre-alpine` patched via `apk upgrade --no-cache`, executing under dedicated `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`).
- **Least-Privilege Runtime Controls:** Both application containers enforce `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `security_opt: [no-new-privileges:true]`, and explicit `mem_limit`/`cpus` ceilings.
- **Network Segmentation:** Base `compose.yaml` exposes zero PostgreSQL (`5432`) or Redis (`6379`) host ports; `delivery-worker` attaches exclusively to internal `queue_net`.
- **Supply-Chain CI:** `.github/workflows/ci.yml` pins all GitHub Actions (`checkout`, `setup-java`, `upload-artifact`, `trivy-action`) to immutable commit SHAs and fails the build on any `CRITICAL` or `HIGH` Trivy OCI vulnerability.

---

<a id="en-16-chaos"></a>
## 16. Reproducible SIGKILL Chaos Recovery Proof

Rather than claiming fault tolerance on paper, `scripts/verify-chaos.sh` runs automatically on every push and PR in GitHub Actions:

1. Starts the full stack with `--scale delivery-worker=3` (`WORKER_CLAIM_IDLE_MS=5000`).
2. Waits until all 3 scaled worker replicas publish live heartbeats in `GET /api/workers`.
3. Dispatches a **30-email batch** (`POST /api/messages/batch`) and immediately executes **`docker kill` + `docker rm -f`** on an active worker container mid-flight.
4. Polls PostgreSQL (`GET /api/workers`) and Mailpit (`GET /api/v1/messages`) until confirming **`DB SENT = 30/30`**, **`DB DLQ = 0`**, and **`Mailpit = 30/30`** (zero lost emails, zero duplicates).

---

<a id="en-17-stack"></a>
## 17. Complete Technology Stack

Java 21 LTS (Virtual Threads) · Spring Boot `4.2.1` (Spring WebMVC, Spring Data JPA, Spring Data Redis, Spring Mail, Spring Validation, Spring Boot Actuator) · Hibernate `7.4` · Jackson 3 (`tools.jackson`) · PostgreSQL `17` Alpine · Flyway · Redis `7` Alpine (Streams + ZSET + AOF) · Mailpit `v1.22` · Springdoc OpenAPI · Micrometer + Prometheus · Logstash Structured JSON Logging · JUnit 5 · Mockito · AssertJ · ArchUnit · Testcontainers · JaCoCo · Docker Compose V2 · Trivy · GitHub Actions.

---

<a id="en-18-getting-started"></a>
## 18. Getting Started & Configuration Reference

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

### Key Environment Variables

| Variable | Default | Service | Purpose |
|---|---|---|---|
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | `postyard` / `postyard` / `postyard_secret` | `db`, `dispatch-api` | PostgreSQL 17 credentials (isolated on `db_net`) |
| `MAILPIT_UI_PORT` | `8025` | `mailpit` | Host port for Mailpit Web Inbox UI |
| `WORKER_MAX_ATTEMPTS` | `3` | `dispatch-api`, `delivery-worker` | Max delivery attempts before routing to `DEAD_LETTER` |
| `WORKER_CLAIM_IDLE_MS` | `30000` | `delivery-worker` | Idle threshold before `XPENDING`/`XCLAIM` orphan recovery |
| `POSTYARD_FROM_ADDRESS` | `noreply@postyard.local` | `delivery-worker` | Envelope sender used by `MailpitSmtpTransportAdapter` |

---

<a id="en-19-adrs"></a>
## 19. Architecture Decision Records & Deliberate Scope

- [Architecture Specification](docs/ARCHITECTURE.md)
- [Implementation Plan](docs/IMPLEMENTATION_PLAN.md)
- [ADR-001: Docker 3-Network Segmentation & Production Container Hardening](docs/adr/ADR-001-docker-network-segmentation.md)
- [ADR-002: Independent Microservices Boundary & Enforced Clean Architecture](docs/adr/ADR-002-microservices-boundary-and-clean-architecture.md)
- [ADR-003: Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter Backoff & Idempotent Delivery](docs/adr/ADR-003-redis-queue-retry-backoff-dlq.md)

**Deliberate Scope (Anti-Overengineering):** Postyard intentionally avoids Kafka, Kubernetes, Helm, Istio, or shared runtime JARs. Two focused microservices over PostgreSQL 17 and Redis 7 Streams solve dual-writes, worker crashes, duplicate delivery, and live telemetry with minimal operational overhead.

---

<a id="en-20-author"></a>
## 20. Roadmap & Author

- [x] Independent `dispatch-api` & `delivery-worker` microservices with ArchUnit, Flyway, Transactional Outbox, Redis Streams, Full-Jitter retries, and Mailpit SMTP.
- [x] Reproducible `SIGKILL` chaos recovery proof, `>= 80%` JaCoCo gates, Trivy OCI scans, and companion Angular 22 frontend (`postyard-frontend`).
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
| **Estilo Arquitetural** | **2 Microserviços Independentes** (`services/dispatch-api` + `services/delivery-worker`) com `pom.xml` próprio, `Dockerfile` próprio, zero JAR compartilhado em runtime e isolamento real **Database-per-Service** |
| **Governança Clean Architecture** | Inversão estrita `domain` &larr; `application` &larr; `infrastructure` imposta em build-time por **5 regras ArchUnit** (`CleanArchitectureTest` + `WorkerCleanArchitectureTest`), bloqueando qualquer dependência de Spring/JPA/Web no domínio e qualquer dependência de banco/web no `delivery-worker` |
| **Runtime & Plataforma** | **Java 21 LTS** com **Virtual Threads (Project Loom)** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.1** (Spring Framework 7, Hibernate 7.4, Jackson 3 `tools.jackson.*`) |
| **Persistência Relacional** | **PostgreSQL 17 Alpine** pertencente exclusivamente ao `dispatch-api` + **Flyway (`V1`–`V2`)**, `ddl-auto: validate`, `open-in-view: false`, timezone UTC, lock otimista `@Version` e `UNIQUE(message_id, attempt_number)` |
| **Transactional Outbox (Zero Dual-Write)** | `messages` + `outbox_events` persistidos na mesma transação ACID; relay multi-instância via `FOR UPDATE SKIP LOCKED`, índice parcial em `published_at IS NULL` e expurgo fatiado em lotes de 500 linhas (`V2`) |
| **Mensageria Durável (Redis Streams)** | **Redis 7 (AOF)** Streams (`postyard:stream:jobs`, `postyard:stream:outcomes`, `postyard:stream:dlq`) com `XREADGROUP`, `XACK` pós-commit, resgate de órfãos `XPENDING`/`XCLAIM` (`30s`) e `MAXLEN ~` |
| **Retries, Backoff & DLQ** | **Full-Jitter Exponential Backoff** (`random(0, min(cap, base * 2^attempt))`) em Redis `ZSET` (`postyard:queue:retry`), promoção atômica com `ZREM`, roteamento DLQ e `POST /api/messages/{id}/replay` |
| **Idempotência Ponta a Ponta** | Produtor: `Idempotency-Key` (`200 OK` + `X-Idempotency-Replayed: true` em replay exato, `422 Unprocessable Content` se o payload divergir). Worker: marker pós-SMTP (`SET EX 300`) com reemissão de `SENT` + `Message-ID` SMTP determinístico. Estado: máquina monotônica + `@Version` |
| **Shutdown Gracioso (`SIGTERM`)** | Worker headless (`web-application-type: none`) em platform thread não-daemon; no `SIGTERM`, interrompe novos polls, drena o micro-batch já reivindicado dentro de `15s` e remove o consumidor ocioso via `XGROUP DELCONSUMER` |
| **Telemetria em Tempo Real (SSE)** | Eventos nomeados **Server-Sent Events** (`GET /api/events`) via `SseEmitterHub` thread-safe (limite de 200 assinantes -> `503`) + heartbeats de containers (`postyard:worker:{hostname}`, `TTL 10s`) |
| **Observabilidade & Erros** | Propagação ponta a ponta de **`X-Correlation-ID`** (HTTP &rarr; Outbox &rarr; Streams &rarr; SMTP &rarr; MDC), logs **Logstash JSON**, **RFC 9457 `ProblemDetail`**, **OpenAPI 3** (`/api/swagger-ui.html`) e **Prometheus** (`/actuator/prometheus`) |
| **Hardening Docker (3 Redes)** | 3 redes isoladas (`edge_net`, `db_net` interna, `queue_net` interna), zero portas de DB/Redis no `compose.yaml` base, imagens Alpine JRE 21 **non-root `UID/GID 1001:1001`**, `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true` e limites de RAM/CPU |
| **Testes, Cobertura & Caos** | **56 testes Surefire** (`33` API `92.66%` linhas + `23` Worker `88.94%` linhas, gate JaCoCo `&ge; 80%`), Testcontainers (`PostgreSQL 17` + `Redis 7`), **Trivy** (`0` `CRITICAL`/`HIGH`) e **prova de caos `SIGKILL`** (`30/30` no Mailpit) |

---

## 1. Visão Geral & Referência de Modernização (Cod3r Cap. 6)

O **Postyard Backend** moderniza a arquitetura clássica do **Capítulo 6 (Envio de E-mails com Workers Escaláveis)** do **Curso de Docker da Cod3r** (*Juracy Filho & Leonardo Leitão*, 2017) para uma plataforma de microserviços orientada a eventos em **Java 21 + Spring Boot 4.2.1** — preservando a topologia de **3 redes Docker isoladas** e eliminando modos silenciosos de falha distribuída (dual-write, perda de jobs em `SIGKILL`, eventos de status perdidos em restart da API e thundering herd) sem adicionar overengineering (zero Kafka, Kubernetes ou Service Mesh).

Repositório front-end complementar: **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** *(Angular 22 100% TypeScript SFCs + Nginx 1.30 Alpine 3.24 non-root `UID 1001`)*.

## 2. Fronteiras dos Microserviços & Invariantes

- **`services/dispatch-api`** *(redes `edge_net`, `db_net`, `queue_net`)*: único dono do **PostgreSQL 17** (`messages`, `delivery_attempts`, `outbox_events`), ingestão REST com `Idempotency-Key`, relay do Transactional Outbox (`FOR UPDATE SKIP LOCKED`), consumidor durável de resultados (`postyard:stream:outcomes`), replay de DLQ e transmissão SSE (`/api/events`).
- **`services/delivery-worker`** *(somente `queue_net` — zero banco, zero porta HTTP)*: microserviço headless escalável (`--scale delivery-worker=3`) que consome `postyard:stream:jobs` via `XREADGROUP`, recupera órfãos via `XPENDING`/`XCLAIM`, entrega e-mails reais via SMTP no **Mailpit** (`:1025`) com `Message-ID` determinístico, agenda retentativas com **Full-Jitter** em `ZSET` e garante deduplicação pós-SMTP (`EX 300`).

## 3. Como Executar e Validar Localmente

```bash
cp .env.example .env

# Subir toda a stack com 3 réplicas escaladas do delivery-worker
docker compose up --build --scale delivery-worker=3

# Verificar e-mails entregues no Mailpit: http://localhost:8025
# Swagger UI: http://localhost:8080/api/swagger-ui.html
# Prometheus: http://localhost:8080/actuator/prometheus

# Rodar gate de higiene (<= 500 linhas/arquivo), testes + ArchUnit + Testcontainers + JaCoCo
bash scripts/check-loc.sh
mvn -B -f services/dispatch-api/pom.xml test
mvn -B -f services/delivery-worker/pom.xml test

# Executar prova reproduzível de recuperação de caos (SIGKILL em 1 worker no meio de 30 e-mails -> 30/30 no Mailpit)
bash scripts/verify-chaos.sh
```

A especificação detalhada de endpoints, matriz de cenários de falha, variáveis de ambiente e contratos Redis está documentada na [seção completa em inglês](#-english) e nos ADRs em [`docs/adr/`](docs/adr/).

## 4. Autor

**Autor:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. Todos os Direitos Reservados.
