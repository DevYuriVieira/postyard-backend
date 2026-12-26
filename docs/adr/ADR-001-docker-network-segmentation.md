# ADR-001: Docker 3-Network Segmentation & Production Container Hardening

- **Status:** Accepted
- **Date:** 2026-12-25
- **Context:** Inspired by Chapter 6 of the Cod3r Docker Course (3 isolated networks: `web`, `banco`, `fila`), modernized for Docker Compose V2 and production-grade runtime container hardening.

## Decision

1. **Three Explicit Networks (Strict Least-Privilege Topology):**
   - `edge_net` (`name: postyard_edge_net`): shared bridge between `postyard-frontend` (Nginx reverse proxy), `dispatch-api`, and `mailpit` Web UI (`:8025`).
   - `db_net` (`internal: true`): isolates `db` (PostgreSQL 17) **exclusively** for `dispatch-api`. `delivery-worker` is not attached to `db_net` and holds zero database credentials.
   - `queue_net` (`internal: true`): connects `dispatch-api`, scaled `delivery-worker` replicas, `queue` (Redis 7), and `mailpit` SMTP (`:1025`).
2. **Zero Exposed Data Ports in Base `compose.yaml`:**
   - Neither PostgreSQL (`5432`) nor Redis (`6379`) publish host ports in `compose.yaml`; local developer bindings exist solely in `compose.override.yaml`.
3. **Runtime Container Hardening:**
   - Multi-stage Dockerfiles running under a dedicated non-root `USER`.
   - Application containers (`dispatch-api`, `delivery-worker`) enforce `read_only: true`, `tmpfs: [/tmp]`, `cap_drop: [ALL]`, `security_opt: [no-new-privileges:true]`, and explicit memory/CPU ceilings (`mem_limit`, `cpus`).
   - Deterministic startup via native `healthcheck` and `depends_on: condition: service_healthy`.

## Consequences

- **Positive:** Enforces Database-per-Service at the network layer, minimizes blast radius if a container is compromised, prevents noisy-neighbor resource exhaustion, and removes startup races.
- **Trade-off:** JVM temp directories must explicitly target `/tmp` (provided via `tmpfs`), and host inspection of DB/Redis relies on `compose.override.yaml` or `docker compose exec`.
