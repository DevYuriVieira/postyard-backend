# Postyard Backend

[![Postyard Backend CI](https://github.com/DevYuriVieira/postyard-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/DevYuriVieira/postyard-backend/actions/workflows/ci.yml)

> **Production-Grade Event-Driven Microservices Platform for Asynchronous Email Dispatch** built with **Java 21**, **Spring Boot 4.2.1**, **Clean Architecture**, **Transactional Outbox**, **Redis 7 Streams (`XPENDING`/`XCLAIM`)**, **PostgreSQL 17**, **Mailpit**, and **Docker Compose V2** across **3 isolated Docker networks**.

Companion front-end repository: **[postyard-frontend](https://github.com/DevYuriVieira/postyard-frontend)** (Angular 22 100% TypeScript SFCs + Hardened Non-Root Alpine 3.24 / Nginx 1.30 Reverse Proxy).

---

## Engineering Standards

- **100% English:** Code, domain models, API routes, SQL schema, logs, UI copy, docs, and commits.
- **Independent Microservices (Zero Monolith, Database-per-Service):** `dispatch-api` and `delivery-worker` have independent `pom.xml`, independent multi-stage non-root `Dockerfile`, and zero shared runtime JARs. `delivery-worker` has zero database access and is isolated strictly on `queue_net`.
- **Enforced Clean Architecture & Clean Code:** `domain` <- `application` <- `infrastructure`, verified at build time by **ArchUnit** fitness tests.
- **Hard Code Hygiene Gates:** Maximum **500 lines of code per file** (enforced in CI) and **minimal comments** (self-documenting code; comments only for critical non-obvious invariants).

---

## Origin & Modernization Reference

Inspired by the capstone architecture (**Chapter 6: Multi-Container Email Sender with Scalable Workers**) from the classic **Curso de Docker** by **Cod3r** (*Juracy Filho & Leonardo Leitão*, v1.0, 2017).

| Dimension | Original Cod3r Apostila (2017) | Postyard Modernization (2026) |
| :--- | :--- | :--- |
| **Architecture** | Python 3.6 scripts (`Bottle` + `worker.py`) | **2 Independent Microservices** (`dispatch-api` + `delivery-worker`) in **Java 21 + Spring Boot 4.2.1 (Clean Architecture + ArchUnit)** |
| **Front-End & Edge** | Static HTML + `nginx:1.13` | **Angular 22 (100% TS SFCs · Zoneless Signals)** + **Hardened Non-Root Alpine 3.24 / Nginx 1.30** (UID `1001`, CSP, Rate Limit, `X-Correlation-ID`, Zero-Buffer SSE) |
| **Database & Consistency** | `postgres:9.6` + manual `init.sql` | **PostgreSQL 17** owned solely by `dispatch-api` + **Flyway** + **Transactional Outbox (`SKIP LOCKED`)** + optimistic locking (`@Version`) |
| **Messaging & Reliability** | `redis:3.2` (`RPUSH`/`BLPOP`) + `sleep(15)` | **Redis 7 Streams (`XREADGROUP`/`XACK`/`XPENDING`/`XCLAIM` + `MAXLEN ~`)** + **Full-Jitter Exponential Backoff** + **Post-SMTP Dedupe** + **DLQ Replay** + **Graceful `SIGTERM`** |
| **Observability & Errors** | Unstructured `print()` | **End-to-End `X-Correlation-ID`**, JSON logs, **RFC 9457 `ProblemDetail`**, `/actuator/prometheus`, live Worker Heartbeats |
| **Email Delivery** | Simulated console output | Real **SMTP delivery** with deterministic `Message-ID` captured in **Mailpit** (`:8025`) |
| **Docker & Security** | `docker-compose` v1, root containers | **Compose V2**, 3 isolated networks, `read_only`, `cap_drop: [ALL]`, `no-new-privileges`, `mem_limit`/`cpus`, **Trivy** CI + Chaos `docker kill` proof |

---

## Architecture Overview (3 Isolated Docker Networks)

```mermaid
flowchart LR
  User["Browser / Client"] -->|"HTTP :8088"| Nginx["postyard-frontend\n(Angular 22 + Hardened Nginx UID 1001)\nCSP + Rate Limit + X-Correlation-ID + SSE"]

  subgraph edge_net["Network: edge_net"]
    Nginx -->|"/api & /api/events"| API["dispatch-api\n(Spring Boot 4.2.1 · Clean Arch)"]
  end

  subgraph db_net["Network: db_net (internal · API & DB only)"]
    API -->|"ACID Messages + Outbox\n(FOR UPDATE SKIP LOCKED)"| PG[("PostgreSQL 17\nmessages · delivery_attempts · outbox_events")]
  end

  subgraph queue_net["Network: queue_net (internal)"]
    API -->|"XADD stream:jobs\nXREADGROUP stream:outcomes"| Redis[("Redis 7 (AOF)\nstream:jobs · stream:outcomes\nretry ZSET · dlq · dedupe · heartbeats")]
    Redis -->|"XREADGROUP + XCLAIM (30s)\nXADD stream:outcomes"| W1["delivery-worker-1"]
    Redis -->|"XREADGROUP + XCLAIM (30s)\nXADD stream:outcomes"| W2["delivery-worker-2"]
    Redis -->|"XREADGROUP + XCLAIM (30s)\nXADD stream:outcomes"| W3["delivery-worker-3"]
    W1 -->|"SMTP :1025"| Mailpit["Mailpit\n(SMTP Sink + Inbox UI :8025)"]
    W2 -->|"SMTP :1025"| Mailpit
    W3 -->|"SMTP :1025"| Mailpit
  end
```

---

## Repository Layout

```text
postyard-backend/
  services/
    dispatch-api/          # Microservice 1: HTTP/SSE, PostgreSQL owner, Outbox relay, Outcome consumer
    delivery-worker/       # Microservice 2: Headless SMTP worker (Redis Streams + Mailpit only)
  docs/
    ARCHITECTURE.md
    IMPLEMENTATION_PLAN.md
    adr/
  compose.yaml
  compose.override.yaml
  .env.example
```

---

## Core API Contract (`dispatch-api`)

| Method & Endpoint | Description |
| :--- | :--- |
| `POST /api/messages` | Queue a single email (`Idempotency-Key`, `X-Correlation-ID`, optional `simulateFailure`) |
| `POST /api/messages/batch` | Queue a batch of emails (`1..100`) to observe scaled worker distribution & chaos recovery |
| `GET /api/messages` | Paginated message list filterable by status (`QUEUED`, `PROCESSING`, `RETRY_SCHEDULED`, `SENT`, `DEAD_LETTER`) |
| `GET /api/messages/{id}` | Detailed message view including `correlationId`, `workerId`, and `delivery_attempts` audit trail |
| `POST /api/messages/{id}/replay` | Re-enqueue a `DEAD_LETTER` message via transactional outbox |
| `GET /api/workers` | Active scaled `delivery-worker` containers (`hostname`, last heartbeat, processed count) + stream/DLQ metrics |
| `GET /api/events` | Server-Sent Events (SSE) stream of live message transitions & worker heartbeats |
| `GET /actuator/health` | Readiness & liveness probes (`GET /actuator/prometheus` for metrics) |

---

## Quick Start (Docker Compose V2)

```bash
cp .env.example .env

# Start both microservices with 3 scaled delivery workers
docker compose up --build --scale delivery-worker=3

# Inspect real delivered emails in Mailpit: http://localhost:8025
# Prove crash recovery (SIGKILL one worker mid-batch and verify 30/30 emails land in Mailpit):
bash scripts/verify-chaos.sh

# Enforce <= 500 LOC per file hygiene gate locally:
bash scripts/check-loc.sh
```

---

## Documentation & ADRs

- [Architecture Specification](docs/ARCHITECTURE.md)
- [Pragmatic Implementation Plan](docs/IMPLEMENTATION_PLAN.md)
- [ADR-001: Docker 3-Network Segmentation & Container Hardening](docs/adr/ADR-001-docker-network-segmentation.md)
- [ADR-002: Independent Microservices Boundary & Clean Architecture](docs/adr/ADR-002-microservices-boundary-and-clean-architecture.md)
- [ADR-003: Transactional Outbox, Redis Streams (`XPENDING`/`XCLAIM`), Backoff & Idempotent Delivery](docs/adr/ADR-003-redis-queue-retry-backoff-dlq.md)
