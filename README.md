# Postyard Backend

<div align="center">

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Virtual Threads](https://img.shields.io/badge/Virtual%20Threads-Project%20Loom-437291?logo=openjdk&logoColor=white)](https://openjdk.org/projects/loom/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17%20Alpine-336791?logo=postgresql&logoColor=white)](#en-8-persistence)
[![Redis 7 Streams](https://img.shields.io/badge/Redis-7%20Streams%20%26%20ZSET-DC382D?logo=redis&logoColor=white)](#en-10-redis-streams)
[![Flyway](https://img.shields.io/badge/Flyway-V1--V2%20Migrations-CC0202?logo=flyway&logoColor=white)](#en-8-persistence)
[![ArchUnit](https://img.shields.io/badge/ArchUnit-5%20Rules%20Passing-0A66C2)](#en-4-clean-architecture)
[![Tests](https://img.shields.io/badge/Tests-56%20Surefire%20%7C%200%20Failures-brightgreen?logo=junit5&logoColor=white)](#en-20-testing)
[![JaCoCo](https://img.shields.io/badge/JaCoCo-92.66%25%20API%20%7C%2088.94%25%20Worker-brightgreen)](#en-21-jacoco)
[![Trivy](https://img.shields.io/badge/Trivy%20OCI-0%20Critical%20%7C%200%20High-brightgreen?logo=aquasec&logoColor=white)](#en-22-docker)
[![Chaos Proof](https://img.shields.io/badge/SIGKILL%20Chaos-30%2F30%20Zero--Loss-success)](#en-23-chaos)
[![Docker](https://img.shields.io/badge/Docker-3%20Isolated%20Networks-2496ED?logo=docker&logoColor=white)](#en-22-docker)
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

| Area | Postyard Backend Implementation |
|---|---|
| **Architectural Style** | **2 Independent Microservices** (`services/dispatch-api` + `services/delivery-worker`) with independent `pom.xml`, independent multi-stage `Dockerfile`, zero shared runtime JARs, and strict **Database-per-Service** isolation |
| **Clean Architecture Governance** | Strict `domain` &larr; `application` &larr; `infrastructure` dependency inversion enforced at build time by **5 ArchUnit rules** (`CleanArchitectureTest` + `WorkerCleanArchitectureTest`), proving zero Spring/JPA/Web dependencies in `domain`/`application` and zero DB/Web dependencies in `delivery-worker` |
| **Runtime & Platform** | **Java 21 LTS** with **Project Loom Virtual Threads** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.1** (Spring Framework 7, Hibernate 7.4, Jackson 3 `tools.jackson.*`) |
| **Relational Persistence** | **PostgreSQL 17 Alpine** owned exclusively by `dispatch-api` + **Flyway (`V1`–`V2`)**, `hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false`, UTC JDBC timezone, JPA `@Version` optimistic locking, and `UNIQUE(message_id, attempt_number)` |
| **Transactional Outbox** | Atomic `messages` + `outbox_events` persistence in the same ACID transaction; multi-instance polling via `LIMIT :batchSize FOR UPDATE SKIP LOCKED`, partial index on `published_at IS NULL`, per-row commit on partial Redis outages, and bounded `500`-row retention purge (`V2` partial index) |
| **Durable Stream Messaging** | **Redis 7 Alpine (AOF)** Streams (`postyard:stream:jobs`, `postyard:stream:outcomes`, `postyard:stream:dlq`) with `XREADGROUP`, post-commit `XACK`, `XPENDING`/`XCLAIM` orphan recovery (`30s` default idle), and bounded `MAXLEN ~` trimming |
| **Retries, Backoff & DLQ** | **Full-Jitter Exponential Backoff** (`random(0, min(30s, 1s * 2^attempt))`) scheduled in Redis `ZSET` (`postyard:queue:retry`), atomic `ZREM` promotion across horizontally scaled workers, DLQ routing, and one-click `POST /api/messages/{id}/replay` |
| **End-to-End Idempotency** | Producer: `Idempotency-Key` (`UNIQUE` + concurrent race recovery to `200 OK` + `X-Idempotency-Replayed: true`, `422 Unprocessable Content` on payload mismatch). Worker: post-SMTP marker (`SET EX 300`) with `SENT` re-emission + deterministic SMTP `Message-ID`. State owner: monotonic state machine + `@Version` |
| **Graceful `SIGTERM` Drain** | Headless worker (`web-application-type: none`) runs `EmailWorkerLoop` on a non-daemon platform thread; on `SIGTERM`, stops polling new records, drains the already-claimed micro-batch within `15s`, removes its heartbeat key, and executes `XGROUP DELCONSUMER` once `pending == 0` |
| **Real-Time Telemetry & SSE** | Named **Server-Sent Events** (`GET /api/events` — `CONNECTED`, `HEARTBEAT`, `MESSAGE_*`) via thread-safe `SseEmitterHub` (per-emitter lock, 200 subscriber cap -> `503`), plus live container heartbeats (`postyard:worker:{hostname}`, `TTL 10s`) |
| **Bilateral JSON Contracts** | Zero shared runtime JARs; `DispatchJobPayload`/`DispatchJob` and `DeliveryOutcome`/`DeliveryOutcomeEvent` wire contracts verified bilaterally by `DispatchStreamContractTest` and `StreamPayloadContractTest` |
| **Error Handling & Same-Origin Edge** | Centralized `GlobalExceptionHandler` returning sanitized **RFC 9457 `ProblemDetail`** (`400`, `404`, `409`, `422`, `503`, `500`) with `correlationId` and zero SQL/stacktrace leakage; zero wildcard `@CrossOrigin` headers |
| **Tracing & Observability** | End-to-end **`X-Correlation-ID`** propagation (HTTP &rarr; Outbox &rarr; Redis Streams &rarr; SMTP headers &rarr; MDC), **Logstash JSON** console logs, **OpenAPI 3** (`/api/docs`, `/api/swagger-ui.html`), Actuator liveness/readiness probes, and **5 custom Micrometer/Prometheus counters** (`/actuator/prometheus`) |
| **Real SMTP Delivery** | `MailpitSmtpTransportAdapter` (`JavaMailSender` overriding `MimeMessage.updateMessageID()` for deterministic `<postyard.{messageId}.attempt-{attempt}@postyard.local>`) captured in **Mailpit** (`:1025` SMTP / `:8025` Web UI) |
| **3-Network Docker Hardening** | 3 explicit networks (`edge_net`, internal `db_net`, internal `queue_net`), zero exposed DB/Redis ports in base `compose.yaml`, multi-stage Alpine JRE 21 images running as **non-root `UID/GID 1001:1001`**, `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true`, and `mem_limit`/`cpus` |
| **Automated Testing** | **56 Surefire tests** across **23 test suites** (`33` `dispatch-api` + `23` `delivery-worker`, `0` failures, `0` errors) covering Unit, Mockito, ArchUnit (`5` rules), Bilateral Contract, `@WebMvcTest`, and **Testcontainers** (`PostgreSQL 17` + `Redis 7`) |
| **JaCoCo Coverage (Gate &ge; 80%)** | **`dispatch-api`:** **`92.66%` lines (`858/926`) · `91.91%` instr (`3,818/4,154`) · `63.10%` branch (`118/187`)** — **`delivery-worker`:** **`88.94%` lines (`418/470`) · `91.28%` instr (`1,894/2,075`) · `63.73%` branch (`65/102`)** |
| **CI/CD, Hygiene & Chaos Proof** | SHA-pinned `.github/workflows/ci.yml`: `<= 500 LOC/file` gate (`scripts/check-loc.sh`), Maven + ArchUnit + Testcontainers + JaCoCo, **Trivy OCI scan** (`0` `CRITICAL`/`HIGH`), and automated **30-email `SIGKILL` chaos recovery proof** (`scripts/verify-chaos.sh`) |

---

## Table of Contents

<details open>
<summary><b>Click to expand / collapse full table of contents (35 sections)</b></summary>

### Part I: Origin, Architecture, Domain & Invariants
- [1. Overview & Cod3r Modernization Reference](#en-1-overview)
- [2. Microservices Boundaries & Core Capabilities](#en-2-capabilities)
- [3. System Architecture (3 Isolated Docker Networks)](#en-3-architecture)
- [4. Clean Architecture & 5 ArchUnit Rules](#en-4-clean-architecture)
- [5. Domain Model (Aggregates, Records & Value Policies)](#en-5-domain-model)
- [6. Domain State Machine & Monotonic Transitions](#en-6-state-machine)
- [7. Business Rules, Batch Bounds & Audit-Preserving Replay](#en-7-business-rules)

### Part II: Persistence, Outbox, Redis Streams, Idempotency & SSE
- [8. PostgreSQL 17, Flyway V1–V2 & ACID Persistence](#en-8-persistence)
- [9. Transactional Outbox, SKIP LOCKED & Sliced Retention Purge](#en-9-outbox)
- [10. Redis 7 Streams, Orphan Recovery (XPENDING/XCLAIM) & MAXLEN Trimming](#en-10-redis-streams)
- [11. Full-Jitter Exponential Backoff, Atomic ZREM & DLQ Routing](#en-11-retries-dlq)
- [12. Bilateral JSON Stream Contracts (Zero Shared JAR)](#en-12-contracts)
- [13. Real-Time SSE Hub & Worker Heartbeat Telemetry](#en-13-sse)
- [14. End-to-End Dispatch Sequence, Idempotency & Graceful SIGTERM Drain](#en-14-sequence-idempotency)

### Part III: Failure Matrix, REST API, Error Contract, Observability & Testing
- [15. Failure Scenarios Matrix & Observed Guarantees](#en-15-failures)
- [16. Complete REST API & SSE Endpoints Inventory with JSON Examples](#en-16-api)
- [17. Centralized Error Handling (RFC 9457 ProblemDetail) & Same-Origin Edge](#en-17-errors)
- [18. End-to-End Correlation Tracing, Logstash JSON & Prometheus Metrics](#en-18-observability)
- [19. Repository Structure](#en-19-structure)
- [20. Automated Testing Strategy (56 Tests Across 23 Suites)](#en-20-testing)
- [21. JaCoCo Coverage Breakdown by Package & Service](#en-21-jacoco)

### Part IV: Containers, Chaos Engineering, Operations, ADRs & Technical Appendices
- [22. Containerized Environment (3-Network Compose V2, UID 1001 & Trivy CI)](#en-22-docker)
- [23. Reproducible SIGKILL Chaos Recovery Proof](#en-23-chaos)
- [24. Complete Technology Stack](#en-24-stack)
- [25. Getting Started & Local Verification](#en-25-getting-started)
- [26. Configuration & Environment Variables](#en-26-config)
- [27. Architecture Decision Records (ADRs) & Deliberate Scope](#en-27-adrs)
- [28. Operational SRE Runbooks & Production Hardening Audits](#en-28-runbooks)
- [29. Technical Appendix A — Relational DDL (V1–V2), Indexes & End-to-End cURL Walkthrough](#en-29-appendix-a)
- [30. Technical Appendix B — Bilateral Stream Contracts, Prometheus Counters, 23-Suite Test Matrix, JVM Tuning & Author](#en-30-appendix-b)
- [31. Technical Appendix C — Hardened Dockerfiles (`UID 1001`) & 3-Network `compose.yaml` Blueprint](#en-31-appendix-c)
- [32. Technical Appendix D — Complete 23-Suite Test Catalog & `SIGKILL` Chaos Verification Blueprint](#en-32-appendix-d)
- [33. Technical Appendix E — SHA-Pinned CI/CD Pipeline, LOC Hygiene Gate & PromQL Alert Rules](#en-33-appendix-e)
- [34. Technical Appendix F — Core Invariants Source Blueprints (Outbox, Full-Jitter, Post-SMTP Dedupe & Monotonicity)](#en-34-appendix-f)
- [35. Technical Appendix G — Network Traffic Matrix, Multi-Repo Integration & Production Readiness Checklist](#en-35-appendix-g)

</details>

---

<a id="en-1-overview"></a>
## 1. Overview & Cod3r Modernization Reference

**Postyard Backend** is inspired by the capstone architecture (**Chapter 6: Multi-Container Email Sender with Scalable Workers**) from the classic **Curso de Docker** by **Cod3r** (*Juracy Filho & Leonardo Leitão*, v1.0, 2017).

Asynchronous email dispatch appears deceptively simple in tutorials (`RPUSH`/`BLPOP` + `Pub/Sub`), yet naive implementations silently lose or duplicate customer communications under four production realities:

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

| Microservice | Networks | Key Components | Ecosystem Responsibility |
|---|---|---|---|
| **`services/dispatch-api`** | `edge_net`, `db_net`, `queue_net` | `DispatchMessageService`, `OutboxRelayService`, `DeliveryOutcomeService`, `ReplayDeadLetterService`, `ClusterQueryService`, `MessageController`, `ClusterController`, `SseEventController`, `SseEmitterHub`, `CorrelationIdFilter`, `GlobalExceptionHandler`, `RedisOutcomeStreamConsumer` | Sole owner of PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), HTTP ingestion with `Idempotency-Key`, batch fan-out (`1..100`), Transactional Outbox relay & retention purge, durable Redis Stream outcome consumer, DLQ replay, RFC 9457 errors, Prometheus metrics, OpenAPI 3, and live SSE broadcasting |
| **`services/delivery-worker`** | **`queue_net` ONLY** | `ProcessDispatchJobService`, `OrphanReclaimService`, `RetryPromotionService`, `HeartbeatService`, `RetryPolicy`, `EmailWorkerLoop`, `RedisJobStreamAdapter`, `RedisDeliveryDedupeAdapter`, `RedisOutcomeStreamPublisher`, `RedisHeartbeatAdapter`, `MailpitSmtpTransportAdapter` | Headless horizontally scalable SMTP consumer (`web-application-type: none`, zero DB/Web dependencies), `XREADGROUP`/`XACK`, `XPENDING`/`XCLAIM` orphan recovery, post-SMTP deduplication (`SET EX 300`), real SMTP delivery with deterministic `Message-ID`, Full-Jitter `ZSET` retries, DLQ stream routing, bounded `SIGTERM` drain, and container heartbeats |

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
## 4. Clean Architecture & 5 ArchUnit Rules

Architectural purity is enforced as an **executable build invariant** on every `mvn test` run via **5 ArchUnit rules** across [`CleanArchitectureTest.java`](services/dispatch-api/src/test/java/com/postyard/dispatch/architecture/CleanArchitectureTest.java) and [`WorkerCleanArchitectureTest.java`](services/delivery-worker/src/test/java/com/postyard/worker/architecture/WorkerCleanArchitectureTest.java):

```text
  ┌─────────────────────────────────────────────────────────────────────────┐
  │  infrastructure (REST, SSE, JPA, Flyway, Redis Streams, SMTP, Config)   │
  │  - HTTP controllers, Bean Validation (@Valid), RFC 9457, OpenAPI 3      │
  │  - Implements outbound ports (Repository, Stream, SMTP, Metrics, Tx)    │
  └───────────────────────────────────┬─────────────────────────────────────┘
                                      │ invokes inbound ports / implements outbound ports
  ┌───────────────────────────────────▼─────────────────────────────────────┐
  │  application (port/in, port/out, service)                               │
  │  - Pure Java use-case orchestration, transaction boundaries, metrics    │
  │  - ZERO Spring, JPA, Hibernate, Jackson, or Jakarta Mail imports        │
  └───────────────────────────────────┬─────────────────────────────────────┘
                                      │ operates on
  ┌───────────────────────────────────▼─────────────────────────────────────┐
  │  domain (model, exception)                                              │
  │  - Pure Java 21 domain entities, records, enums, RetryPolicy            │
  │  - 100% unit-testable in milliseconds without containers or frameworks  │
  └─────────────────────────────────────────────────────────────────────────┘
```

| # | Service | ArchUnit Rule | Governance Objective |
|---|---|---|---|
| **1** | `dispatch-api` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Blocks `org.springframework..`, `jakarta.persistence..`, `org.hibernate..`, `tools.jackson..`, `com.fasterxml.jackson..`, `..application..`, and `..infrastructure..` from `..domain..` |
| **2** | `dispatch-api` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Keeps use cases pure Java with zero Spring/JPA/Hibernate/Jackson/adapter coupling |
| **3** | `delivery-worker` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Isolates `DispatchJob`, `DeliveryOutcome`, `ClaimedJobRecord`, and `RetryPolicy` from Spring, Jakarta Mail, and Jackson |
| **4** | `delivery-worker` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Keeps worker orchestration (`ProcessDispatchJobService`, `OrphanReclaimService`, `RetryPromotionService`, `HeartbeatService`) framework-free |
| **5** | `delivery-worker` | `workerMustNotDependOnDatabaseOrWebFrameworks` | Enforces **Database-per-Service** mechanically: forbids `jakarta.persistence..`, `org.hibernate..`, `javax.sql..`, `java.sql..`, `org.postgresql..`, `org.springframework.web..`, and `org.springframework.data.jpa..` anywhere in `com.postyard.worker..` |

---

<a id="en-5-domain-model"></a>
## 5. Domain Model (Aggregates, Records & Value Policies)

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
        +nextAttemptNumber() int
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

    class RealtimeEvent {
        +String eventType
        +UUID messageId
        +String correlationId
        +MessageStatus status
        +String workerId
        +int attemptCount
        +int maxAttempts
        +String lastError
        +Instant nextRetryAt
        +Instant timestamp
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
    Message ..> RealtimeEvent : SSE projection
    OutboxEvent ..> DispatchJob : JSON payload over stream:jobs
    DispatchJob ..> RetryPolicy : Full-Jitter backoff
```

---

<a id="en-6-state-machine"></a>
## 6. Domain State Machine & Monotonic Transitions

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

- **Terminal Lock:** `MessageStatus.SENT.isTerminal()` returns `true`; once `SENT`, `Message.applyDeliveryOutcome` returns `false` on any late `PROCESSING`, `RETRY_SCHEDULED`, or `DEAD_LETTER` redelivery.
- **Attempt Monotonicity:** Events with `outcome.attemptNumber() < this.attemptCount` are ignored, and duplicate `PROCESSING` events for the same `attemptCount` cannot overwrite `RETRY_SCHEDULED`, `DEAD_LETTER`, or `SENT`.

---

<a id="en-7-business-rules"></a>
## 7. Business Rules, Batch Bounds & Audit-Preserving Replay

- **Idempotency Payload Verification:** Reusing an `Idempotency-Key` triggers `Message.matchesIdempotentPayload(recipient, subject, body, simulateFailure)`. Exact matches return `200 OK` + `X-Idempotency-Replayed: true`; any divergence throws `IdempotencyKeyPayloadMismatchException` (`422 Unprocessable Content`).
- **Safe Batch Recipient Expansion:** `CreateBatchRequest` accepts `recipient` up to `255` characters (matching the Angular composer validation) and `count` in `1..100`. `DispatchMessageService.buildBatchRecipient` appends indexed `+1..+100` suffixes while clamping the local-part whenever `recipient.length() + suffix.length() > 255`, preventing `VARCHAR(255)` column truncation errors.
- **Audit-Preserving DLQ Replay:** `Message.replay(correlationId, additionalAttempts, now)` is permitted strictly when `status == DEAD_LETTER` (otherwise `InvalidReplayStateException` -> `409 Conflict` with `currentStatus`). It resets `simulateFailure = false`, clears `lastError`/`workerId`, keeps `attemptCount` monotonic, and raises `maxAttempts = attemptCount + additionalAttempts` so `UNIQUE(message_id, attempt_number)` retains every historical attempt.

---

<a id="en-8-persistence"></a>
## 8. PostgreSQL 17, Flyway V1–V2 & ACID Persistence

PostgreSQL 17 is attached solely to internal `db_net` and managed exclusively by `dispatch-api`:
- **`hibernate.ddl-auto: validate`** + **`spring.jpa.open-in-view: false`** + **UTC JDBC timezone** (`hibernate.jdbc.time_zone: UTC`).
- **HikariCP Pool:** `maximum-pool-size: 10`, `minimum-idle: 2`, `connection-timeout: 5000ms`.
- **Nullable `@Version` & `Persistable<UUID>`:** Unsaved entities use `version = null` and `OutboxEventJpaEntity` implements `Persistable<UUID>` so Hibernate 7.4 executes clean `INSERT`s rather than redundant `SELECT`+`merge` round-trips.
- **Flyway `V1` & `V2`:** `V1__create_postyard_schema.sql` creates `messages`, `delivery_attempts`, `outbox_events`, and the partial unpublished index `idx_outbox_events_unpublished`; `V2__add_outbox_published_index.sql` adds `idx_outbox_events_published` (`WHERE published_at IS NOT NULL`) for index-backed retention purging. Full DDL is in [Technical Appendix A](#en-29-appendix-a).

---

<a id="en-9-outbox"></a>
## 9. Transactional Outbox, SKIP LOCKED & Sliced Retention Purge

- **Zero Dual-Write:** `DispatchMessageService` and `ReplayDeadLetterService` persist `Message` and `OutboxEvent` inside the same PostgreSQL ACID transaction (`TransactionPort`).
- **Multi-Instance Safe Polling:** `OutboxRelayService` polls every `250ms` (`batchSize = 50`) via `SELECT * FROM outbox_events WHERE published_at IS NULL ORDER BY created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED`.
- **Partial-Outage Safety:** Each outbox event is published to Redis and marked `published_at` individually; if Redis fails mid-batch, already-published rows keep their `published_at` commit instead of rolling back and re-emitting duplicates.
- **Bounded 500-Row Retention Purge:** Hourly cleanup deletes published rows older than `24h` in `500`-row slices (`ctid IN (SELECT ctid FROM outbox_events WHERE published_at IS NOT NULL AND published_at < :cutoff ORDER BY published_at ASC LIMIT 500)`), eliminating long table locks.

---

<a id="en-10-redis-streams"></a>
## 10. Redis 7 Streams, Orphan Recovery (XPENDING/XCLAIM) & MAXLEN Trimming

Redis 7 runs with `--appendonly yes --appendfsync everysec` on internal `queue_net`:

| Redis Key | Type | Role & Bounds |
|---|---|---|
| `postyard:stream:jobs` | `STREAM` (group: `delivery-workers`, `MAXLEN ~ 10000`) | Durable at-least-once job delivery (`XADD` by Outbox relay, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` by workers) |
| `postyard:stream:outcomes` | `STREAM` (group: `dispatch-api`, `MAXLEN ~ 10000`) | Durable outcome feedback (`XADD` by workers, `XREADGROUP` / `XPENDING`+`XCLAIM` / post-commit `XACK` by `dispatch-api`) |
| `postyard:stream:dlq` | `STREAM` (`MAXLEN ~ 5000`) | Dead-Letter Stream mirror for exhausted jobs (`attemptNumber >= maxAttempts`) |
| `postyard:queue:retry` | `ZSET` (score = due epoch ms) | Full-Jitter delayed retry queue promoted back into `postyard:stream:jobs` via atomic `ZREM` |
| `postyard:dedupe:{messageId}:{attempt}` | `STRING` (`EX 300`) | Post-SMTP delivery marker preventing duplicate sends after `XCLAIM` while re-emitting `SENT` if a worker crashed before `XACK` |
| `postyard:worker:{hostname}` | `HASH` (`TTL 10s`) | Active container heartbeats (`hostname`, `startedAt`, `lastBeatAt`, `processedCount`) published every `3s` |

Both consumers initialize their Redis consumer groups with `xGroupCreate(..., mkstream=true)` so cold startups on an empty Redis instance succeed deterministically.

---

<a id="en-11-retries-dlq"></a>
## 11. Full-Jitter Exponential Backoff, Atomic ZREM & DLQ Routing

- **Full-Jitter Formula (`RetryPolicy.computeDelay`):** Given `baseDelayMs = 1000` and `maxDelayMs = 30000`, `ceiling = min(maxDelayMs, baseDelayMs * 2^attempt)` and delay is drawn uniformly in `[0, ceiling]`, decorrelating retry storms when an SMTP server recovers.
- **Atomic Promotion (`RedisJobStreamAdapter.promoteDueRetries`):** Every `1s`, scaled workers scan due members (`score <= now`) in `postyard:queue:retry` and execute `ZREM` on each member; only the single worker whose `ZREM` returns `1` re-enqueues the job into `postyard:stream:jobs`, preventing duplicate promotions.
- **Dead-Letter Routing:** Once `attemptNumber >= maxAttempts`, the worker writes the exhausted payload to `postyard:stream:dlq`, publishes `DEAD_LETTER` to `postyard:stream:outcomes`, and `XACK`s the job.

---

<a id="en-12-contracts"></a>
## 12. Bilateral JSON Stream Contracts (Zero Shared JAR)

`dispatch-api` and `delivery-worker` share **zero runtime JARs** (avoiding distributed-monolith coupling). Wire compatibility is enforced bilaterally by `DispatchStreamContractTest` (API side) and `StreamPayloadContractTest` (Worker side). Full JSON schemas for `postyard:stream:jobs` and `postyard:stream:outcomes` are documented in [Technical Appendix B](#en-30-appendix-b).

---

<a id="en-13-sse"></a>
## 13. Real-Time SSE Hub & Worker Heartbeat Telemetry

- **`SseEmitterHub` (`/api/events`):** Broadcasts named SSE events (`CONNECTED`, `HEARTBEAT` every `15s`, `MESSAGE_QUEUED`, `MESSAGE_PROCESSING`, `MESSAGE_RETRY_SCHEDULED`, `MESSAGE_SENT`, `MESSAGE_DEAD_LETTER`, `MESSAGE_REPLAYED`).
- **Concurrency & Memory Safety:** Synchronizes `SseEmitter.send()` per emitter (preventing concurrent keepalive/broadcast servlet corruption), evicts disconnected subscribers immediately, and caps active subscribers at `200` (`503 Service Unavailable` when exceeded).
- **Worker Heartbeats:** Each `delivery-worker` container writes `postyard:worker:{HOSTNAME}` every `3s` with `TTL 10s`; `dispatch-api` reads active hashes via non-blocking `SCAN` (`RedisWorkerRegistryAdapter`) for `GET /api/workers`.

---

<a id="en-14-sequence-idempotency"></a>
## 14. End-to-End Dispatch Sequence, Idempotency & Graceful SIGTERM Drain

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

### Three-Layer Idempotency & Graceful `SIGTERM`
1. **Producer (`dispatch-api`):** `Idempotency-Key` `UNIQUE` constraint + concurrent race recovery (`200 OK` on exact match, `422` on payload mismatch).
2. **Worker (`delivery-worker`):** Post-SMTP Redis marker (`SET EX 300`) written **only after SMTP succeeds** + deterministic SMTP `Message-ID` (`<postyard.{messageId}.attempt-{attempt}@postyard.local>`).
3. **Graceful `SIGTERM` Drain:** Headless worker runs on a non-daemon platform thread (`Thread.ofPlatform().daemon(false)`). On `SIGTERM` (`stop_grace_period: 20s`), `EmailWorkerLoop` stops polling new records, finishes draining its already-claimed micro-batch within `15s`, deletes its heartbeat key, and calls `XGROUP DELCONSUMER` once `pending == 0`.

---

<a id="en-15-failures"></a>
## 15. Failure Scenarios Matrix & Observed Guarantees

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
| **Concurrent `@Version` conflict during state update** | Hibernate throws `ObjectOptimisticLockingFailureException`; HTTP callers get `409 Conflict` and stream consumer leaves record pending for clean retry | **Zero lost updates** |
| **SSE subscriber burst (> 200 clients)** | `SseEmitterHub` rejects excess connections with `503 Service Unavailable` and synchronizes `SseEmitter.send()` per emitter | **Bounded memory & thread-safe SSE** |
| **Scale-down / rolling restart (`SIGTERM`)** | Worker drains already-claimed micro-batch within `15s`, removes heartbeat, and executes `XGROUP DELCONSUMER` when `pending == 0` | **Zero orphan consumer leaks** |

---

<a id="en-16-api"></a>
## 16. Complete REST API & SSE Endpoints Inventory with JSON Examples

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

### Sample JSON Payloads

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

**`GET /api/messages/{id}` (`200 OK`)**
```json
{
  "message": {
    "id": "9c6f8364-53d0-4d34-9c9c-39e2b38c6d12",
    "correlationId": "trace-demo-001",
    "idempotencyKey": "order-2026-0001",
    "recipient": "ops@postyard.dev",
    "subject": "Welcome",
    "body": "Hello from Postyard",
    "simulateFailure": false,
    "status": "SENT",
    "attemptCount": 1,
    "maxAttempts": 3,
    "workerId": "delivery-worker-2",
    "lastError": null,
    "nextRetryAt": null,
    "createdAt": "2026-12-27T18:00:00Z",
    "updatedAt": "2026-12-27T18:00:01Z",
    "sentAt": "2026-12-27T18:00:01Z"
  },
  "attempts": [
    {
      "id": "4e9b65c0-a910-4b88-bc9e-c07a24687d02",
      "attemptNumber": 1,
      "workerId": "delivery-worker-2",
      "correlationId": "trace-demo-001",
      "outcome": "SENT",
      "errorMessage": null,
      "durationMs": 18,
      "createdAt": "2026-12-27T18:00:01Z"
    }
  ]
}
```

**`GET /api/workers` (`200 OK`)**
```json
{
  "workers": [
    {
      "hostname": "delivery-worker-1",
      "startedAt": "2026-12-27T17:58:00Z",
      "lastBeatAt": "2026-12-27T18:00:00Z",
      "processedCount": 12
    }
  ],
  "metrics": {
    "queuedCount": 0,
    "processingCount": 0,
    "retryScheduledCount": 0,
    "sentCount": 31,
    "deadLetterCount": 0,
    "jobsStreamLength": 31,
    "retryQueueSize": 0,
    "dlqStreamLength": 0
  }
}
```

**`GET /api/events` (`text/event-stream`)**
```text
event:CONNECTED
data:{"timestamp":"2026-12-27T18:00:00Z"}

event:MESSAGE_SENT
data:{"eventType":"MESSAGE_SENT","messageId":"9c6f8364-53d0-4d34-9c9c-39e2b38c6d12","correlationId":"trace-demo-001","status":"SENT","workerId":"delivery-worker-2","attemptCount":1,"maxAttempts":3,"lastError":null,"nextRetryAt":null,"timestamp":"2026-12-27T18:00:01Z"}
```

---

<a id="en-17-errors"></a>
## 17. Centralized Error Handling (RFC 9457 ProblemDetail) & Same-Origin Edge

`GlobalExceptionHandler` translates every domain, validation, concurrency, and unexpected exception into sanitized **RFC 9457 `ProblemDetail`** responses (`application/problem+json`) with zero SQL or stacktrace leakage:

| HTTP Status | Type URN | Trigger & Extra Properties |
|---|---|---|
| `400 Bad Request` | `urn:postyard:error:validation-failed` | Bean Validation (`@Valid`) failure — includes `errors` field map |
| `400 Bad Request` | `urn:postyard:error:bad-request` | Malformed JSON, invalid UUID/enum query param, or illegal argument |
| `404 Not Found` | `urn:postyard:error:message-not-found` | Unknown message UUID on `GET /api/messages/{id}` or `POST /replay` |
| `409 Conflict` | `urn:postyard:error:invalid-replay-state` | Replay attempted on non-`DEAD_LETTER` message — includes `currentStatus` |
| `409 Conflict` | `urn:postyard:error:optimistic-lock-conflict` | Concurrent `@Version` collision (`ObjectOptimisticLockingFailureException`) |
| `409 Conflict` | `urn:postyard:error:conflict` | Unhandled unique constraint conflict (`DataIntegrityViolationException`) |
| `422 Unprocessable Content` | `urn:postyard:error:idempotency-key-payload-mismatch` | `Idempotency-Key` reused with a different payload — includes `idempotencyKey` |
| `503 Service Unavailable` | `urn:postyard:error:http-503` | `SseEmitterHub` reached `max-sse-subscribers` (`200`) |
| `500 Internal Server Error` | `urn:postyard:error:internal-error` | Sanitized catch-all; full exception logged server-side with `correlationId` |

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

- **Strict Same-Origin Edge Boundary:** `dispatch-api` intentionally exposes zero wildcard `@CrossOrigin` headers; all browser traffic flows through `postyard-frontend`'s same-origin Nginx edge proxy (`:8088/api/*` -> `dispatch-api:8080/api/*`).

---

<a id="en-18-observability"></a>
## 18. End-to-End Correlation Tracing, Logstash JSON & Prometheus Metrics

- **`CorrelationIdFilter` (`Ordered.HIGHEST_PRECEDENCE`):** Accepts incoming `X-Correlation-ID` (trimmed and capped at 64 chars) or mints a UUID, echoes it in the HTTP response header, binds it to SLF4J MDC (`correlationId`), and propagates it through `outbox_events`, Redis Stream headers, worker MDC logs, `delivery_attempts`, and SMTP `X-Correlation-ID` headers.
- **Structured Console Logging:** Both microservices emit **Logstash JSON** (`logging.structured.format.console: logstash`) so log aggregators correlate HTTP ingress, outbox relay, worker SMTP execution, and outcome persistence via a single `correlationId`.
- **Health Probes & Prometheus Scrape:** `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`, and `/actuator/prometheus` (full counter inventory in [Technical Appendix B](#en-30-appendix-b)).

---

<a id="en-19-structure"></a>
## 19. Repository Structure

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

<a id="en-20-testing"></a>
## 20. Automated Testing Strategy (56 Tests Across 23 Suites)

| Test Layer | `dispatch-api` | `delivery-worker` | What It Proves |
|---|---|---|---|
| **ArchUnit Governance** | `CleanArchitectureTest` (`2` rules) | `WorkerCleanArchitectureTest` (`3` rules) | Clean Architecture boundaries + Database-per-Service isolation |
| **Pure Domain Unit Tests** | `MessageStateMachineTest` | `RetryPolicyTest` | Monotonic transitions, replay audit preservation, Full-Jitter delay bounds |
| **Application & Mockito Tests** | `DispatchServicesTest`, `ClusterQueryServiceTest` | `ProcessDispatchJobServiceTest`, `WorkerMaintenanceServicesTest` | Idempotency (`200`/`422`), concurrent race recovery, partial outbox failure, post-SMTP dedupe + `SENT` re-emission |
| **Bilateral Contract Tests** | `DispatchStreamContractTest` | `StreamPayloadContractTest` | Cross-service JSON wire compatibility without shared runtime JARs |
| **Web, SSE & Infrastructure Tests** | `MessageControllerWebTest` (`@WebMvcTest`), `SseEmitterHubTest`, `OutboxRelaySchedulerTest`, `RedisOutcomeStreamConsumerTest`, `RedisWorkerRegistryAdapterTest`, `MessagePersistenceAdapterTest`, `MicrometerDispatchMetricsAdapterTest` | `EmailWorkerLoopTest`, `RedisJobStreamAdapterTest`, `WorkerMaintenanceSchedulerTest`, `MailpitSmtpTransportAdapterTest` | RFC 9457 errors, SSE thread-safety & 200-cap, `SIGTERM` micro-batch drain, `XGROUP DELCONSUMER`, deterministic SMTP `Message-ID` |
| **Testcontainers Integration** | `DispatchApiIntegrationTest` (**PostgreSQL 17 + Redis 7**) | `DeliveryWorkerIntegrationTest` (**Redis 7**) | Real Flyway `V1`–`V2`, `FOR UPDATE SKIP LOCKED`, `XREADGROUP`/`XPENDING`/`XCLAIM`, atomic `ZREM` retry promotion |

---

<a id="en-21-jacoco"></a>
## 21. JaCoCo Coverage Breakdown by Package & Service

Both Maven builds enforce a hard **`jacoco:check` gate (`LINE >= 80%`)** during `mvn test`:

| Service & Package | Classes | Line Coverage | Instruction Coverage | Branches Covered |
|---|---:|---:|---:|---:|
| **`dispatch-api` — Total (33 tests)** | **60** | **`92.66%` (`858/926`)** | **`91.91%` (`3,818/4,154`)** | **`63.10%` (`118/187`)** |
| `com.postyard.dispatch.application.service` | 5 | `97.6%` (`205/210`) | `97.4%` (`853/876`) | `32/42` |
| `com.postyard.dispatch.infrastructure.persistence` | 6 | `94.9%` (`93/98`) | `94.9%` (`391/412`) | `6/8` |
| `com.postyard.dispatch.domain.model` | 11 | `92.9%` (`157/169`) | `93.1%` (`755/811`) | `26/47` |
| `com.postyard.dispatch.infrastructure.messaging` | 5 | `90.2%` (`166/184`) | `89.2%` (`691/775`) | `34/56` |
| `com.postyard.dispatch.infrastructure.web` + `dto` + `config` | 21 | `91.2%` (`203/225`) | `87.8%` (`942/1,075`) | `18/30` |
| **`delivery-worker` — Total (23 tests)** | **24** | **`88.94%` (`418/470`)** | **`91.28%` (`1,894/2,075`)** | **`63.73%` (`65/102`)** |
| `com.postyard.worker.application.service` | 5 | `100.0%` (`82/82`) | `99.2%` (`351/354`) | `10/12` |
| `com.postyard.worker.infrastructure.smtp` | 2 | `100.0%` (`22/22`) | `100.0%` (`93/93`) | `0/0` |
| `com.postyard.worker.domain.model` | 5 | `90.1%` (`64/71`) | `89.3%` (`341/382`) | `10/18` |
| `com.postyard.worker.infrastructure.messaging` | 6 | `87.8%` (`231/263`) | `91.8%` (`943/1,027`) | `44/68` |

---

<a id="en-22-docker"></a>
## 22. Containerized Environment (3-Network Compose V2, UID 1001 & Trivy CI)

| Hardening Control | `dispatch-api` | `delivery-worker` | Rationale |
|---|---|---|---|
| **Builder & Runtime** | `maven:3.9.12-eclipse-temurin-21-alpine` &rarr; `eclipse-temurin:21-jre-alpine` + `apk upgrade --no-cache` | Same multi-stage Alpine JRE 21 + `apk upgrade --no-cache` | Lean images, `0` `CRITICAL`/`HIGH` Trivy CVEs |
| **Non-Root Identity** | `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`) | `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`) | Uniform numeric identity with `postyard-frontend` |
| **Immutable Root FS** | `read_only: true` + `tmpfs: [/tmp]` | `read_only: true` + `tmpfs: [/tmp]` | Prevents runtime filesystem tampering (`-Djava.io.tmpdir=/tmp`) |
| **Linux Capabilities** | `cap_drop: [ALL]` + `no-new-privileges:true` | `cap_drop: [ALL]` + `no-new-privileges:true` | Least-privilege kernel posture |
| **Resource Ceilings** | `mem_limit: 512m`, `cpus: 1.0`, `-XX:MaxRAMPercentage=75.0` | `mem_limit: 384m`, `cpus: 0.75`, `-XX:MaxRAMPercentage=75.0` | Deterministic container memory ceiling |
| **Network Isolation** | `edge_net`, `db_net` (internal), `queue_net` (internal) | **`queue_net` (internal) ONLY** | Network-enforced Database-per-Service; zero DB/Redis host ports in `compose.yaml` |
| **CI Supply Chain** | All GitHub Actions pinned by immutable commit SHA + `aquasecurity/trivy-action` (`exit-code: 1`, `CRITICAL,HIGH`) | Same matrix job + `scripts/check-loc.sh` (`<= 500 LOC/file`) | Reproducible, tamper-resistant CI pipeline |

---

<a id="en-23-chaos"></a>
## 23. Reproducible SIGKILL Chaos Recovery Proof

Rather than asserting resilience on paper, [`scripts/verify-chaos.sh`](scripts/verify-chaos.sh) runs automatically in GitHub Actions on every push and pull request:

1. Resets Docker Compose cleanly (`docker compose down -v --remove-orphans`) and boots the full stack with `--scale delivery-worker=3` (`WORKER_CLAIM_IDLE_MS=5000`).
2. Polls `GET /api/workers` until all **3 scaled worker replicas** report live Redis heartbeats.
3. Dispatches a **30-email batch** (`POST /api/messages/batch`) and immediately executes **`docker kill` + `docker rm -f`** on one active `delivery-worker` container mid-flight.
4. Polls PostgreSQL (`GET /api/workers`) and Mailpit (`GET /api/v1/messages`) until asserting **`DB SENT = 30/30`**, **`DB DLQ = 0`**, and **`Mailpit = 30/30`** — proving `XPENDING`/`XCLAIM` crash recovery with zero lost and zero duplicate emails.

---

<a id="en-24-stack"></a>
## 24. Complete Technology Stack

| Layer | Technologies |
|---|---|
| **Language & Runtime** | Java 21 LTS · Project Loom Virtual Threads (`spring.threads.virtual.enabled=true`) |
| **Frameworks** | Spring Boot `4.2.1` (Spring WebMVC, Spring Data JPA, Spring Data Redis, Spring Mail, Spring Validation, Spring Boot Actuator) · Hibernate `7.4` · Jackson 3 (`tools.jackson`) |
| **Persistence & Migrations** | PostgreSQL `17` Alpine · Flyway (`V1`–`V2`) · HikariCP |
| **Messaging & SMTP Sink** | Redis `7` Alpine (Streams, Consumer Groups, `ZSET`, AOF) · Mailpit `v1.22` |
| **Observability & Docs** | Logstash Structured JSON Logging · SLF4J MDC · Micrometer + Prometheus · Springdoc OpenAPI 3 |
| **Testing & Governance** | JUnit 5 · Mockito · AssertJ · ArchUnit · Testcontainers (`PostgreSQL 17` + `Redis 7`) · JaCoCo (`>= 80%`) |
| **Containers & CI/CD** | Docker Multi-Stage Alpine · Docker Compose V2 · Trivy OCI Scanner · GitHub Actions (SHA-pinned) |

---

<a id="en-25-getting-started"></a>
## 25. Getting Started & Local Verification

```bash
# 1. Prepare environment defaults
cp .env.example .env

# 2. Start PostgreSQL 17, Redis 7, Mailpit, dispatch-api, and 3 scaled delivery-worker replicas
docker compose up --build --scale delivery-worker=3

# 3. Inspect API, Swagger UI, Prometheus metrics, and Mailpit Inbox
# API:        http://localhost:8080
# Swagger UI: http://localhost:8080/api/swagger-ui.html
# Prometheus: http://localhost:8080/actuator/prometheus
# Mailpit:    http://localhost:8025

# 4. Run full local quality gate (<= 500 LOC/file + 56 tests + 5 ArchUnit rules + Testcontainers + JaCoCo >= 80%)
bash scripts/check-loc.sh
mvn -B -f services/dispatch-api/pom.xml test
mvn -B -f services/delivery-worker/pom.xml test

# 5. Run reproducible 30-email SIGKILL chaos recovery proof
bash scripts/verify-chaos.sh
```

---

<a id="en-26-config"></a>
## 26. Configuration & Environment Variables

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

<a id="en-27-adrs"></a>
## 27. Architecture Decision Records (ADRs) & Deliberate Scope

- [Architecture Specification](docs/ARCHITECTURE.md)
- [Implementation Plan](docs/IMPLEMENTATION_PLAN.md)
- [ADR-001: Docker 3-Network Segmentation & Production Container Hardening](docs/adr/ADR-001-docker-network-segmentation.md)
- [ADR-002: Independent Microservices Boundary & Enforced Clean Architecture](docs/adr/ADR-002-microservices-boundary-and-clean-architecture.md)
- [ADR-003: Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter Backoff & Idempotent Delivery](docs/adr/ADR-003-redis-queue-retry-backoff-dlq.md)

**Deliberate Scope (Anti-Overengineering):** Postyard intentionally avoids Kafka, Kubernetes, Helm, Istio, Keycloak, or shared runtime JARs. Two focused microservices over PostgreSQL 17 and Redis 7 Streams eliminate dual-writes, worker crash loss, duplicate sends, and stale telemetry while preserving a fast, lean operational footprint.

---

<a id="en-28-runbooks"></a>
## 28. Operational SRE Runbooks & Production Hardening Audits

### SRE Incident Runbooks
- **Worker Crash / Rising PEL Backlog (`jobsStreamLength` or `processingCount` elevated):**
  1. Check `GET /api/workers` to verify active replicas and `lastBeatAt` freshness (`TTL 10s`).
  2. Inspect pending stream entries via `docker compose exec queue redis-cli XPENDING postyard:stream:jobs delivery-workers`.
  3. Surviving replicas automatically reclaim entries idle `>= WORKER_CLAIM_IDLE_MS` (`30s`); scale horizontally with `docker compose up -d --scale delivery-worker=3` if all replicas were stopped.
- **Dead-Letter Queue Spike (`deadLetterCount > 0`):**
  1. Query `GET /api/messages?status=DEAD_LETTER` and inspect `GET /api/messages/{id}` for `attempts[].errorMessage` and `correlationId`.
  2. Verify Mailpit/SMTP health (`http://localhost:8025/readyz`) and filter JSON container logs by `correlationId`.
  3. Trigger `POST /api/messages/{id}/replay` once the downstream SMTP issue is resolved.
- **Outbox Growth During Redis Outage:**
  1. Verify Redis AOF health via `docker compose exec queue redis-cli ping`.
  2. Once Redis recovers, `OutboxRelayService` drains unpublished rows automatically every `250ms` in `FOR UPDATE SKIP LOCKED` batches of `50` with zero manual intervention.

### Production Hardening Audits Completed
- **PR #3 (Production Hardening & Coverage):** Post-SMTP dedupe marker with `SENT` re-emission on reclaim, concurrent `Idempotency-Key` race recovery to `200 OK`, bounded Redis `MAXLEN ~` trimming, outbox retention purge, thread-safe `SseEmitterHub` + 200-subscriber cap, `@Version` -> `409 Conflict`, and enforced `>= 80%` JaCoCo gates.
- **PR #4 (Edge-Case Refinements):** `422 Unprocessable Content` on `Idempotency-Key` payload mismatch, Flyway `V2` partial index + bounded `500`-row outbox purge slices, bounded `SIGTERM` micro-batch drain, and PEL-safe `XGROUP DELCONSUMER` pruning.
- **PR #5 (Cross-Repo Parity):** `255`-char batch recipient alignment with `postyard-frontend` + safe local-part clamping, `nextRetryAt` in `RealtimeEvent` SSE payloads, numeric `UID/GID 1001:1001` across all containers, and SHA-pinned GitHub Actions.

---

<a id="en-29-appendix-a"></a>
## 29. Technical Appendix A — Relational DDL (V1–V2), Indexes & End-to-End cURL Walkthrough

### Relational Schema DDL (`V1` + `V2`)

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

### End-to-End cURL Walkthrough

```bash
# 1. Dispatch a single email with Idempotency-Key and X-Correlation-ID (202 Accepted)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -H "X-Correlation-ID: trace-demo-001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 2. Replay the exact same key (200 OK + X-Idempotency-Replayed: true)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 3. Reuse the same key with a different payload (422 Unprocessable Content ProblemDetail)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -d '{"recipient":"other@postyard.dev","subject":"Changed","body":"Different","simulateFailure":false}'

# 4. Dispatch a 30-email batch across 3 scaled delivery-worker containers
curl -sS -X POST http://localhost:8080/api/messages/batch \
  -H "Content-Type: application/json" \
  -d '{"recipient":"load@postyard.dev","subject":"Scale Test","body":"Fan-out check","count":30,"simulateFailure":false}'

# 5. Simulate SMTP failure -> Full-Jitter retries -> DEAD_LETTER -> manual Replay
MSG_ID=$(curl -sS -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -d '{"recipient":"dlq@postyard.dev","subject":"Retry Probe","body":"Force DLQ","simulateFailure":true}' | jq -r '.id')
# After retries exhaust into DEAD_LETTER:
curl -sS "http://localhost:8080/api/messages/${MSG_ID}"
curl -i -X POST "http://localhost:8080/api/messages/${MSG_ID}/replay"

# 6. Inspect active worker heartbeats, queue metrics, and real-time SSE stream
curl -sS http://localhost:8080/api/workers
curl -N http://localhost:8080/api/events
```

---

<a id="en-30-appendix-b"></a>
## 30. Technical Appendix B — Bilateral Stream Contracts, Prometheus Counters, 23-Suite Test Matrix, JVM Tuning & Author

### Bilateral Redis Stream Payloads

**`postyard:stream:jobs` (`DispatchJobPayload` <-> `DispatchJob`)**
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

**`postyard:stream:outcomes` (`DeliveryOutcome` <-> `DeliveryOutcomeEvent`)**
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

### Custom Prometheus Counters (`/actuator/prometheus`)
- `postyard_messages_dispatched_total` — messages accepted and persisted into `outbox_events`
- `postyard_messages_deduplicated_total` — duplicate HTTP dispatches absorbed by `Idempotency-Key`
- `postyard_outbox_relayed_total` — outbox records published to `postyard:stream:jobs`
- `postyard_messages_replayed_total` — dead-letter messages replayed into the outbox
- `postyard_delivery_outcomes_total{outcome="PROCESSING|SENT|RETRY_SCHEDULED|DEAD_LETTER"}` — worker outcomes persisted by `dispatch-api`

### Container JVM Tuning
Both `services/dispatch-api/Dockerfile` and `services/delivery-worker/Dockerfile` launch with:
```text
java -XX:MaxRAMPercentage=75.0 -Djava.io.tmpdir=/tmp -jar /app/app.jar
```
Paired with `read_only: true`, `tmpfs: [/tmp]`, `mem_limit: 512m` (`dispatch-api`) / `384m` (`delivery-worker`), and `spring.threads.virtual.enabled: true`.

### Roadmap & Author
- [x] Independent `dispatch-api` & `delivery-worker` microservices with ArchUnit (`5` rules), Flyway `V1`–`V2`, Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Full-Jitter retries, and Mailpit SMTP.
- [x] Reproducible `SIGKILL` chaos recovery proof (`30/30`), `>= 80%` JaCoCo gates, SHA-pinned Trivy CI, and companion Angular 22 frontend (`postyard-frontend`).
- [ ] Optional OpenTelemetry OTLP trace export alongside `X-Correlation-ID` for multi-hop Jaeger visualization.
- [ ] Bulk DLQ replay endpoint with rate-limited batch throttling.

**Author:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. All Rights Reserved.

---

<a id="en-31-appendix-c"></a>
## 31. Technical Appendix C — Hardened Dockerfiles (`UID 1001`) & 3-Network `compose.yaml` Blueprint

### `services/dispatch-api/Dockerfile` & `services/delivery-worker/Dockerfile`
Both microservices use identical multi-stage Alpine JRE 21 hardening with patched OS packages (`apk upgrade --no-cache`) and numeric non-root identity `1001:1001` (`/sbin/nologin`, `-H`):

```dockerfile
# services/dispatch-api/Dockerfile (delivery-worker mirrors without EXPOSE 8080)
FROM maven:3.9.12-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN apk upgrade --no-cache \
    && addgroup -g 1001 -S postyard \
    && adduser -u 1001 -S -G postyard -H -s /sbin/nologin postyard
COPY --from=builder --chown=1001:1001 /workspace/target/dispatch-api-*.jar /app/app.jar

USER 1001:1001
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.io.tmpdir=/tmp", "-jar", "/app/app.jar"]
```

### Hardened 3-Network `compose.yaml` Security Excerpt

```yaml
networks:
  edge_net:
    name: postyard_edge_net
    driver: bridge
  db_net:
    driver: bridge
    internal: true
  queue_net:
    driver: bridge
    internal: true

services:
  dispatch-api:
    read_only: true
    tmpfs: [/tmp]
    cap_drop: [ALL]
    security_opt: [no-new-privileges:true]
    mem_limit: 512m
    cpus: 1.0
    networks: [edge_net, db_net, queue_net]

  delivery-worker:
    stop_grace_period: 20s
    read_only: true
    tmpfs: [/tmp]
    cap_drop: [ALL]
    security_opt: [no-new-privileges:true]
    mem_limit: 384m
    cpus: 0.75
    networks: [queue_net] # Strictly isolated from db_net and edge_net
```

---

<a id="en-32-appendix-d"></a>
## 32. Technical Appendix D — Complete 23-Suite Test Catalog & `SIGKILL` Chaos Verification Blueprint

### Complete 23-Suite Catalog (`56` Surefire Tests)

| # | Service | Test Suite | Layer | Key Invariants Verified |
|---:|---|---|---|---|
| 1 | `dispatch-api` | `CleanArchitectureTest` | ArchUnit | `domain` and `application` zero-framework dependency rules (`2` rules) |
| 2 | `dispatch-api` | `MessageStateMachineTest` | Domain Unit | Monotonic transitions, terminal `SENT` immutability, audit-preserving replay |
| 3 | `dispatch-api` | `DispatchServicesTest` | Application + Mockito | Single & batch dispatch, `Idempotency-Key` `200`/`422`, concurrent race recovery, partial outbox failure, sliced `500`-row purge, bounded 255-char batch recipient |
| 4 | `dispatch-api` | `ClusterQueryServiceTest` | Application + Mockito | Aggregation of PostgreSQL status counts, Redis stream lengths, and active worker heartbeats |
| 5 | `dispatch-api` | `DispatchStreamContractTest` | Contract | Bilateral JSON serialization/deserialization of `DispatchJobPayload` & `DeliveryOutcomeEvent` |
| 6 | `dispatch-api` | `MessageControllerWebTest` | `@WebMvcTest` | `POST /api/messages`, `/batch`, `GET`, `/replay`, `/workers`, `X-Correlation-ID`, RFC 9457 (`400`, `404`, `409`, `422`) |
| 7 | `dispatch-api` | `SseEmitterHubTest` | Web Unit | `CONNECTED` handshake, `MESSAGE_*` broadcast, `HEARTBEAT` keepalive, 200-subscriber cap (`503`) |
| 8 | `dispatch-api` | `OutboxRelaySchedulerTest` | Infra + Mockito | Scheduled relay loop and hourly outbox retention purge delegation |
| 9 | `dispatch-api` | `RedisOutcomeStreamConsumerTest` | Infra + Mockito | `XREADGROUP`, `XPENDING`/`XCLAIM`, post-commit `XACK`, malformed payload skip, PEL-safe `XGROUP DELCONSUMER` |
| 10 | `dispatch-api` | `RedisWorkerRegistryAdapterTest` | Infra + Mockito | Non-blocking Redis `SCAN`, heartbeat hash parsing, malformed entry resilience, stream/ZSET stats |
| 11 | `dispatch-api` | `MessagePersistenceAdapterTest` | Infra + Mockito | JPA mapping, `DuplicateIdempotencyKeyException` translation, `saveDeliveryAttemptIfAbsent` |
| 12 | `dispatch-api` | `MicrometerDispatchMetricsAdapterTest` | Infra + Mockito | Registration and increments of all `5` custom Micrometer/Prometheus counters |
| 13 | `dispatch-api` | `DispatchApiIntegrationTest` | **Testcontainers** | Live **PostgreSQL 17 + Redis 7**: Flyway `V1`–`V2`, ACID outbox `SKIP LOCKED`, `XADD`, durable outcome consumption |
| 14 | `delivery-worker` | `WorkerCleanArchitectureTest` | ArchUnit | `domain`/`application` purity + Database-per-Service zero JPA/JDBC/Web enforcement (`3` rules) |
| 15 | `delivery-worker` | `RetryPolicyTest` | Domain Unit | Full-Jitter `[0, min(cap, base * 2^attempt)]` bounds and `canRetry` boundary |
| 16 | `delivery-worker` | `ProcessDispatchJobServiceTest` | Application + Mockito | Post-SMTP dedupe hit (`SENT` re-emission without duplicate SMTP), retry scheduling, DLQ exhaustion |
| 17 | `delivery-worker` | `WorkerMaintenanceServicesTest` | Application + Mockito | Orphan reclaim dispatch, due retry promotion, and heartbeat lifecycle |
| 18 | `delivery-worker` | `StreamPayloadContractTest` | Contract | Bilateral JSON wire compatibility with `dispatch-api` stream payloads |
| 19 | `delivery-worker` | `EmailWorkerLoopTest` | Infra + Mockito | Non-daemon platform loop, bounded `SIGTERM` micro-batch drain, idle `XGROUP DELCONSUMER` |
| 20 | `delivery-worker` | `RedisJobStreamAdapterTest` | Infra + Mockito | `XREADGROUP`, `XPENDING`/`XCLAIM`, atomic `ZREM` promotion, `MAXLEN ~` trimming, malformed record ack, `DELCONSUMER` |
| 21 | `delivery-worker` | `WorkerMaintenanceSchedulerTest` | Infra + Mockito | Scheduled orphan reclaim, retry promoter, and heartbeat ticks |
| 22 | `delivery-worker` | `MailpitSmtpTransportAdapterTest` | Infra + Mockito | Deterministic `Message-ID` override, `X-Correlation-ID` / `X-Postyard-*` headers, `MailException` wrapping |
| 23 | `delivery-worker` | `DeliveryWorkerIntegrationTest` | **Testcontainers** | Live **Redis 7**: consumer group bootstrap (`MKSTREAM`), `XPENDING`/`XCLAIM` orphan reclaim, atomic `ZREM` retry promotion |

### Chaos Proof Execution Flow (`scripts/verify-chaos.sh`)
```bash
# Boots --scale delivery-worker=3 (WORKER_CLAIM_IDLE_MS=5000), dispatches 30 emails,
# kills one active worker mid-flight (docker kill + docker rm -f), and asserts:
#   DB SENT == 30/30  &&  DB DLQ == 0  &&  Mailpit inbox == 30/30
bash scripts/verify-chaos.sh
```

---

<a id="en-33-appendix-e"></a>
## 33. Technical Appendix E — SHA-Pinned CI/CD Pipeline, LOC Hygiene Gate & PromQL Alert Rules

### CI/CD Pipeline Stages (`.github/workflows/ci.yml`)
1. **`hygiene-gate`:** Runs `bash scripts/check-loc.sh` enforcing `<= 500` lines per file across `services/`, `scripts/`, `.github/`, `docs/`, `compose.yaml`, and `compose.override.yaml`.
2. **`verify-dispatch-api` & `verify-delivery-worker` (parallel):** Java 21 Temurin + Maven cache, running all `56` Surefire tests, `5` ArchUnit rules, Testcontainers (`PostgreSQL 17` + `Redis 7`), and enforced `jacoco:check` (`>= 80%`), uploading JaCoCo HTML/CSV artifacts.
3. **`container-security` (matrix):** Builds both Alpine JRE 21 OCI images (`UID/GID 1001:1001`) and executes `aquasecurity/trivy-action` pinned by commit SHA (`exit-code: 1`, `severity: CRITICAL,HIGH`).
4. **`chaos-proof`:** Executes `bash scripts/verify-chaos.sh` on the live 3-worker Docker Compose stack (`30/30` Mailpit zero-loss verification).

### Recommended PromQL Alert Rules (`/actuator/prometheus`)

```yaml
groups:
  - name: postyard-backend-alerts
    rules:
      - alert: PostyardDeadLetterSpike
        expr: increase(postyard_delivery_outcomes_total{outcome="DEAD_LETTER"}[5m]) > 0
        for: 1m
        labels:
          severity: warning
        annotations:
          summary: "Dead-letter email deliveries detected in Postyard"

      - alert: PostyardOutboxRelayStalled
        expr: increase(postyard_messages_dispatched_total[5m]) > 0 and increase(postyard_outbox_relayed_total[5m]) == 0
        for: 2m
        labels:
          severity: critical
        annotations:
          summary: "Messages accepted in PostgreSQL are not relaying to Redis Stream"

      - alert: PostyardHighRetryRate
        expr: |
          sum(rate(postyard_delivery_outcomes_total{outcome="RETRY_SCHEDULED"}[5m]))
          /
          clamp_min(sum(rate(postyard_delivery_outcomes_total[5m])), 0.001) > 0.25
        for: 3m
        labels:
          severity: warning
        annotations:
          summary: "Over 25% of email delivery attempts are entering Full-Jitter retry"
```

---

<a id="en-34-appendix-f"></a>
## 34. Technical Appendix F — Core Invariants Source Blueprints (Outbox, Full-Jitter, Post-SMTP Dedupe & Monotonicity)

### 1. Partial-Outage Safe Outbox Relay (`OutboxRelayService.java`)
```java
@Override
public int relayPending(int batchSize) {
    int safeBatchSize = Math.max(1, batchSize);
    int relayed = transactionPort.executeInTransaction(() -> {
        List<OutboxEvent> batch = outboxRepository.claimUnpublishedBatch(safeBatchSize);
        int publishedCount = 0;
        for (OutboxEvent event : batch) {
            try {
                jobStreamPublisher.publish(event);
                outboxRepository.markPublished(event.id(), clock.instant());
                publishedCount++;
            } catch (RuntimeException ex) {
                if (publishedCount == 0) {
                    throw ex;
                }
                // Commit events already pushed to Redis while leaving the failing row unpublished for retry.
                break;
            }
        }
        return publishedCount;
    });
    if (relayed > 0) {
        metrics.recordOutboxRelayed(relayed);
    }
    return relayed;
}
```

### 2. Full-Jitter Exponential Backoff (`RetryPolicy.java`)
```java
// Full-Jitter backoff random(0, min(cap, base * 2^(attempt - 1))) prevents synchronized retry storms.
public Duration computeDelay(int attemptNumber) {
    if (attemptNumber < 1) {
        throw new IllegalArgumentException("attemptNumber must be >= 1");
    }
    int exponent = Math.min(20, attemptNumber - 1);
    long multiplier = 1L << exponent;
    long exponential = baseDelayMs > Long.MAX_VALUE / multiplier ? maxDelayMs : baseDelayMs * multiplier;
    long ceiling = Math.min(maxDelayMs, exponential);
    double factor = Math.max(0.0, Math.min(1.0, randomUnit.getAsDouble()));
    long delayMs = Math.max(1L, Math.round(factor * ceiling));
    return Duration.ofMillis(delayMs);
}
```

### 3. Post-SMTP Deduplication & `SENT` Re-Emission (`ProcessDispatchJobService.java`)
```java
// If a previous worker crashed after SMTP succeeded but before XACK, skip duplicate send and re-emit SENT.
if (dedupePort.isAlreadySent(job.messageId(), job.attemptNumber())) {
    outcomePublisher.publish(DeliveryOutcome.sent(job, workerId, 0L, clock.instant()));
    jobStreamPort.acknowledge(record.streamRecordId());
    return;
}

outcomePublisher.publish(DeliveryOutcome.processing(job, workerId, clock.instant()));
emailTransport.send(job);
dedupePort.markSent(job.messageId(), job.attemptNumber());
outcomePublisher.publish(DeliveryOutcome.sent(job, workerId, durationMs, clock.instant()));
statsTracker.incrementProcessed();
jobStreamPort.acknowledge(record.streamRecordId());
```

### 4. Monotonic State Guard (`Message.java`)
```java
// Monotonic transition guard: terminal SENT and older attempts never regress state under at-least-once delivery.
public boolean applyDeliveryOutcome(DeliveryOutcomeEvent outcome, Instant now) {
    if (this.status.isTerminal()) {
        return false;
    }
    if (outcome.attemptNumber() < this.attemptCount) {
        return false;
    }
    if (outcome.attemptNumber() == this.attemptCount
            && outcome.outcomeType() == DeliveryOutcomeType.PROCESSING
            && this.status != MessageStatus.QUEUED
            && this.status != MessageStatus.RETRY_SCHEDULED) {
        return false;
    }
    ...
}
```

---

<a id="en-35-appendix-g"></a>
## 35. Technical Appendix G — Network Traffic Matrix, Multi-Repo Integration & Production Readiness Checklist

### 3-Network Least-Privilege Traffic Matrix

| Source Container | Destination Container | Network | Port / Protocol | Allowed? |
|---|---|---|---|---|
| `postyard-frontend` (Nginx) | `dispatch-api` | `edge_net` (`postyard_edge_net`) | `8080/tcp` (HTTP/1.1 + SSE) | **Yes** |
| `dispatch-api` | `db` (PostgreSQL 17) | `db_net` (`internal: true`) | `5432/tcp` (JDBC) | **Yes** |
| `dispatch-api` | `queue` (Redis 7) | `queue_net` (`internal: true`) | `6379/tcp` (Streams + Hash) | **Yes** |
| `delivery-worker` (`1..N`) | `queue` (Redis 7) | `queue_net` (`internal: true`) | `6379/tcp` (Streams + ZSET) | **Yes** |
| `delivery-worker` (`1..N`) | `mailpit` | `queue_net` (`internal: true`) | `1025/tcp` (SMTP) | **Yes** |
| `delivery-worker` (`1..N`) | `db` (PostgreSQL 17) | *None (isolated)* | `5432/tcp` | **Blocked by Docker** |
| `postyard-frontend` (Nginx) | `db` / `queue` | *None (isolated)* | `5432` / `6379` | **Blocked by Docker** |
| Host Browser | `mailpit` | `edge_net` | `8025/tcp` (Web Inbox UI) | **Yes** |

### Production Readiness & Cross-Repo Parity Checklist
- [x] **Architecture & Hygiene:** 2 independent microservices (`dispatch-api` + `delivery-worker`), 5 ArchUnit rules, `<= 500 LOC/file` CI gate, zero shared runtime JARs, 100% English source code.
- [x] **Data & Messaging Durability:** Flyway `V1`–`V2`, `ddl-auto: validate`, `open-in-view: false`, Transactional Outbox (`FOR UPDATE SKIP LOCKED`), bounded 500-row retention purge, Redis 7 AOF Streams (`MAXLEN ~`, `XPENDING`/`XCLAIM`, post-commit `XACK`).
- [x] **Idempotency & Resilience:** `Idempotency-Key` (`202`/`200`/`422`), post-SMTP dedupe marker (`EX 300`) + deterministic SMTP `Message-ID`, Full-Jitter `ZSET` retries, atomic `ZREM` promotion, bounded `SIGTERM` drain, PEL-safe `XGROUP DELCONSUMER`, and `30/30` `SIGKILL` chaos proof.
- [x] **Security & Companion Alignment:** Non-root `UID/GID 1001:1001`, `read_only: true`, `cap_drop: [ALL]`, `no-new-privileges:true`, SHA-pinned GitHub Actions, Trivy `0` `CRITICAL`/`HIGH`, same-origin edge boundary, and 100% wire-level contract parity with **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** (`scripts/verify-e2e.sh`).

---

<a name="-português"></a>
# 🇧🇷 Português

## Resumo Executivo de Engenharia

| Área | Implementação no Postyard Backend |
|---|---|
| **Estilo Arquitetural** | **2 Microserviços Independentes** (`services/dispatch-api` + `services/delivery-worker`) com `pom.xml` próprio, `Dockerfile` multi-stage próprio, zero JAR compartilhado em runtime e isolamento estrito **Database-per-Service** |
| **Governança Clean Architecture** | Inversão de dependência estrita `domain` &larr; `application` &larr; `infrastructure` imposta em tempo de build por **5 regras ArchUnit** (`CleanArchitectureTest` + `WorkerCleanArchitectureTest`), garantindo zero dependências de Spring/JPA/Web em `domain`/`application` e zero dependências de banco/web no `delivery-worker` |
| **Runtime & Plataforma** | **Java 21 LTS** com **Virtual Threads (Project Loom)** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.1** (Spring Framework 7, Hibernate 7.4, Jackson 3 `tools.jackson.*`) |
| **Persistência Relacional** | **PostgreSQL 17 Alpine** pertencente exclusivamente ao `dispatch-api` + **Flyway (`V1`–`V2`)**, `hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false`, timezone JDBC em UTC, lock otimista `@Version` e `UNIQUE(message_id, attempt_number)` |
| **Transactional Outbox** | Persistência atômica de `messages` + `outbox_events` na mesma transação ACID; polling multi-instância via `LIMIT :batchSize FOR UPDATE SKIP LOCKED`, índice parcial em `published_at IS NULL`, commit por item em queda parcial do Redis e expurgo fatiado de `500` linhas (`V2`) |
| **Mensageria Durável (Streams)** | **Redis 7 Alpine (AOF)** Streams (`postyard:stream:jobs`, `postyard:stream:outcomes`, `postyard:stream:dlq`) com `XREADGROUP`, `XACK` pós-commit, resgate de órfãos `XPENDING`/`XCLAIM` (`30s` padrão) e corte aproximado `MAXLEN ~` |
| **Retries, Backoff & DLQ** | **Full-Jitter Exponential Backoff** (`random(0, min(30s, 1s * 2^attempt))`) agendado em Redis `ZSET` (`postyard:queue:retry`), promoção atômica via `ZREM` entre workers escalados, roteamento DLQ e replay em 1 clique (`POST /api/messages/{id}/replay`) |
| **Idempotência Ponta a Ponta** | Produtor: `Idempotency-Key` (`UNIQUE` + recuperação de corrida concorrente para `200 OK` + `X-Idempotency-Replayed: true`, `422 Unprocessable Content` se o payload divergir). Worker: marker pós-SMTP (`SET EX 300`) com reemissão de `SENT` + `Message-ID` SMTP determinístico. Dono do estado: máquina monotônica + `@Version` |
| **Shutdown Gracioso (`SIGTERM`)** | Worker headless (`web-application-type: none`) executa `EmailWorkerLoop` em platform thread não-daemon; no `SIGTERM`, para de ler novos registros, drena o micro-batch já reivindicado dentro de `15s`, remove o heartbeat e executa `XGROUP DELCONSUMER` quando `pending == 0` |
| **Telemetria em Tempo Real (SSE)** | Eventos nomeados **Server-Sent Events** (`GET /api/events` — `CONNECTED`, `HEARTBEAT`, `MESSAGE_*`) via `SseEmitterHub` thread-safe (lock por emitter, limite de 200 assinantes -> `503`), além de heartbeats vivos (`postyard:worker:{hostname}`, `TTL 10s`) |
| **Contratos JSON Bilaterais** | Zero JARs compartilhados em runtime; contratos `DispatchJobPayload`/`DispatchJob` e `DeliveryOutcome`/`DeliveryOutcomeEvent` validados bilateralmente por `DispatchStreamContractTest` e `StreamPayloadContractTest` |
| **Erros & Borda Same-Origin** | `GlobalExceptionHandler` centralizado retornando **RFC 9457 `ProblemDetail`** sanitizado (`400`, `404`, `409`, `422`, `503`, `500`) com `correlationId` e zero vazamento de SQL/stacktrace; zero `@CrossOrigin` curinga |
| **Rastreamento & Observabilidade** | Propagação ponta a ponta de **`X-Correlation-ID`** (HTTP &rarr; Outbox &rarr; Redis Streams &rarr; cabeçalhos SMTP &rarr; MDC), logs **Logstash JSON**, **OpenAPI 3** (`/api/docs`, `/api/swagger-ui.html`), sondas Actuator e **5 contadores Micrometer/Prometheus** (`/actuator/prometheus`) |
| **Entrega SMTP Real** | `MailpitSmtpTransportAdapter` (`JavaMailSender` sobrescrevendo `MimeMessage.updateMessageID()` para `<postyard.{messageId}.attempt-{attempt}@postyard.local>`) capturado no **Mailpit** (`:1025` SMTP / `:8025` Web UI) |
| **Hardening Docker (3 Redes)** | 3 redes explícitas (`edge_net`, `db_net` interna, `queue_net` interna), zero portas de DB/Redis no `compose.yaml` base, imagens Alpine JRE 21 **non-root `UID/GID 1001:1001`**, `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `no-new-privileges:true` e `mem_limit`/`cpus` |
| **Testes Automatizados** | **56 testes Surefire** em **23 suítes** (`33` `dispatch-api` + `23` `delivery-worker`, `0` falhas, `0` erros) cobrindo Unitários, Mockito, ArchUnit (`5` regras), Contrato Bilateral, `@WebMvcTest` e **Testcontainers** (`PostgreSQL 17` + `Redis 7`) |
| **Cobertura JaCoCo (Gate &ge; 80%)** | **`dispatch-api`:** **`92.66%` linhas (`858/926`) · `91.91%` instr (`3.818/4.154`) · `63.10%` branch (`118/187`)** — **`delivery-worker`:** **`88.94%` linhas (`418/470`) · `91.28%` instr (`1.894/2.075`) · `63.73%` branch (`65/102`)** |
| **CI/CD, Higiene & Prova de Caos** | `.github/workflows/ci.yml` com Actions pinadas por SHA: gate `<= 500 LOC/arquivo` (`scripts/check-loc.sh`), Maven + ArchUnit + Testcontainers + JaCoCo, **Trivy OCI** (`0` `CRITICAL`/`HIGH`) e **prova automatizada de recuperação `SIGKILL` com 30 e-mails** (`scripts/verify-chaos.sh`) |

---

## Índice Geral de Conteúdos

<details open>
<summary><b>Clique para expandir / recolher o índice completo (35 seções)</b></summary>

### Parte I: Origem, Arquitetura, Domínio e Invariantes
- [1. Visão Geral & Referência de Modernização (Cod3r)](#pt-1-overview)
- [2. Fronteiras dos Microserviços & Capacidades Principais](#pt-2-capabilities)
- [3. Arquitetura Geral do Sistema (3 Redes Docker Isoladas)](#pt-3-architecture)
- [4. Clean Architecture e 5 Regras ArchUnit](#pt-4-clean-architecture)
- [5. Modelo de Domínio (Agregados, Records & Políticas)](#pt-5-domain-model)
- [6. Máquina de Estados do Domínio e Transições Monotônicas](#pt-6-state-machine)
- [7. Regras de Negócio, Limites de Lote & Replay com Auditoria](#pt-7-business-rules)

### Parte II: Persistência, Outbox, Redis Streams, Idempotência e SSE
- [8. PostgreSQL 17, Flyway V1–V2 e Persistência ACID](#pt-8-persistence)
- [9. Transactional Outbox, SKIP LOCKED e Expurgo Fatiado](#pt-9-outbox)
- [10. Redis 7 Streams, Resgate de Órfãos (XPENDING/XCLAIM) e MAXLEN](#pt-10-redis-streams)
- [11. Backoff Exponencial Full-Jitter, ZREM Atômico e Roteamento DLQ](#pt-11-retries-dlq)
- [12. Contratos JSON Bilaterais em Streams (Zero JAR Compartilhado)](#pt-12-contracts)
- [13. Hub SSE em Tempo Real e Telemetria de Heartbeats](#pt-13-sse)
- [14. Sequência Ponta a Ponta, Idempotência e Drain Gracioso SIGTERM](#pt-14-sequence-idempotency)

### Parte III: Matriz de Falhas, API REST, Contrato de Erros, Observabilidade e Testes
- [15. Matriz de Cenários de Falha e Garantias Observadas](#pt-15-failures)
- [16. Inventário Completo de Endpoints REST & SSE com Exemplos JSON](#pt-16-api)
- [17. Tratamento Centralizado de Erros (RFC 9457 ProblemDetail) & Borda Same-Origin](#pt-17-errors)
- [18. Rastreamento por Correlation ID, Logstash JSON e Métricas Prometheus](#pt-18-observability)
- [19. Estrutura do Repositório](#pt-19-structure)
- [20. Estratégia de Testes Automatizados (56 Testes em 23 Suítes)](#pt-20-testing)
- [21. Detalhamento da Cobertura JaCoCo por Pacote e Serviço](#pt-21-jacoco)

### Parte IV: Containers, Engenharia do Caos, Operações, ADRs e Apêndices Técnicos
- [22. Ambiente Containerizado (Compose 3 Redes, UID 1001 & Trivy CI)](#pt-22-docker)
- [23. Prova Reproduzível de Recuperação de Caos (SIGKILL)](#pt-23-chaos)
- [24. Pilha Tecnológica Completa](#pt-24-stack)
- [25. Instruções de Execução e Verificação Local](#pt-25-getting-started)
- [26. Configurações e Variáveis de Ambiente](#pt-26-config)
- [27. Architecture Decision Records (ADRs) e Escopo Deliberado](#pt-27-adrs)
- [28. Cadernos Operacionais (SRE Runbooks) e Auditorias de Hardening](#pt-28-runbooks)
- [29. Apêndice Técnico A — DDL Relacional (V1–V2), Índices e Fluxo cURL Ponta a Ponta](#pt-29-appendix-a)
- [30. Apêndice Técnico B — Contratos Stream JSON, Contadores Prometheus, Matriz de 23 Suítes, Tuning JVM e Autor](#pt-30-appendix-b)
- [31. Apêndice Técnico C — Blueprints de Dockerfiles (`UID 1001`) e `compose.yaml` em 3 Redes](#pt-31-appendix-c)
- [32. Apêndice Técnico D — Catálogo Completo das 23 Suítes de Teste e Prova de Caos `SIGKILL`](#pt-32-appendix-d)
- [33. Apêndice Técnico E — Pipeline CI/CD Pinado por SHA, Gate de LOC e Regras de Alerta PromQL](#pt-33-appendix-e)
- [34. Apêndice Técnico F — Blueprints de Código das Invariantes Centrais (Outbox, Full-Jitter, Dedupe Pós-SMTP & Monotonicidade)](#pt-34-appendix-f)
- [35. Apêndice Técnico G — Matriz de Tráfego de Rede, Integração Multi-Repo & Checklist de Prontidão](#pt-35-appendix-g)

</details>

---

<a id="pt-1-overview"></a>
## 1. Visão Geral & Referência de Modernização (Cod3r)

O **Postyard Backend** é inspirado na arquitetura do projeto integrador (**Capítulo 6: Envio de E-mails Multi-Container com Workers Escaláveis**) do clássico **Curso de Docker** da **Cod3r** (*Juracy Filho & Leonardo Leitão*, v1.0, 2017).

Sistemas assíncronos de disparo de e-mails parecem simples em tutoriais com `RPUSH`/`BLPOP` e `Pub/Sub`, mas implementações ingênuas perdem ou duplicam comunicações silenciosamente diante de quatro cenários reais de produção:

1. **Deriva de Dual-Write entre Banco e Broker:** se o `dispatch-api` grava no PostgreSQL e cai (ou o Redis oscila) antes de publicar na fila, o e-mail permanece preso em `QUEUED` para sempre. O Postyard elimina o dual-write via **Transactional Outbox** (`messages` + `outbox_events` na mesma transação ACID) com relay `FOR UPDATE SKIP LOCKED`.
2. **Perda Silenciosa em `SIGKILL` / OOM de Worker:** no Redis `BLPOP`, o item sai da fila no instante da leitura; se o container morrer no meio do SMTP, o e-mail desaparece. O Postyard utiliza **Redis 7 Streams** (`XREADGROUP` + `XACK` + `XPENDING`/`XCLAIM`) para que réplicas sobreviventes resgatem automaticamente jobs órfãos.
3. **E-mails Duplicados em Queda Pós-SMTP:** entregas *at-least-once* geram reentrega quando um worker cai *após* SMTP `250 OK` e *antes* do `XACK`. O Postyard combina **marker pós-SMTP no Redis** (`SET EX 300`, reemitindo `SENT` sem reenviar SMTP), cabeçalho **`Message-ID` determinístico** e `UNIQUE(message_id, attempt_number)` + `@Version` no PostgreSQL.
4. **Thundering Herd na Recuperação SMTP & Perda de Eventos:** atrasos fixos bombardeiam servidores SMTP em recuperação simultaneamente, e `Pub/Sub` perde eventos de status sempre que o `dispatch-api` reinicia. O Postyard aplica **Full-Jitter exponential backoff** em `ZSET` (`postyard:queue:retry`) e transmite outcomes de forma durável via `postyard:stream:outcomes`.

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

| Microserviço | Redes | Componentes Principais | Responsabilidade no Ecossistema |
|---|---|---|---|
| **`services/dispatch-api`** | `edge_net`, `db_net`, `queue_net` | `DispatchMessageService`, `OutboxRelayService`, `DeliveryOutcomeService`, `ReplayDeadLetterService`, `ClusterQueryService`, `MessageController`, `ClusterController`, `SseEventController`, `SseEmitterHub`, `CorrelationIdFilter`, `GlobalExceptionHandler`, `RedisOutcomeStreamConsumer` | Único proprietário do PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), ingestão HTTP com `Idempotency-Key`, fan-out em lote (`1..100`), relay do Transactional Outbox & expurgo fatiado, consumidor durável de resultados, replay de DLQ, erros RFC 9457, métricas Prometheus, OpenAPI 3 e broadcast SSE |
| **`services/delivery-worker`** | **Somente `queue_net`** | `ProcessDispatchJobService`, `OrphanReclaimService`, `RetryPromotionService`, `HeartbeatService`, `RetryPolicy`, `EmailWorkerLoop`, `RedisJobStreamAdapter`, `RedisDeliveryDedupeAdapter`, `RedisOutcomeStreamPublisher`, `RedisHeartbeatAdapter`, `MailpitSmtpTransportAdapter` | Consumidor SMTP headless escalável horizontalmente (`web-application-type: none`, zero dependências de banco/web), `XREADGROUP`/`XACK`, resgate de órfãos `XPENDING`/`XCLAIM`, deduplicação pós-SMTP (`SET EX 300`), entrega SMTP real com `Message-ID` determinístico, retries Full-Jitter em `ZSET`, roteamento DLQ, drain gracioso `SIGTERM` e heartbeats |

---

<a id="pt-3-architecture"></a>
## 3. Arquitetura Geral do Sistema (3 Redes Docker Isoladas)

```mermaid
flowchart LR
  User["Navegador / Cliente"] -->|"HTTP :8088"| Nginx["postyard-frontend\n(Angular 22 + Nginx Hardened UID 1001)\nCSP + Rate Limit + X-Correlation-ID + SSE"]

  subgraph edge_net["Rede: edge_net (postyard_edge_net)"]
    Nginx -->|"/api/* & /api/events"| API["dispatch-api\n(Spring Boot 4.2.1 · Clean Arch · UID 1001)"]
  end

  subgraph db_net["Rede: db_net (interna · somente API e Banco)"]
    API -->|"Messages + Outbox ACID\n(FOR UPDATE SKIP LOCKED)"| PG[("PostgreSQL 17 Alpine\nmessages · delivery_attempts · outbox_events")]
  end

  subgraph queue_net["Rede: queue_net (interna)"]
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

<a id="pt-4-clean-architecture"></a>
## 4. Clean Architecture e 5 Regras ArchUnit

A pureza arquitetural é imposta como **invariante executável de build** em todo `mvn test` por meio de **5 regras ArchUnit** em [`CleanArchitectureTest.java`](services/dispatch-api/src/test/java/com/postyard/dispatch/architecture/CleanArchitectureTest.java) e [`WorkerCleanArchitectureTest.java`](services/delivery-worker/src/test/java/com/postyard/worker/architecture/WorkerCleanArchitectureTest.java):

```text
  ┌─────────────────────────────────────────────────────────────────────────┐
  │  infrastructure (REST, SSE, JPA, Flyway, Redis Streams, SMTP, Config)   │
  │  - Controllers HTTP, Bean Validation (@Valid), RFC 9457, OpenAPI 3      │
  │  - Implementa portas de saída (Repository, Stream, SMTP, Metrics, Tx)   │
  └───────────────────────────────────┬─────────────────────────────────────┘
                                      │ invoca portas de entrada / implementa portas de saída
  ┌───────────────────────────────────▼─────────────────────────────────────┐
  │  application (port/in, port/out, service)                               │
  │  - Orquestração em Java puro, fronteiras transacionais e métricas       │
  │  - ZERO imports de Spring, JPA, Hibernate, Jackson ou Jakarta Mail      │
  └───────────────────────────────────┬─────────────────────────────────────┘
                                      │ opera sobre
  ┌───────────────────────────────────▼─────────────────────────────────────┐
  │  domain (model, exception)                                              │
  │  - Entidades, records, enums e RetryPolicy em Java 21 puro              │
  │  - 100% testável em milissegundos sem containers nem frameworks         │
  └─────────────────────────────────────────────────────────────────────────┘
```

| # | Serviço | Regra ArchUnit | Objetivo de Governança |
|---|---|---|---|
| **1** | `dispatch-api` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Bloqueia `org.springframework..`, `jakarta.persistence..`, `org.hibernate..`, `tools.jackson..`, `com.fasterxml.jackson..`, `..application..` e `..infrastructure..` em `..domain..` |
| **2** | `dispatch-api` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Mantém casos de uso em Java puro sem acoplamento a frameworks ou adapters |
| **3** | `delivery-worker` | `domainShouldNotDependOnFrameworksOrOuterLayers` | Isola `DispatchJob`, `DeliveryOutcome`, `ClaimedJobRecord` e `RetryPolicy` de Spring, Jakarta Mail e Jackson |
| **4** | `delivery-worker` | `applicationShouldNotDependOnFrameworksOrInfrastructure` | Mantém a orquestração do worker (`ProcessDispatchJobService`, `OrphanReclaimService`, `RetryPromotionService`, `HeartbeatService`) livre de frameworks |
| **5** | `delivery-worker` | `workerMustNotDependOnDatabaseOrWebFrameworks` | Impõe **Database-per-Service** mecanicamente: proíbe `jakarta.persistence..`, `org.hibernate..`, `javax.sql..`, `java.sql..`, `org.postgresql..`, `org.springframework.web..` e `org.springframework.data.jpa..` em todo `com.postyard.worker..` |

---

<a id="pt-5-domain-model"></a>
## 5. Modelo de Domínio (Agregados, Records & Políticas)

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
        +nextAttemptNumber() int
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

    class RealtimeEvent {
        +String eventType
        +UUID messageId
        +String correlationId
        +MessageStatus status
        +String workerId
        +int attemptCount
        +int maxAttempts
        +String lastError
        +Instant nextRetryAt
        +Instant timestamp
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

    Message "1" *-- "0..*" DeliveryAttempt : trilha de auditoria
    Message "1" --> "1..*" OutboxEvent : outbox transacional
    Message ..> RealtimeEvent : projeção SSE
    OutboxEvent ..> DispatchJob : payload JSON em stream:jobs
    DispatchJob ..> RetryPolicy : backoff Full-Jitter
```

---

<a id="pt-6-state-machine"></a>
## 6. Máquina de Estados do Domínio e Transições Monotônicas

```mermaid
stateDiagram-v2
  [*] --> QUEUED: commit ACID dispatch-api (messages + outbox_events)
  QUEUED --> PROCESSING: OutboxRelay XADD -> worker XREADGROUP -> XADD outcome(PROCESSING)
  PROCESSING --> SENT: SMTP 250 OK -> marker EX 300 -> XADD outcome(SENT) + XACK
  PROCESSING --> RETRY_SCHEDULED: Erro & attempt < maxAttempts\nZADD retry (Full Jitter) + XADD outcome + XACK
  RETRY_SCHEDULED --> QUEUED: RetryPromoter (ZREM atômico) -> XADD stream:jobs
  PROCESSING --> DEAD_LETTER: Erro & attempt >= maxAttempts\nXADD stream:dlq + XADD outcome + XACK
  DEAD_LETTER --> QUEUED: POST /replay -> ACID outbox_events -> XADD stream:jobs
  SENT --> [*]
```

- **Trava Terminal:** `MessageStatus.SENT.isTerminal()` retorna `true`; após atingir `SENT`, `Message.applyDeliveryOutcome` retorna `false` para qualquer reentrega tardia de `PROCESSING`, `RETRY_SCHEDULED` ou `DEAD_LETTER`.
- **Monotonicidade de Tentativas:** eventos com `outcome.attemptNumber() < this.attemptCount` são ignorados, e eventos `PROCESSING` duplicados para o mesmo `attemptCount` jamais sobrescrevem `RETRY_SCHEDULED`, `DEAD_LETTER` ou `SENT`.

---

<a id="pt-7-business-rules"></a>
## 7. Regras de Negócio, Limites de Lote & Replay com Auditoria

- **Verificação de Payload Idempotente:** reutilizar `Idempotency-Key` aciona `Message.matchesIdempotentPayload(recipient, subject, body, simulateFailure)`. Payloads idênticos retornam `200 OK` + `X-Idempotency-Replayed: true`; qualquer divergência lança `IdempotencyKeyPayloadMismatchException` (`422 Unprocessable Content`).
- **Expansão Segura de Destinatários em Lote:** `CreateBatchRequest` aceita `recipient` até `255` caracteres (em paridade com o formulário Angular) e `count` entre `1..100`. `DispatchMessageService.buildBatchRecipient` adiciona sufixos `+1..+100` truncando com segurança a parte local caso `recipient.length() + suffix.length() > 255`, evitando erro de truncamento na coluna `VARCHAR(255)`.
- **Replay de DLQ Preservando Auditoria:** `Message.replay(correlationId, additionalAttempts, now)` só é permitido quando `status == DEAD_LETTER` (caso contrário `InvalidReplayStateException` -> `409 Conflict` com `currentStatus`). Reseta `simulateFailure = false`, limpa `lastError`/`workerId`, mantém `attemptCount` monotônico e incrementa `maxAttempts = attemptCount + additionalAttempts` para que `UNIQUE(message_id, attempt_number)` preserve todo o histórico anterior.

---

<a id="pt-8-persistence"></a>
## 8. PostgreSQL 17, Flyway V1–V2 e Persistência ACID

O PostgreSQL 17 fica isolado exclusivamente na rede interna `db_net`, gerenciado unicamente pelo `dispatch-api`:
- **`hibernate.ddl-auto: validate`** + **`spring.jpa.open-in-view: false`** + **timezone JDBC UTC** (`hibernate.jdbc.time_zone: UTC`).
- **Pool HikariCP:** `maximum-pool-size: 10`, `minimum-idle: 2`, `connection-timeout: 5000ms`.
- **`@Version` Nullable & `Persistable<UUID>`:** entidades novas usam `version = null` e `OutboxEventJpaEntity` implementa `Persistable<UUID>` para que o Hibernate 7.4 execute `INSERT` direto sem `SELECT`+`merge` redundantes.
- **Flyway `V1` e `V2`:** `V1__create_postyard_schema.sql` cria `messages`, `delivery_attempts`, `outbox_events` e o índice parcial `idx_outbox_events_unpublished`; `V2__add_outbox_published_index.sql` cria `idx_outbox_events_published` (`WHERE published_at IS NOT NULL`) para expurgo de retenção via índice. O DDL completo está no [Apêndice Técnico A](#pt-29-appendix-a).

---

<a id="pt-9-outbox"></a>
## 9. Transactional Outbox, SKIP LOCKED e Expurgo Fatiado

- **Zero Dual-Write:** `DispatchMessageService` e `ReplayDeadLetterService` gravam `Message` e `OutboxEvent` dentro da mesma transação ACID no PostgreSQL (`TransactionPort`).
- **Polling Seguro Multi-Instância:** `OutboxRelayService` consulta a cada `250ms` (`batchSize = 50`) via `SELECT * FROM outbox_events WHERE published_at IS NULL ORDER BY created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED`.
- **Segurança em Queda Parcial:** cada evento é publicado no Redis e marcado com `published_at` individualmente; se o Redis falhar no meio do lote, os itens já publicados preservam seu commit em vez de sofrer rollback e reemitir duplicatas.
- **Expurgo Fatiado em 500 Linhas:** limpeza horária remove linhas publicadas há mais de `24h` em fatias de `500` registros (`ctid IN (SELECT ctid FROM outbox_events WHERE published_at IS NOT NULL AND published_at < :cutoff ORDER BY published_at ASC LIMIT 500)`), evitando locks prolongados de tabela.

---

<a id="pt-10-redis-streams"></a>
## 10. Redis 7 Streams, Resgate de Órfãos (XPENDING/XCLAIM) e MAXLEN

O Redis 7 executa com `--appendonly yes --appendfsync everysec` na rede interna `queue_net`:

| Chave Redis | Tipo | Papel & Limites |
|---|---|---|
| `postyard:stream:jobs` | `STREAM` (grupo: `delivery-workers`, `MAXLEN ~ 10000`) | Entrega durável *at-least-once* de jobs (`XADD` pelo Outbox, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` pelos workers) |
| `postyard:stream:outcomes` | `STREAM` (grupo: `dispatch-api`, `MAXLEN ~ 10000`) | Retorno durável de resultados (`XADD` pelos workers, `XREADGROUP` / `XPENDING`+`XCLAIM` / `XACK` pós-commit no `dispatch-api`) |
| `postyard:stream:dlq` | `STREAM` (`MAXLEN ~ 5000`) | Espelho de Dead-Letter Stream para jobs esgotados (`attemptNumber >= maxAttempts`) |
| `postyard:queue:retry` | `ZSET` (score = epoch ms) | Fila de retentativa com Full-Jitter promovida de volta para `postyard:stream:jobs` via `ZREM` atômico |
| `postyard:dedupe:{messageId}:{attempt}` | `STRING` (`EX 300`) | Marker pós-SMTP impedindo reenvio após `XCLAIM` e reemitindo `SENT` caso o worker caia antes do `XACK` |
| `postyard:worker:{hostname}` | `HASH` (`TTL 10s`) | Heartbeats dos containers ativos (`hostname`, `startedAt`, `lastBeatAt`, `processedCount`) publicados a cada `3s` |

Ambos os consumidores inicializam seus grupos via `xGroupCreate(..., mkstream=true)` para garantir bootstrap determinístico em instâncias Redis vazias.

---

<a id="pt-11-retries-dlq"></a>
## 11. Backoff Exponencial Full-Jitter, ZREM Atômico e Roteamento DLQ

- **Fórmula Full-Jitter (`RetryPolicy.computeDelay`):** com `baseDelayMs = 1000` e `maxDelayMs = 30000`, `ceiling = min(maxDelayMs, baseDelayMs * 2^attempt)` e o atraso é sorteado uniformemente em `[0, ceiling]`, eliminando picos sincronizados (*thundering herd*) na volta do SMTP.
- **Promoção Atômica (`RedisJobStreamAdapter.promoteDueRetries`):** a cada `1s`, workers escalados buscam itens vencidos (`score <= now`) em `postyard:queue:retry` e executam `ZREM`; apenas o único worker cujo `ZREM` retorna `1` reenfileira o job em `postyard:stream:jobs`.
- **Roteamento para Dead-Letter:** ao atingir `attemptNumber >= maxAttempts`, o worker grava o payload em `postyard:stream:dlq`, publica `DEAD_LETTER` em `postyard:stream:outcomes` e executa `XACK`.

---

<a id="pt-12-contracts"></a>
## 12. Contratos JSON Bilaterais em Streams (Zero JAR Compartilhado)

`dispatch-api` e `delivery-worker` compartilham **zero JARs em runtime** (evitando acoplamento de monólito distribuído). A compatibilidade no fio é garantida bilateralmente por `DispatchStreamContractTest` (API) e `StreamPayloadContractTest` (Worker). Os contratos JSON completos de `postyard:stream:jobs` e `postyard:stream:outcomes` estão no [Apêndice Técnico B](#pt-30-appendix-b).

---

<a id="pt-13-sse"></a>
## 13. Hub SSE em Tempo Real e Telemetria de Heartbeats

- **`SseEmitterHub` (`/api/events`):** transmite eventos SSE nomeados (`CONNECTED`, `HEARTBEAT` a cada `15s`, `MESSAGE_QUEUED`, `MESSAGE_PROCESSING`, `MESSAGE_RETRY_SCHEDULED`, `MESSAGE_SENT`, `MESSAGE_DEAD_LETTER`, `MESSAGE_REPLAYED`).
- **Segurança de Concorrência e Memória:** sincroniza `SseEmitter.send()` por emitter (evitando corrupção entre keepalive e broadcast), remove desconectados imediatamente e limita assinantes ativos em `200` (`503 Service Unavailable` acima do teto).
- **Heartbeats dos Workers:** cada container `delivery-worker` grava `postyard:worker:{HOSTNAME}` a cada `3s` com `TTL 10s`; o `dispatch-api` lê os hashes via `SCAN` não bloqueante (`RedisWorkerRegistryAdapter`) para `GET /api/workers`.

---

<a id="pt-14-sequence-idempotency"></a>
## 14. Sequência Ponta a Ponta, Idempotência e Drain Gracioso SIGTERM

```mermaid
sequenceDiagram
  autonumber
  participant C as Navegador / Borda Nginx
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
  W->>M: SMTP SEND (Message-ID determinístico + X-Correlation-ID)
  M-->>W: 250 OK
  W->>R: SET postyard:dedupe:{id}:{attempt} {workerId} EX 300
  W->>R: XADD postyard:stream:outcomes (SENT) + XACK jobs
  A->>R: XREADGROUP dispatch-api (stream:outcomes)
  A->>PG: BEGIN -> INSERT delivery_attempts (ON CONFLICT DO NOTHING) + UPDATE messages (@Version) -> COMMIT
  A->>R: XACK postyard:stream:outcomes
  A-->>C: SSE event:MESSAGE_SENT
```

### Idempotência em 3 Camadas e `SIGTERM` Gracioso
1. **Produtor (`dispatch-api`):** constraint `UNIQUE` em `Idempotency-Key` + recuperação de corrida concorrente (`200 OK` para payload idêntico, `422` para payload divergente).
2. **Worker (`delivery-worker`):** marker pós-SMTP no Redis (`SET EX 300`) gravado **somente após sucesso SMTP** + `Message-ID` determinístico (`<postyard.{messageId}.attempt-{attempt}@postyard.local>`).
3. **Drain Gracioso (`SIGTERM`):** worker headless roda em platform thread não-daemon (`Thread.ofPlatform().daemon(false)`). No `SIGTERM` (`stop_grace_period: 20s`), `EmailWorkerLoop` para de ler novos registros, drena o micro-batch já reivindicado dentro de `15s`, apaga o heartbeat e chama `XGROUP DELCONSUMER` quando `pending == 0`.

---

<a id="pt-15-failures"></a>
## 15. Matriz de Cenários de Falha e Garantias Observadas

| Cenário de Falha | Comportamento do Sistema | Garantia Observada |
|---|---|---|
| **Worker morto (`SIGKILL`/OOM) durante SMTP** | Job sem `XACK` permanece na PEL do Redis; réplica sobrevivente resgata via `XPENDING`/`XCLAIM` após `WORKER_CLAIM_IDLE_MS` | **Zero perda de e-mails** (provado por `scripts/verify-chaos.sh`: `30/30` no Mailpit) |
| **Worker morto após SMTP `250 OK` e antes do `XACK`** | Réplica sobrevivente encontra `postyard:dedupe:{messageId}:{attempt}`, pula SMTP duplicado, reemite `SENT` e executa `XACK` | **Zero e-mails duplicados** + estado converge para `SENT` |
| **Redis indisponível durante `POST /api/messages`** | `dispatch-api` commita `messages` + `outbox_events` no PostgreSQL; `OutboxRelayService` retoma automaticamente a cada `250ms` | **Zero perda por dual-write** |
| **Redis falha no meio de um lote do Outbox** | Linhas já publicadas mantêm seu `published_at` commitado; linhas restantes ficam elegíveis no próximo poll `SKIP LOCKED` | **Sem amplificação de rollback** |
| **Restart do `dispatch-api` com workers emitindo outcomes** | Outcomes persistem em `postyard:stream:outcomes`; grupo `dispatch-api` retoma e executa `XACK` somente após commit PostgreSQL | **Zero registros travados em `PROCESSING`** |
| **Queda transitória de SMTP em dezenas de mensagens** | Workers agendam backoff Full-Jitter em `postyard:queue:retry` (`ZSET`), espalhando retentativas; esgotados seguem para `DEAD_LETTER` | **Sem thundering herd** + replay manual em 1 clique |
| **Requisições concorrentes com mesma `Idempotency-Key`** | Transação perdedora captura `DuplicateIdempotencyKeyException`, recarrega o vencedor e valida o payload (`200 OK` ou `422`) | **Criação exatamente única** |
| **Evento de status fora de ordem ou reentregue** | `Message.applyDeliveryOutcome` rejeita regressão de `SENT` ou tentativa inferior; `UNIQUE(message_id, attempt_number)` ignora duplicatas | **Monotonicidade estrita de estado** |
| **Colisão concorrente de `@Version` na atualização** | Hibernate lança `ObjectOptimisticLockingFailureException`; HTTP recebe `409 Conflict` e consumidor de stream retenta de forma limpa | **Zero atualizações perdidas** |
| **Explosão de assinantes SSE (> 200 clientes)** | `SseEmitterHub` rejeita excedentes com `503 Service Unavailable` e sincroniza `SseEmitter.send()` por emitter | **Memória limitada e SSE thread-safe** |
| **Scale-down / restart rolante (`SIGTERM`)** | Worker drena o micro-batch já reivindicado dentro de `15s`, remove heartbeat e executa `XGROUP DELCONSUMER` quando `pending == 0` | **Zero vazamento de consumidores órfãos** |

---

<a id="pt-16-api"></a>
## 16. Inventário Completo de Endpoints REST & SSE com Exemplos JSON

| Método & Endpoint | Status HTTP | Descrição |
|---|---|---|
| `POST /api/messages` | `202` / `200` / `400` / `422` | Enfileira um e-mail (`Idempotency-Key`, `X-Correlation-ID`, `simulateFailure` opcional). Retorna `200` + `X-Idempotency-Replayed: true` em replay exato, `422` em divergência de payload |
| `POST /api/messages/batch` | `202` / `400` | Enfileira `1..100` e-mails atomicamente em uma única transação (`recipient` até 255 chars com truncamento seguro da parte local para sufixos `+N`) |
| `GET /api/messages` | `200` | Lista paginada (`?status=QUEUED\|PROCESSING\|RETRY_SCHEDULED\|SENT\|DEAD_LETTER&page=0&size=20`, máx. `size=100`) |
| `GET /api/messages/{id}` | `200` / `404` | Visão detalhada com `message` e trilha cronológica `attempts[]` de entregas SMTP |
| `POST /api/messages/{id}/replay` | `202` / `404` / `409` | Reenfileira mensagem `DEAD_LETTER` via transactional outbox (`409` com `currentStatus` se não estiver em `DEAD_LETTER`) |
| `GET /api/workers` | `200` | Containers ativos do `delivery-worker` (`workers[]`) + contadores PostgreSQL e métricas de streams/retry no Redis (`metrics`) |
| `GET /api/events` | `200` (`text/event-stream`) | Eventos SSE nomeados: `CONNECTED`, `HEARTBEAT`, `MESSAGE_QUEUED`, `MESSAGE_PROCESSING`, `MESSAGE_RETRY_SCHEDULED`, `MESSAGE_SENT`, `MESSAGE_DEAD_LETTER`, `MESSAGE_REPLAYED` |
| `GET /api/docs` · `/api/swagger-ui.html` | `200` | Especificação OpenAPI 3 e Swagger UI interativo |
| `GET /actuator/health` · `/actuator/prometheus` | `200` | Sondas de liveness/readiness e endpoint de scrape Prometheus |

### Exemplos de Payloads JSON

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

**`GET /api/messages/{id}` (`200 OK`)**
```json
{
  "message": {
    "id": "9c6f8364-53d0-4d34-9c9c-39e2b38c6d12",
    "correlationId": "trace-demo-001",
    "idempotencyKey": "order-2026-0001",
    "recipient": "ops@postyard.dev",
    "subject": "Welcome",
    "body": "Hello from Postyard",
    "simulateFailure": false,
    "status": "SENT",
    "attemptCount": 1,
    "maxAttempts": 3,
    "workerId": "delivery-worker-2",
    "lastError": null,
    "nextRetryAt": null,
    "createdAt": "2026-12-27T18:00:00Z",
    "updatedAt": "2026-12-27T18:00:01Z",
    "sentAt": "2026-12-27T18:00:01Z"
  },
  "attempts": [
    {
      "id": "4e9b65c0-a910-4b88-bc9e-c07a24687d02",
      "attemptNumber": 1,
      "workerId": "delivery-worker-2",
      "correlationId": "trace-demo-001",
      "outcome": "SENT",
      "errorMessage": null,
      "durationMs": 18,
      "createdAt": "2026-12-27T18:00:01Z"
    }
  ]
}
```

**`GET /api/workers` (`200 OK`)**
```json
{
  "workers": [
    {
      "hostname": "delivery-worker-1",
      "startedAt": "2026-12-27T17:58:00Z",
      "lastBeatAt": "2026-12-27T18:00:00Z",
      "processedCount": 12
    }
  ],
  "metrics": {
    "queuedCount": 0,
    "processingCount": 0,
    "retryScheduledCount": 0,
    "sentCount": 31,
    "deadLetterCount": 0,
    "jobsStreamLength": 31,
    "retryQueueSize": 0,
    "dlqStreamLength": 0
  }
}
```

**`GET /api/events` (`text/event-stream`)**
```text
event:CONNECTED
data:{"timestamp":"2026-12-27T18:00:00Z"}

event:MESSAGE_SENT
data:{"eventType":"MESSAGE_SENT","messageId":"9c6f8364-53d0-4d34-9c9c-39e2b38c6d12","correlationId":"trace-demo-001","status":"SENT","workerId":"delivery-worker-2","attemptCount":1,"maxAttempts":3,"lastError":null,"nextRetryAt":null,"timestamp":"2026-12-27T18:00:01Z"}
```

---

<a id="pt-17-errors"></a>
## 17. Tratamento Centralizado de Erros (RFC 9457 ProblemDetail) & Borda Same-Origin

O `GlobalExceptionHandler` traduz todas as exceções de domínio, validação, concorrência e erros inesperados para respostas sanitizadas **RFC 9457 `ProblemDetail`** (`application/problem+json`) sem vazamento de SQL ou stacktrace:

| Status HTTP | Type URN | Gatilho & Campos Extras |
|---|---|---|
| `400 Bad Request` | `urn:postyard:error:validation-failed` | Falha de Bean Validation (`@Valid`) — inclui mapa `errors` por campo |
| `400 Bad Request` | `urn:postyard:error:bad-request` | JSON malformado, UUID/enum inválido ou argumento ilegal |
| `404 Not Found` | `urn:postyard:error:message-not-found` | UUID inexistente em `GET /api/messages/{id}` ou `POST /replay` |
| `409 Conflict` | `urn:postyard:error:invalid-replay-state` | Tentativa de replay fora de `DEAD_LETTER` — inclui `currentStatus` |
| `409 Conflict` | `urn:postyard:error:optimistic-lock-conflict` | Colisão concorrente de `@Version` (`ObjectOptimisticLockingFailureException`) |
| `409 Conflict` | `urn:postyard:error:conflict` | Violação de constraint única (`DataIntegrityViolationException`) |
| `422 Unprocessable Content` | `urn:postyard:error:idempotency-key-payload-mismatch` | Reuso de `Idempotency-Key` com payload diferente — inclui `idempotencyKey` |
| `503 Service Unavailable` | `urn:postyard:error:http-503` | `SseEmitterHub` atingiu `max-sse-subscribers` (`200`) |
| `500 Internal Server Error` | `urn:postyard:error:internal-error` | Catch-all sanitizado; exceção completa logada no servidor com `correlationId` |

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

- **Borda Estrita Same-Origin:** o `dispatch-api` não expõe cabeçalhos `@CrossOrigin` curinga; todo tráfego de navegador entra pelo proxy reverso same-origin do Nginx do `postyard-frontend` (`:8088/api/*` -> `dispatch-api:8080/api/*`).

---

<a id="pt-18-observability"></a>
## 18. Rastreamento por Correlation ID, Logstash JSON e Métricas Prometheus

- **`CorrelationIdFilter` (`Ordered.HIGHEST_PRECEDENCE`):** aceita `X-Correlation-ID` de entrada (sanitizado em até 64 chars) ou gera UUID, devolve no cabeçalho da resposta, injeta no MDC SLF4J (`correlationId`) e propaga até `outbox_events`, cabeçalhos dos Redis Streams, logs MDC do worker, `delivery_attempts` e cabeçalhos SMTP `X-Correlation-ID`.
- **Logs Estruturados no Console:** ambos os microserviços emitem **Logstash JSON** (`logging.structured.format.console: logstash`) para correlacionar ingestão HTTP, relay do outbox, execução SMTP nos workers e persistência de outcomes por um único `correlationId`.
- **Sondas de Saúde & Scrape Prometheus:** `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` e `/actuator/prometheus` (lista completa de contadores no [Apêndice Técnico B](#pt-30-appendix-b)).

---

<a id="pt-19-structure"></a>
## 19. Estrutura do Repositório

```text
postyard-backend/
├── .github/workflows/ci.yml              # CI pinado por SHA: LOC gate, Maven, ArchUnit, JaCoCo, Trivy, Chaos Proof
├── compose.yaml                          # Topologia Compose V2 hardened em 3 redes isoladas
├── compose.override.yaml                 # Portas locais de desenvolvimento (5432, 6379, 8080)
├── .env.example                          # Variáveis padrão de ambiente
├── docs/
│   ├── ARCHITECTURE.md                   # Especificação arquitetural detalhada e contratos Redis
│   ├── IMPLEMENTATION_PLAN.md            # Checklist faseado de entrega
│   └── adr/                              # ADR-001 (Redes), ADR-002 (Microserviços), ADR-003 (Outbox & Streams)
├── scripts/
│   ├── check-loc.sh                      # Gate de higiene <= 500 LOC/arquivo (imposto no CI)
│   └── verify-chaos.sh                   # Prova reproduzível de caos SIGKILL -> XCLAIM (30 e-mails)
└── services/
    ├── dispatch-api/                     # Microserviço 1: REST/SSE, PostgreSQL 17, Flyway, Outbox, Outcome consumer
    │   ├── Dockerfile                    # Multi-stage Alpine JRE 21 (non-root UID/GID 1001:1001)
    │   ├── pom.xml                       # Descritor Maven independente + gate JaCoCo >= 80%
    │   └── src/{main,test}/java/com/postyard/dispatch/{domain,application,infrastructure}
    └── delivery-worker/                  # Microserviço 2: Worker headless Redis Streams + Mailpit SMTP
        ├── Dockerfile                    # Multi-stage Alpine JRE 21 (non-root UID/GID 1001:1001)
        ├── pom.xml                       # Descritor Maven independente (zero DB/Web) + gate JaCoCo >= 80%
        └── src/{main,test}/java/com/postyard/worker/{domain,application,infrastructure}
```

---

<a id="pt-20-testing"></a>
## 20. Estratégia de Testes Automatizados (56 Testes em 23 Suítes)

| Camada de Teste | `dispatch-api` | `delivery-worker` | O Que Comprova |
|---|---|---|---|
| **Governança ArchUnit** | `CleanArchitectureTest` (`2` regras) | `WorkerCleanArchitectureTest` (`3` regras) | Fronteiras de Clean Architecture + isolamento Database-per-Service |
| **Testes Unitários de Domínio** | `MessageStateMachineTest` | `RetryPolicyTest` | Transições monotônicas, preservação de auditoria no replay, limites Full-Jitter |
| **Aplicação & Mockito** | `DispatchServicesTest`, `ClusterQueryServiceTest` | `ProcessDispatchJobServiceTest`, `WorkerMaintenanceServicesTest` | Idempotência (`200`/`422`), corrida concorrente, falha parcial no outbox, dedupe pós-SMTP + reemissão de `SENT` |
| **Contratos Bilaterais** | `DispatchStreamContractTest` | `StreamPayloadContractTest` | Compatibilidade JSON no fio entre os serviços sem JAR compartilhado |
| **Web, SSE & Infraestrutura** | `MessageControllerWebTest` (`@WebMvcTest`), `SseEmitterHubTest`, `OutboxRelaySchedulerTest`, `RedisOutcomeStreamConsumerTest`, `RedisWorkerRegistryAdapterTest`, `MessagePersistenceAdapterTest`, `MicrometerDispatchMetricsAdapterTest` | `EmailWorkerLoopTest`, `RedisJobStreamAdapterTest`, `WorkerMaintenanceSchedulerTest`, `MailpitSmtpTransportAdapterTest` | Erros RFC 9457, SSE thread-safe e teto de 200 assinantes, drain de micro-batch no `SIGTERM`, `XGROUP DELCONSUMER`, `Message-ID` SMTP determinístico |
| **Integração Testcontainers** | `DispatchApiIntegrationTest` (**PostgreSQL 17 + Redis 7**) | `DeliveryWorkerIntegrationTest` (**Redis 7**) | Flyway `V1`–`V2` reais, `FOR UPDATE SKIP LOCKED`, `XREADGROUP`/`XPENDING`/`XCLAIM`, promoção atômica via `ZREM` |

---

<a id="pt-21-jacoco"></a>
## 21. Detalhamento da Cobertura JaCoCo por Pacote e Serviço

Ambos os builds Maven impõem um gate rigoroso **`jacoco:check` (`LINE >= 80%`)** durante `mvn test`:

| Serviço & Pacote | Classes | Cobertura de Linhas | Cobertura de Instruções | Branches Cobertos |
|---|---:|---:|---:|---:|
| **`dispatch-api` — Total (33 testes)** | **60** | **`92.66%` (`858/926`)** | **`91.91%` (`3.818/4.154`)** | **`63.10%` (`118/187`)** |
| `com.postyard.dispatch.application.service` | 5 | `97.6%` (`205/210`) | `97.4%` (`853/876`) | `32/42` |
| `com.postyard.dispatch.infrastructure.persistence` | 6 | `94.9%` (`93/98`) | `94.9%` (`391/412`) | `6/8` |
| `com.postyard.dispatch.domain.model` | 11 | `92.9%` (`157/169`) | `93.1%` (`755/811`) | `26/47` |
| `com.postyard.dispatch.infrastructure.messaging` | 5 | `90.2%` (`166/184`) | `89.2%` (`691/775`) | `34/56` |
| `com.postyard.dispatch.infrastructure.web` + `dto` + `config` | 21 | `91.2%` (`203/225`) | `87.8%` (`942/1.075`) | `18/30` |
| **`delivery-worker` — Total (23 testes)** | **24** | **`88.94%` (`418/470`)** | **`91.28%` (`1.894/2.075`)** | **`63.73%` (`65/102`)** |
| `com.postyard.worker.application.service` | 5 | `100.0%` (`82/82`) | `99.2%` (`351/354`) | `10/12` |
| `com.postyard.worker.infrastructure.smtp` | 2 | `100.0%` (`22/22`) | `100.0%` (`93/93`) | `0/0` |
| `com.postyard.worker.domain.model` | 5 | `90.1%` (`64/71`) | `89.3%` (`341/382`) | `10/18` |
| `com.postyard.worker.infrastructure.messaging` | 6 | `87.8%` (`231/263`) | `91.8%` (`943/1.027`) | `44/68` |

---

<a id="pt-22-docker"></a>
## 22. Ambiente Containerizado (Compose 3 Redes, UID 1001 & Trivy CI)

| Controle de Hardening | `dispatch-api` | `delivery-worker` | Justificativa |
|---|---|---|---|
| **Builder & Runtime** | `maven:3.9.12-eclipse-temurin-21-alpine` &rarr; `eclipse-temurin:21-jre-alpine` + `apk upgrade --no-cache` | Mesmo multi-stage Alpine JRE 21 + `apk upgrade --no-cache` | Imagens enxutas com `0` CVEs `CRITICAL`/`HIGH` no Trivy |
| **Identidade Non-Root** | `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`) | `UID/GID 1001:1001` (`postyard`, `/sbin/nologin`, `-H`) | Identidade numérica uniforme com o `postyard-frontend` |
| **Sistema de Arquivos Imutável** | `read_only: true` + `tmpfs: [/tmp]` | `read_only: true` + `tmpfs: [/tmp]` | Impede alteração de binários em runtime (`-Djava.io.tmpdir=/tmp`) |
| **Capabilities Linux** | `cap_drop: [ALL]` + `no-new-privileges:true` | `cap_drop: [ALL]` + `no-new-privileges:true` | Postura de menor privilégio no kernel |
| **Limites de Recursos** | `mem_limit: 512m`, `cpus: 1.0`, `-XX:MaxRAMPercentage=75.0` | `mem_limit: 384m`, `cpus: 0.75`, `-XX:MaxRAMPercentage=75.0` | Teto determinístico de memória por container |
| **Isolamento de Rede** | `edge_net`, `db_net` (interna), `queue_net` (interna) | **Somente `queue_net` (interna)** | Database-per-Service imposto na rede; zero portas de DB/Redis no `compose.yaml` |
| **Supply Chain no CI** | Todas as GitHub Actions pinadas por SHA imutável + `aquasecurity/trivy-action` (`exit-code: 1`, `CRITICAL,HIGH`) | Mesma matriz + `scripts/check-loc.sh` (`<= 500 LOC/arquivo`) | Pipeline reproduzível e resistente a adulteração |

---

<a id="pt-23-chaos"></a>
## 23. Prova Reproduzível de Recuperação de Caos (SIGKILL)

Em vez de apenas declarar resiliência no papel, [`scripts/verify-chaos.sh`](scripts/verify-chaos.sh) roda automaticamente no GitHub Actions em todo push e pull request:

1. Limpa o ambiente Docker Compose (`docker compose down -v --remove-orphans`) e sobe a stack completa com `--scale delivery-worker=3` (`WORKER_CLAIM_IDLE_MS=5000`).
2. Consulta `GET /api/workers` até que todas as **3 réplicas escaladas** reportem heartbeats vivos no Redis.
3. Dispara um **lote de 30 e-mails** (`POST /api/messages/batch`) e executa imediatamente **`docker kill` + `docker rm -f`** em um container `delivery-worker` ativo no meio do processamento.
4. Acompanha PostgreSQL (`GET /api/workers`) e Mailpit (`GET /api/v1/messages`) até confirmar **`DB SENT = 30/30`**, **`DB DLQ = 0`** e **`Mailpit = 30/30`** — comprovando recuperação via `XPENDING`/`XCLAIM` com zero perda e zero duplicidade.

---

<a id="pt-24-stack"></a>
## 24. Pilha Tecnológica Completa

| Camada | Tecnologias |
|---|---|
| **Linguagem & Runtime** | Java 21 LTS · Project Loom Virtual Threads (`spring.threads.virtual.enabled=true`) |
| **Frameworks** | Spring Boot `4.2.1` (Spring WebMVC, Spring Data JPA, Spring Data Redis, Spring Mail, Spring Validation, Spring Boot Actuator) · Hibernate `7.4` · Jackson 3 (`tools.jackson`) |
| **Persistência & Migrações** | PostgreSQL `17` Alpine · Flyway (`V1`–`V2`) · HikariCP |
| **Mensageria & SMTP Sink** | Redis `7` Alpine (Streams, Consumer Groups, `ZSET`, AOF) · Mailpit `v1.22` |
| **Observabilidade & Docs** | Logstash Structured JSON Logging · SLF4J MDC · Micrometer + Prometheus · Springdoc OpenAPI 3 |
| **Testes & Governança** | JUnit 5 · Mockito · AssertJ · ArchUnit · Testcontainers (`PostgreSQL 17` + `Redis 7`) · JaCoCo (`>= 80%`) |
| **Containers & CI/CD** | Docker Multi-Stage Alpine · Docker Compose V2 · Trivy OCI Scanner · GitHub Actions (pinado por SHA) |

---

<a id="pt-25-getting-started"></a>
## 25. Instruções de Execução e Verificação Local

```bash
# 1. Preparar variáveis padrão de ambiente
cp .env.example .env

# 2. Subir PostgreSQL 17, Redis 7, Mailpit, dispatch-api e 3 réplicas do delivery-worker
docker compose up --build --scale delivery-worker=3

# 3. Inspecionar API, Swagger UI, métricas Prometheus e caixa de entrada Mailpit
# API:        http://localhost:8080
# Swagger UI: http://localhost:8080/api/swagger-ui.html
# Prometheus: http://localhost:8080/actuator/prometheus
# Mailpit:    http://localhost:8025

# 4. Rodar gate completo local (<= 500 LOC/arquivo + 56 testes + 5 regras ArchUnit + Testcontainers + JaCoCo >= 80%)
bash scripts/check-loc.sh
mvn -B -f services/dispatch-api/pom.xml test
mvn -B -f services/delivery-worker/pom.xml test

# 5. Rodar prova reproduzível de recuperação de caos SIGKILL (30 e-mails)
bash scripts/verify-chaos.sh
```

---

<a id="pt-26-config"></a>
## 26. Configurações e Variáveis de Ambiente

| Variável | Padrão | Serviço | Finalidade |
|---|---|---|---|
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | `postyard` / `postyard` / `postyard_secret` | `db`, `dispatch-api` | Credenciais PostgreSQL 17 (isoladas na `db_net`) |
| `DB_HOST` / `DB_PORT` | `db` / `5432` | `dispatch-api` | Host e porta do PostgreSQL |
| `REDIS_HOST` / `REDIS_PORT` | `queue` / `6379` | `dispatch-api`, `delivery-worker` | Host e porta do Redis 7 Streams (`queue_net`) |
| `SMTP_HOST` / `SMTP_PORT` | `mailpit` / `1025` | `delivery-worker` | Servidor SMTP Mailpit (`queue_net`) |
| `MAILPIT_UI_PORT` | `8025` | `mailpit` | Porta host para a interface web do Mailpit |
| `WORKER_MAX_ATTEMPTS` | `3` | `dispatch-api`, `delivery-worker` | Máximo de tentativas antes de rotear para `DEAD_LETTER` |
| `WORKER_CLAIM_IDLE_MS` | `30000` | `delivery-worker` | Tempo ocioso antes do resgate de órfãos via `XPENDING`/`XCLAIM` |
| `POSTYARD_FROM_ADDRESS` | `noreply@postyard.local` | `delivery-worker` | Remetente padrão usado pelo `MailpitSmtpTransportAdapter` |
| `SERVER_PORT` | `8080` | `dispatch-api` | Porta HTTP/SSE da API |

---

<a id="pt-27-adrs"></a>
## 27. Architecture Decision Records (ADRs) e Escopo Deliberado

- [Especificação de Arquitetura](docs/ARCHITECTURE.md)
- [Plano de Implementação](docs/IMPLEMENTATION_PLAN.md)
- [ADR-001: Segmentação em 3 Redes Docker & Hardening de Containers](docs/adr/ADR-001-docker-network-segmentation.md)
- [ADR-002: Fronteiras de Microserviços & Clean Architecture Imposta](docs/adr/ADR-002-microservices-boundary-and-clean-architecture.md)
- [ADR-003: Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Backoff Full-Jitter & Entrega Idempotente](docs/adr/ADR-003-redis-queue-retry-backoff-dlq.md)

**Escopo Deliberado (Anti-Overengineering):** o Postyard evita intencionalmente Kafka, Kubernetes, Helm, Istio, Keycloak ou JARs compartilhados em runtime. Dois microserviços coesos sobre PostgreSQL 17 e Redis 7 Streams eliminam dual-writes, perda em queda de worker, envios duplicados e telemetria defasada mantendo um footprint operacional enxuto.

---

<a id="pt-28-runbooks"></a>
## 28. Cadernos Operacionais (SRE Runbooks) e Auditorias de Hardening

### Runbooks de Incidentes SRE
- **Queda de Worker / Acúmulo na PEL (`jobsStreamLength` ou `processingCount` elevados):**
  1. Consulte `GET /api/workers` para validar réplicas ativas e atualização de `lastBeatAt` (`TTL 10s`).
  2. Inspecione pendências via `docker compose exec queue redis-cli XPENDING postyard:stream:jobs delivery-workers`.
  3. Réplicas sobreviventes resgatam automaticamente itens ociosos `>= WORKER_CLAIM_IDLE_MS` (`30s`); escale com `docker compose up -d --scale delivery-worker=3` caso todas as réplicas tenham parado.
- **Pico na Dead-Letter Queue (`deadLetterCount > 0`):**
  1. Consulte `GET /api/messages?status=DEAD_LETTER` e inspecione `GET /api/messages/{id}` para auditar `attempts[].errorMessage` e `correlationId`.
  2. Valide a saúde do Mailpit/SMTP (`http://localhost:8025/readyz`) e filtre os logs JSON dos containers por `correlationId`.
  3. Dispare `POST /api/messages/{id}/replay` após normalizar o SMTP.
- **Acúmulo no Outbox durante Indisponibilidade do Redis:**
  1. Valide a saúde do Redis AOF via `docker compose exec queue redis-cli ping`.
  2. Ao restabelecer o Redis, o `OutboxRelayService` drena automaticamente as linhas não publicadas a cada `250ms` em lotes `FOR UPDATE SKIP LOCKED` de `50` registros sem intervenção manual.

### Auditorias de Hardening Concluídas
- **PR #3 (Hardening de Produção & Cobertura):** marker de deduplicação pós-SMTP com reemissão de `SENT` no reclaim, recuperação de corrida concorrente de `Idempotency-Key` para `200 OK`, corte aproximado `MAXLEN ~` nos Streams, expurgo de retenção no outbox, `SseEmitterHub` thread-safe com teto de 200 assinantes, `@Version` -> `409 Conflict` e gate JaCoCo `>= 80%`.
- **PR #4 (Refinamentos de Edge-Cases):** `422 Unprocessable Content` em divergência de payload de `Idempotency-Key`, índice parcial Flyway `V2` + expurgo fatiado em 500 linhas, drain de micro-batch no `SIGTERM` e limpeza segura `XGROUP DELCONSUMER`.
- **PR #5 (Paridade Cross-Repo):** alinhamento de `recipient` até `255` chars no batch com o `postyard-frontend` + truncamento seguro do local-part, inclusão de `nextRetryAt` em `RealtimeEvent`, padronização de `UID/GID 1001:1001` nos containers e GitHub Actions pinadas por SHA.

---

<a id="pt-29-appendix-a"></a>
## 29. Apêndice Técnico A — DDL Relacional (V1–V2), Índices e Fluxo cURL Ponta a Ponta

### DDL do Schema Relacional (`V1` + `V2`)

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

### Fluxo cURL Ponta a Ponta

```bash
# 1. Disparar um e-mail único com Idempotency-Key e X-Correlation-ID (202 Accepted)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -H "X-Correlation-ID: trace-demo-001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 2. Repetir exatamente a mesma chave (200 OK + X-Idempotency-Replayed: true)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -d '{"recipient":"ops@postyard.dev","subject":"Welcome","body":"Hello from Postyard","simulateFailure":false}'

# 3. Reutilizar a mesma chave com payload diferente (422 Unprocessable Content ProblemDetail)
curl -i -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-2026-0001" \
  -d '{"recipient":"other@postyard.dev","subject":"Changed","body":"Different","simulateFailure":false}'

# 4. Disparar lote de 30 e-mails distribuídos entre 3 réplicas do delivery-worker
curl -sS -X POST http://localhost:8080/api/messages/batch \
  -H "Content-Type: application/json" \
  -d '{"recipient":"load@postyard.dev","subject":"Scale Test","body":"Fan-out check","count":30,"simulateFailure":false}'

# 5. Simular falha SMTP -> retries Full-Jitter -> DEAD_LETTER -> Replay manual
MSG_ID=$(curl -sS -X POST http://localhost:8080/api/messages \
  -H "Content-Type: application/json" \
  -d '{"recipient":"dlq@postyard.dev","subject":"Retry Probe","body":"Force DLQ","simulateFailure":true}' | jq -r '.id')
# Após esgotar tentativas em DEAD_LETTER:
curl -sS "http://localhost:8080/api/messages/${MSG_ID}"
curl -i -X POST "http://localhost:8080/api/messages/${MSG_ID}/replay"

# 6. Consultar heartbeats dos workers, métricas da fila e stream SSE em tempo real
curl -sS http://localhost:8080/api/workers
curl -N http://localhost:8080/api/events
```

---

<a id="pt-30-appendix-b"></a>
## 30. Apêndice Técnico B — Contratos Stream JSON, Contadores Prometheus, Matriz de 23 Suítes, Tuning JVM e Autor

### Payloads Bilaterais nos Redis Streams

**`postyard:stream:jobs` (`DispatchJobPayload` <-> `DispatchJob`)**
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

**`postyard:stream:outcomes` (`DeliveryOutcome` <-> `DeliveryOutcomeEvent`)**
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

### Contadores Prometheus Customizados (`/actuator/prometheus`)
- `postyard_messages_dispatched_total` — mensagens aceitas e gravadas em `outbox_events`
- `postyard_messages_deduplicated_total` — requisições duplicadas absorvidas por `Idempotency-Key`
- `postyard_outbox_relayed_total` — registros do outbox publicados em `postyard:stream:jobs`
- `postyard_messages_replayed_total` — mensagens dead-letter reenviadas para o outbox
- `postyard_delivery_outcomes_total{outcome="PROCESSING|SENT|RETRY_SCHEDULED|DEAD_LETTER"}` — outcomes de entrega persistidos pelo `dispatch-api`

### Tuning de JVM em Container
Tanto `services/dispatch-api/Dockerfile` quanto `services/delivery-worker/Dockerfile` iniciam com:
```text
java -XX:MaxRAMPercentage=75.0 -Djava.io.tmpdir=/tmp -jar /app/app.jar
```
Combinado com `read_only: true`, `tmpfs: [/tmp]`, `mem_limit: 512m` (`dispatch-api`) / `384m` (`delivery-worker`) e `spring.threads.virtual.enabled: true`.

### Roadmap & Autor
- [x] Microserviços independentes `dispatch-api` e `delivery-worker` com ArchUnit (`5` regras), Flyway `V1`–`V2`, Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), retries Full-Jitter e Mailpit SMTP.
- [x] Prova reproduzível de caos `SIGKILL` (`30/30`), gates JaCoCo `>= 80%`, CI com Trivy pinado por SHA e front-end Angular 22 complementar (`postyard-frontend`).
- [ ] Exportação opcional de traces OpenTelemetry OTLP em conjunto com `X-Correlation-ID` para visualização multi-hop no Jaeger.
- [ ] Endpoint de replay em lote de DLQ com throttling configurável.

**Autor:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. Todos os Direitos Reservados (proibida cópia, modificação ou redistribuição sem autorização por escrito).

---

<a id="pt-31-appendix-c"></a>
## 31. Apêndice Técnico C — Blueprints de Dockerfiles (`UID 1001`) e `compose.yaml` em 3 Redes

### `services/dispatch-api/Dockerfile` & `services/delivery-worker/Dockerfile`
Ambos os microserviços aplicam o mesmo hardening multi-stage Alpine JRE 21 com pacotes atualizados (`apk upgrade --no-cache`) e identidade numérica non-root `1001:1001` (`/sbin/nologin`, `-H`):

```dockerfile
# services/dispatch-api/Dockerfile (delivery-worker espelha sem EXPOSE 8080)
FROM maven:3.9.12-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN apk upgrade --no-cache \
    && addgroup -g 1001 -S postyard \
    && adduser -u 1001 -S -G postyard -H -s /sbin/nologin postyard
COPY --from=builder --chown=1001:1001 /workspace/target/dispatch-api-*.jar /app/app.jar

USER 1001:1001
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.io.tmpdir=/tmp", "-jar", "/app/app.jar"]
```

### Trecho de Segurança do `compose.yaml` em 3 Redes

```yaml
networks:
  edge_net:
    name: postyard_edge_net
    driver: bridge
  db_net:
    driver: bridge
    internal: true
  queue_net:
    driver: bridge
    internal: true

services:
  dispatch-api:
    read_only: true
    tmpfs: [/tmp]
    cap_drop: [ALL]
    security_opt: [no-new-privileges:true]
    mem_limit: 512m
    cpus: 1.0
    networks: [edge_net, db_net, queue_net]

  delivery-worker:
    stop_grace_period: 20s
    read_only: true
    tmpfs: [/tmp]
    cap_drop: [ALL]
    security_opt: [no-new-privileges:true]
    mem_limit: 384m
    cpus: 0.75
    networks: [queue_net] # Isolado estritamente de db_net e edge_net
```

---

<a id="pt-32-appendix-d"></a>
## 32. Apêndice Técnico D — Catálogo Completo das 23 Suítes de Teste e Prova de Caos `SIGKILL`

### Catálogo Completo das 23 Suítes (`56` Testes Surefire)

| # | Serviço | Suíte de Teste | Camada | Principais Invariantes Verificados |
|---:|---|---|---|---|
| 1 | `dispatch-api` | `CleanArchitectureTest` | ArchUnit | Regras de isolamento zero-framework em `domain` e `application` (`2` regras) |
| 2 | `dispatch-api` | `MessageStateMachineTest` | Unitário Domínio | Transições monotônicas, imutabilidade terminal de `SENT`, replay preservando auditoria |
| 3 | `dispatch-api` | `DispatchServicesTest` | Aplicação + Mockito | Envio unitário e batch, `Idempotency-Key` `200`/`422`, corrida concorrente, falha parcial de outbox, expurgo em fatias de `500` linhas, limite seguro de 255 chars no batch |
| 4 | `dispatch-api` | `ClusterQueryServiceTest` | Aplicação + Mockito | Agregação de contagens PostgreSQL, profundidade dos Redis Streams e heartbeats ativos |
| 5 | `dispatch-api` | `DispatchStreamContractTest` | Contrato | Serialização/desserialização JSON bilateral de `DispatchJobPayload` e `DeliveryOutcomeEvent` |
| 6 | `dispatch-api` | `MessageControllerWebTest` | `@WebMvcTest` | `POST /api/messages`, `/batch`, `GET`, `/replay`, `/workers`, `X-Correlation-ID`, RFC 9457 (`400`, `404`, `409`, `422`) |
| 7 | `dispatch-api` | `SseEmitterHubTest` | Unitário Web | Handshake `CONNECTED`, broadcast `MESSAGE_*`, keepalive `HEARTBEAT`, teto de 200 assinantes (`503`) |
| 8 | `dispatch-api` | `OutboxRelaySchedulerTest` | Infra + Mockito | Loop agendado do outbox relay e delegação da limpeza horária de retenção |
| 9 | `dispatch-api` | `RedisOutcomeStreamConsumerTest` | Infra + Mockito | `XREADGROUP`, `XPENDING`/`XCLAIM`, `XACK` pós-commit, descarte de payload malformado, `XGROUP DELCONSUMER` seguro |
| 10 | `dispatch-api` | `RedisWorkerRegistryAdapterTest` | Infra + Mockito | `SCAN` não bloqueante, parsing de hashes de heartbeat, resiliência a entradas corrompidas e stats de streams/ZSET |
| 11 | `dispatch-api` | `MessagePersistenceAdapterTest` | Infra + Mockito | Mapeamento JPA, tradução de `DuplicateIdempotencyKeyException` e `saveDeliveryAttemptIfAbsent` |
| 12 | `dispatch-api` | `MicrometerDispatchMetricsAdapterTest` | Infra + Mockito | Registro e incremento dos `5` contadores customizados Micrometer/Prometheus |
| 13 | `dispatch-api` | `DispatchApiIntegrationTest` | **Testcontainers** | **PostgreSQL 17 + Redis 7** reais: Flyway `V1`–`V2`, outbox ACID `SKIP LOCKED`, `XADD` e consumo durável de outcomes |
| 14 | `delivery-worker` | `WorkerCleanArchitectureTest` | ArchUnit | Pureza de `domain`/`application` + Database-per-Service zero JPA/JDBC/Web (`3` regras) |
| 15 | `delivery-worker` | `RetryPolicyTest` | Unitário Domínio | Limites Full-Jitter `[0, min(cap, base * 2^attempt)]` e fronteira de `canRetry` |
| 16 | `delivery-worker` | `ProcessDispatchJobServiceTest` | Aplicação + Mockito | Dedupe pós-SMTP (`SENT` reemitido sem duplicar SMTP), agendamento de retry e roteamento DLQ |
| 17 | `delivery-worker` | `WorkerMaintenanceServicesTest` | Aplicação + Mockito | Orquestração de resgate de órfãos, promoção de retries vencidos e ciclo de heartbeat |
| 18 | `delivery-worker` | `StreamPayloadContractTest` | Contrato | Compatibilidade JSON bilateral com os payloads emitidos pelo `dispatch-api` |
| 19 | `delivery-worker` | `EmailWorkerLoopTest` | Infra + Mockito | Loop em platform thread não-daemon, drain de micro-batch no `SIGTERM` e `XGROUP DELCONSUMER` |
| 20 | `delivery-worker` | `RedisJobStreamAdapterTest` | Infra + Mockito | `XREADGROUP`, `XPENDING`/`XCLAIM`, promoção atômica `ZREM`, `MAXLEN ~`, ack de payload malformado e `DELCONSUMER` |
| 21 | `delivery-worker` | `WorkerMaintenanceSchedulerTest` | Infra + Mockito | Execução agendada de reclaim de órfãos, promoção de retries e heartbeats |
| 22 | `delivery-worker` | `MailpitSmtpTransportAdapterTest` | Infra + Mockito | Override de `Message-ID` determinístico, cabeçalhos `X-Correlation-ID` / `X-Postyard-*` e tratamento de `MailException` |
| 23 | `delivery-worker` | `DeliveryWorkerIntegrationTest` | **Testcontainers** | **Redis 7** real: bootstrap de consumer group (`MKSTREAM`), resgate `XPENDING`/`XCLAIM` e promoção atômica `ZREM` |

### Fluxo da Prova de Caos (`scripts/verify-chaos.sh`)
```bash
# Sobe --scale delivery-worker=3 (WORKER_CLAIM_IDLE_MS=5000), dispara 30 e-mails,
# mata um worker ativo no meio do lote (docker kill + docker rm -f) e valida:
#   DB SENT == 30/30  &&  DB DLQ == 0  &&  Mailpit inbox == 30/30
bash scripts/verify-chaos.sh
```

---

<a id="pt-33-appendix-e"></a>
## 33. Apêndice Técnico E — Pipeline CI/CD Pinado por SHA, Gate de LOC e Regras de Alerta PromQL

### Estágios do Pipeline CI/CD (`.github/workflows/ci.yml`)
1. **`hygiene-gate`:** executa `bash scripts/check-loc.sh` impondo `<= 500` linhas por arquivo em `services/`, `scripts/`, `.github/`, `docs/`, `compose.yaml` e `compose.override.yaml`.
2. **`verify-dispatch-api` e `verify-delivery-worker` (paralelo):** Java 21 Temurin + cache Maven, executando todos os `56` testes Surefire, `5` regras ArchUnit, Testcontainers (`PostgreSQL 17` + `Redis 7`) e gate `jacoco:check` (`>= 80%`), publicando relatórios JaCoCo.
3. **`container-security` (matriz):** builda ambas as imagens OCI Alpine JRE 21 (`UID/GID 1001:1001`) e executa `aquasecurity/trivy-action` pinada por SHA de commit (`exit-code: 1`, `severity: CRITICAL,HIGH`).
4. **`chaos-proof`:** executa `bash scripts/verify-chaos.sh` na stack Docker Compose com 3 workers (`30/30` no Mailpit com zero perda).

### Regras de Alerta PromQL Recomendadas (`/actuator/prometheus`)

```yaml
groups:
  - name: postyard-backend-alerts
    rules:
      - alert: PostyardDeadLetterSpike
        expr: increase(postyard_delivery_outcomes_total{outcome="DEAD_LETTER"}[5m]) > 0
        for: 1m
        labels:
          severity: warning
        annotations:
          summary: "Dead-letter email deliveries detected in Postyard"

      - alert: PostyardOutboxRelayStalled
        expr: increase(postyard_messages_dispatched_total[5m]) > 0 and increase(postyard_outbox_relayed_total[5m]) == 0
        for: 2m
        labels:
          severity: critical
        annotations:
          summary: "Messages accepted in PostgreSQL are not relaying to Redis Stream"

      - alert: PostyardHighRetryRate
        expr: |
          sum(rate(postyard_delivery_outcomes_total{outcome="RETRY_SCHEDULED"}[5m]))
          /
          clamp_min(sum(rate(postyard_delivery_outcomes_total[5m])), 0.001) > 0.25
        for: 3m
        labels:
          severity: warning
        annotations:
          summary: "Over 25% of email delivery attempts are entering Full-Jitter retry"
```

---

<a id="pt-34-appendix-f"></a>
## 34. Apêndice Técnico F — Blueprints de Código das Invariantes Centrais (Outbox, Full-Jitter, Dedupe Pós-SMTP & Monotonicidade)

### 1. Relay do Outbox Seguro em Queda Parcial (`OutboxRelayService.java`)
```java
@Override
public int relayPending(int batchSize) {
    int safeBatchSize = Math.max(1, batchSize);
    int relayed = transactionPort.executeInTransaction(() -> {
        List<OutboxEvent> batch = outboxRepository.claimUnpublishedBatch(safeBatchSize);
        int publishedCount = 0;
        for (OutboxEvent event : batch) {
            try {
                jobStreamPublisher.publish(event);
                outboxRepository.markPublished(event.id(), clock.instant());
                publishedCount++;
            } catch (RuntimeException ex) {
                if (publishedCount == 0) {
                    throw ex;
                }
                // Commit events already pushed to Redis while leaving the failing row unpublished for retry.
                break;
            }
        }
        return publishedCount;
    });
    if (relayed > 0) {
        metrics.recordOutboxRelayed(relayed);
    }
    return relayed;
}
```

### 2. Backoff Exponencial Full-Jitter (`RetryPolicy.java`)
```java
// Full-Jitter backoff random(0, min(cap, base * 2^(attempt - 1))) prevents synchronized retry storms.
public Duration computeDelay(int attemptNumber) {
    if (attemptNumber < 1) {
        throw new IllegalArgumentException("attemptNumber must be >= 1");
    }
    int exponent = Math.min(20, attemptNumber - 1);
    long multiplier = 1L << exponent;
    long exponential = baseDelayMs > Long.MAX_VALUE / multiplier ? maxDelayMs : baseDelayMs * multiplier;
    long ceiling = Math.min(maxDelayMs, exponential);
    double factor = Math.max(0.0, Math.min(1.0, randomUnit.getAsDouble()));
    long delayMs = Math.max(1L, Math.round(factor * ceiling));
    return Duration.ofMillis(delayMs);
}
```

### 3. Deduplicação Pós-SMTP e Reemissão de `SENT` (`ProcessDispatchJobService.java`)
```java
// If a previous worker crashed after SMTP succeeded but before XACK, skip duplicate send and re-emit SENT.
if (dedupePort.isAlreadySent(job.messageId(), job.attemptNumber())) {
    outcomePublisher.publish(DeliveryOutcome.sent(job, workerId, 0L, clock.instant()));
    jobStreamPort.acknowledge(record.streamRecordId());
    return;
}

outcomePublisher.publish(DeliveryOutcome.processing(job, workerId, clock.instant()));
emailTransport.send(job);
dedupePort.markSent(job.messageId(), job.attemptNumber());
outcomePublisher.publish(DeliveryOutcome.sent(job, workerId, durationMs, clock.instant()));
statsTracker.incrementProcessed();
jobStreamPort.acknowledge(record.streamRecordId());
```

### 4. Trava de Transição Monotônica (`Message.java`)
```java
// Monotonic transition guard: terminal SENT and older attempts never regress state under at-least-once delivery.
public boolean applyDeliveryOutcome(DeliveryOutcomeEvent outcome, Instant now) {
    if (this.status.isTerminal()) {
        return false;
    }
    if (outcome.attemptNumber() < this.attemptCount) {
        return false;
    }
    if (outcome.attemptNumber() == this.attemptCount
            && outcome.outcomeType() == DeliveryOutcomeType.PROCESSING
            && this.status != MessageStatus.QUEUED
            && this.status != MessageStatus.RETRY_SCHEDULED) {
        return false;
    }
    ...
}
```

---

<a id="pt-35-appendix-g"></a>
## 35. Apêndice Técnico G — Matriz de Tráfego de Rede, Integração Multi-Repo & Checklist de Prontidão

### Matriz de Tráfego Least-Privilege nas 3 Redes

| Container de Origem | Container de Destino | Rede | Porta / Protocolo | Permitido? |
|---|---|---|---|---|
| `postyard-frontend` (Nginx) | `dispatch-api` | `edge_net` (`postyard_edge_net`) | `8080/tcp` (HTTP/1.1 + SSE) | **Sim** |
| `dispatch-api` | `db` (PostgreSQL 17) | `db_net` (`internal: true`) | `5432/tcp` (JDBC) | **Sim** |
| `dispatch-api` | `queue` (Redis 7) | `queue_net` (`internal: true`) | `6379/tcp` (Streams + Hash) | **Sim** |
| `delivery-worker` (`1..N`) | `queue` (Redis 7) | `queue_net` (`internal: true`) | `6379/tcp` (Streams + ZSET) | **Sim** |
| `delivery-worker` (`1..N`) | `mailpit` | `queue_net` (`internal: true`) | `1025/tcp` (SMTP) | **Sim** |
| `delivery-worker` (`1..N`) | `db` (PostgreSQL 17) | *Nenhuma (isolado)* | `5432/tcp` | **Bloqueado pelo Docker** |
| `postyard-frontend` (Nginx) | `db` / `queue` | *Nenhuma (isolado)* | `5432` / `6379` | **Bloqueado pelo Docker** |
| Navegador do Host | `mailpit` | `edge_net` | `8025/tcp` (Web Inbox UI) | **Sim** |

### Checklist de Prontidão de Produção & Paridade Cross-Repo
- [x] **Arquitetura & Higiene:** 2 microserviços independentes (`dispatch-api` + `delivery-worker`), 5 regras ArchUnit, gate CI `<= 500 LOC/arquivo`, zero JAR compartilhado em runtime e código 100% em inglês.
- [x] **Durabilidade de Dados & Mensageria:** Flyway `V1`–`V2`, `ddl-auto: validate`, `open-in-view: false`, Transactional Outbox (`FOR UPDATE SKIP LOCKED`), expurgo fatiado em 500 linhas, Redis 7 AOF Streams (`MAXLEN ~`, `XPENDING`/`XCLAIM`, `XACK` pós-commit).
- [x] **Idempotência & Resiliência:** `Idempotency-Key` (`202`/`200`/`422`), marker pós-SMTP (`EX 300`) + `Message-ID` SMTP determinístico, retries Full-Jitter em `ZSET`, promoção atômica `ZREM`, drain gracioso `SIGTERM`, `XGROUP DELCONSUMER` seguro e prova de caos `SIGKILL` (`30/30`).
- [x] **Segurança & Alinhamento Multi-Repo:** `UID/GID 1001:1001` non-root, `read_only: true`, `cap_drop: [ALL]`, `no-new-privileges:true`, GitHub Actions pinadas por SHA, Trivy `0` `CRITICAL`/`HIGH`, borda same-origin e paridade 100% no fio com o **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** (`scripts/verify-e2e.sh`).
