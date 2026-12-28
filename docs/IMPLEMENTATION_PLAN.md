# Postyard Backend - Implementation Plan

Target stack: **Java 21**, **Spring Boot 4.2.1**, **Clean Architecture + ArchUnit**, **2 Independent Microservices** (`dispatch-api` + `delivery-worker`), **PostgreSQL 17**, **Redis 7 Streams**, **Mailpit**, **Docker Compose V2**.

**Non-Negotiable Engineering Rules:** 100% English · Clean Code & Clean Architecture (ArchUnit enforced) · Max 500 LOC per file (CI enforced) · Minimal comments (critical invariants only) · Zero monolith / zero shared runtime JAR.

## Phase 1: `services/dispatch-api` Microservice
- [x] Bootstrap `services/dispatch-api/pom.xml` (`spring-boot-starter-parent` `4.2.1`, Java 21, `webmvc`, `data-jpa`, `data-redis`, `validation`, `flyway`, `actuator`, `micrometer-registry-prometheus`, `postgresql`, `springdoc-openapi`, `archunit-junit5`, `test`, `testcontainers`).
- [x] Create Flyway migration `V1__create_postyard_schema.sql` (`messages` with `version` + `correlation_id`, `delivery_attempts` with `UNIQUE(message_id, attempt_number)`, `outbox_events` with partial index on `published_at IS NULL`).
- [x] Implement pure `domain` models & monotonic state machine + `application` use cases/ports (`DispatchMessageService`, `OutboxRelayService`, `DeliveryOutcomeService`, `ReplayDeadLetterService`, `ClusterQueryService`).
- [x] Implement `infrastructure`: JPA adapters (`FOR UPDATE SKIP LOCKED` outbox query), Redis Stream `XADD` publisher + durable `XREADGROUP` outcome consumer, REST controllers with `CorrelationIdFilter` + RFC 9457 `ProblemDetail` `GlobalExceptionHandler` + `SseEventController` (`/api/events`), and JSON structured logging.
- [x] Add multi-stage non-root `services/dispatch-api/Dockerfile` compatible with `read_only: true` + `tmpfs: [/tmp]`.

## Phase 2: `services/delivery-worker` Microservice
- [x] Bootstrap `services/delivery-worker/pom.xml` (`spring-boot-starter-parent` `4.2.1`, Java 21, `data-redis`, `mail`, `archunit-junit5`, `test` — zero JPA/PostgreSQL/Web dependencies, `web-application-type: none`).
- [x] Implement pure `domain` (`DispatchJob`, `DeliveryOutcome`, `RetryPolicy` with Full-Jitter exponential backoff) and `application` use cases/ports (`ProcessDispatchJobService`, `OrphanReclaimService`, `RetryPromotionService`, `HeartbeatService`).
- [x] Implement `infrastructure`: Redis Stream `XREADGROUP` / `XACK` consumer loop with graceful `SIGTERM` drain (`@PreDestroy`) and idle consumer pruning, `XPENDING`/`XCLAIM` orphan reclaimer (`30s` idle), Redis post-SMTP `SET EX 300` dedupe marker with `SENT` re-emission, `ZSET` retry promoter, `XADD` outcome & DLQ publisher, container `HOSTNAME` heartbeat, JSON MDC logs (`correlationId`), and `JavaMailSender` SMTP adapter with deterministic `Message-ID` targeting Mailpit `:1025`.
- [x] Add multi-stage non-root `services/delivery-worker/Dockerfile` compatible with `read_only: true` + `tmpfs: [/tmp]`.

## Phase 3: Verification, ArchUnit, Chaos Proof & CI
- [x] Add **ArchUnit** fitness tests in both services verifying `domain` and `application` have zero framework imports.
- [x] Write JUnit 5 unit tests (monotonic transitions, Full-Jitter bounds, idempotent replay, consumer dedupe) + JSON contract tests + Testcontainers integration tests (PostgreSQL 17 + Redis 7).
- [x] Add reproducible chaos verification script (`scripts/verify-chaos.sh`): start `--scale delivery-worker=3`, dispatch 30-email batch, run `docker kill` on one active worker mid-flight, verify `XPENDING`/`XCLAIM` recovers every orphan job and 30/30 emails land in Mailpit with zero loss.
- [x] Add `.github/workflows/ci.yml`: Maven tests + ArchUnit + JaCoCo + automated `<= 500 LOC/file` check + Docker builds + Trivy OCI scans.
