# System Constraints & Capacity Baseline (Template)

> **Purpose:** Canonical baseline of infrastructure limits, runtime configuration, workload targets, and empirical measurements for quantitative and architectural analysis in `TelegramClone`.
>
> **Strict Epistemic Rules:**
> - **Do NOT invent or assume server specs, user scale, or benchmark numbers.**
> - `[Fact]` — Verified directly from repository source code, `application*.yaml`, or `docker-compose.yml`.
> - `[UNKNOWN]` — Not yet defined, configured, or measured. Fill in with real values when available.
> - `[ASSUMPTION]` — Temporary working assumption used strictly for hypothetical analysis; must be confirmed by the owner.
> - Always distinguish **`Target`** (desired requirement/SLO), **`Estimate`** (formula-derived theoretical estimate), and **`Measured Result`** (observed from profiling, load testing, or production monitoring).

---

## 1. Verified Codebase & Runtime Facts (`[Fact]`)

| Parameter | Verified Value | Source |
| :--- | :--- | :--- |
| Runtime & Framework | Java 21, Spring Boot 3.5+ | `pom.xml`, `docs/project-overview.md` |
| Primary Database | PostgreSQL 16 (`postgres:16-alpine`) | `docker-compose.yml` |
| Cache / Real-time Store | Redis 7 (`redis:7-alpine`) | `docker-compose.yml` |
| Media Storage | Cloudinary | `application-prod.yml` |
| Real-time Transport | WebSocket + STOMP (SockJS fallback) | `docs/modules/chat-api.md` |
| Multipart Upload Limit | `max-file-size = 50MB`, `max-request-size = 50MB` | `src/main/resources/application.yaml` |
| Access Token TTL | `15 minutes` (`900000 ms`, configurable via `JWT_ACCESS_EXPIRATION`) | `src/main/resources/application.yaml` |
| Refresh Token TTL | `7 days` (`604800000 ms`, configurable via `JWT_REFRESH_EXPIRATION`) | `src/main/resources/application.yaml` |
| Hibernate DDL Strategy | `validate` (both dev & prod), managed by Flyway (`V1–V3`) | `application.yaml`, `application-dev.yaml`, `application-prod.yml` |
| DB Migrations & Extensions | Flyway (`baseline-on-migrate=true`, `baseline-version=1`, `postgresql.transactional-lock=false`), `pg_trgm` GIN + `CONCURRENTLY` partial indexes (`V3`) | `src/main/resources/db/migration/` |
| STOMP Auth DB Check | `userRepository.existsById` verified once at `CONNECT`; `0` DB queries on `SEND` frames | `StompAuthChannelInterceptor.java` |
| Observability | Spring Boot Actuator (`health,info,metrics`) bound to `127.0.0.1:8081` (`dev` & `prod`); PostgreSQL `pg_stat_statements` + `log_min_duration_statement=200ms` | `application*.yaml`, `SecurityConfig.java`, `docker-compose.yml` |
| Large Channel Topic Threshold | `> 1000` active members switches from `/user/queue/chat` to `/topic/channels/{id}` | `StompChatBroadcaster.java` |
| Notification Queue & Batching | `@Async` after-commit dispatch (`NotificationEventListener`), Redis collapse lock (10s), FCM multicast batch `500` | `application.yaml`, `NotificationPushService.java` |
| Notification Worker Isolation | Spring Boot native `spring.task.execution.pool` (`core=2`, `max=4`, `queue=100`); DB read closed before Redis/FCM I/O | `application.yaml`, `NotificationPushService.java` |
| Performance Profiling (AOP) | `@LogExecutionTime` + `PerformanceLoggingAspect` (default `200ms`; `saveMessage` `100ms`, `getMessageHistory`/`syncMessages` `150ms`, `uploadFile` `1000ms`; `DEBUG` in dev) | `PerformanceLoggingAspect.java`, `MessageService.java`, `MediaService.java`, `application-dev.yaml` |

---

## 2. Infrastructure & Resource Limits

*(Fill in actual deployment values; do not treat framework defaults as tuned production limits.)*

