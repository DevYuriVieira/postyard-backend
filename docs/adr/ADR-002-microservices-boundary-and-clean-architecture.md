# ADR-002: Independent Microservices Boundary & Enforced Clean Architecture

- **Status:** Accepted
- **Date:** 2026-12-25
- **Context:** Postyard separates HTTP/SSE ingestion and persistence from horizontally scalable SMTP delivery. We need strict service decoupling without building a distributed monolith or bloated infrastructure.

## Decision

Implement **two independent Spring Boot 4.2.1 microservices** under **ArchUnit-enforced Clean Architecture**:

1. **`services/dispatch-api`**:
   - Independent `pom.xml`, independent multi-stage `Dockerfile`, sole owner of PostgreSQL 17 (`messages`, `delivery_attempts`, `outbox_events`), responsible for REST ingestion, `Idempotency-Key`, Transactional Outbox relay, consuming durable delivery outcomes, RFC 9457 `ProblemDetail` errors, Prometheus metrics, and SSE streaming.
2. **`services/delivery-worker`**:
   - Independent `pom.xml` (zero JPA, zero JDBC, zero embedded web server), independent multi-stage `Dockerfile`, horizontally scaled with `docker compose up --scale delivery-worker=3`.
   - Consumes self-contained JSON `DispatchJob` records from Redis Streams, performs SMTP delivery against Mailpit, handles Full-Jitter retries and DLQ routing, and emits durable JSON outcome events back to `dispatch-api`.
3. **Enforced Code Hygiene & Architecture Governance:**
   - **ArchUnit** verifies at build time that `domain` and `application` never import `org.springframework.*` or `jakarta.persistence.*`.
   - **Zero shared runtime JAR** between microservices (JSON stream contracts are validated by dedicated contract tests).
   - **100% English**, **CI-enforced max 500 LOC per file**, and **minimal comments** (critical non-obvious invariants only).

## Consequences

- **Positive:** True Database-per-Service isolation, lean worker containers with minimal memory footprint, machine-verified Clean Architecture boundaries, and independent scaling/deployment.
- **Trade-off:** Message state transitions converge asynchronously across Redis Streams (milliseconds), protected by monotonic state transitions and `@Version` optimistic locking.