| Component | Parameter | Configured / Actual Value | Notes |
| :--- | :--- | :--- | :--- |
| **Deployment Topology** | App instance count & scaling model | Single shared VPS (~2 GB RAM) `[Fact]` | App + PostgreSQL 16 + Redis 7 co-located on 1 host (`docker-compose.yml`) |
| **App Server** | CPU (vCPU) | `[UNKNOWN]` | `[ASSUMPTION]` 1–2 vCPU |
| **App Server** | RAM | ~2 GB total VPS RAM `[Fact]` | Shared across OS, JVM, PostgreSQL, Redis |
| **App Server** | Disk & IOPS | `[UNKNOWN]` | — |
| **App Server** | Network bandwidth | `[UNKNOWN]` | — |
| **JVM** | Heap (`-Xms` / `-Xmx`) & GC | `-Xms256m -Xmx576m` (`JAVA_TOOL_OPTIONS`) | Configured in `docker-compose.yml` (~850–950 MB total RSS budget) |
| **Web Server (Tomcat)** | `server.tomcat.threads.max` / `max-connections` | Spring Boot defaults | `[UNKNOWN]` tuned cap |
| **DB Pool (HikariCP)** | `spring.datasource.hikari.maximum-pool-size` | `10` (`DB_POOL_MAX_SIZE`, `min-idle=2`, timeout `5000ms`) | `application.yaml`; notification worker capped at 1–2 connections |
| **PostgreSQL** | CPU / RAM / Storage limit | `shared_buffers=256MB`, `work_mem=4MB` | Configured in `docker-compose.yml` (~350–400 MB budget) |
| **PostgreSQL** | `max_connections` | `30` | Configured in `docker-compose.yml` |
| **Redis** | RAM / `maxmemory` / eviction policy | `160mb` / `volatile-lru` / `appendonly yes` | Configured in `docker-compose.yml` (`volatile-lru` protects `notif:due` ZSET without TTL) |
| **RabbitMQ / Mail** | Queue limits / SMTP provider rate limits | `[UNKNOWN]` | — |
| **Cloudinary** | Storage / bandwidth / upload quota | `[UNKNOWN]` | — |

---

## 3. Workload & Scale Profile

*(Keep `Target`, `Estimate`, and `Measured Result` strictly separate.)*

| Metric | Target | Estimate (`[Theoretical Estimate]`) | Measured Result |
| :--- | :--- | :--- | :--- |
| Registered users (total) | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| MAU / DAU | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Peak concurrent online users | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Peak concurrent WebSocket sessions | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Avg / Peak HTTP REST RPS | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Avg / Peak messages sent per second | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Peak outbound STOMP fan-out frames/sec | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Avg / Max group size (members) | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Avg / Max channel size (subscribers) | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Media uploads/day & avg file size | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |
| Message & media retention period | `[UNKNOWN]` | `[UNKNOWN]` | `[UNKNOWN]` |

---

## 4. Non-Functional Targets (SLO / Reliability / Security)

| Dimension | Target | Measured Result | Notes |
| :--- | :--- | :--- | :--- |
| REST API Latency (P50 / P95 / P99) | `[UNKNOWN]` | `[UNKNOWN]` | — |
| Real-time Message Delivery Latency (P95 / P99) | `[UNKNOWN]` | `[UNKNOWN]` | — |
| Availability / Uptime SLO | `[UNKNOWN]` | `[UNKNOWN]` | — |
| Error Rate Budget | `[UNKNOWN]` | `[UNKNOWN]` | — |
| Recovery Point Objective (RPO) | `[UNKNOWN]` | `[UNKNOWN]` | Backup frequency & WAL archiving `[UNKNOWN]` |
| Recovery Time Objective (RTO) | `[UNKNOWN]` | `[UNKNOWN]` | — |

---

## 5. Working Assumptions Log (`[ASSUMPTION]`)

*(Record any temporary assumptions explicitly agreed upon with the project owner during design reviews so they remain visible and revisitable.)*

| Date | Context / Feature | Assumption (`[ASSUMPTION]`) | Status (Unverified / Confirmed / Replaced) |
| :--- | :--- | :--- | :--- |
| 2026-12-04 | Notification System (v2) | Shared VPS runs 1–2 vCPU, ~2 GB RAM; safe capacity envelope ~1K–3K DAU (upper ~5K DAU) with FCM multicast, 40 msg/DAU/day, avg fan-out ~33, ~5% offline push conversion | Confirmed (2GB shared VPS, FCM, HTTPS, message-only) / Scale metrics Unverified until load-tested |
