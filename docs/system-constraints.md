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
| Hibernate DDL Strategy | `validate` (prod), `update` (dev) | `application-prod.yml`, `application-dev.yaml` |
| Large Channel Topic Threshold | `> 1000` active members switches from `/user/queue/chat` to `/topic/channels/{id}` | `StompChatBroadcaster.java` |

---

## 2. Infrastructure & Resource Limits

*(Fill in actual deployment values; do not treat framework defaults as tuned production limits.)*

| Component | Parameter | Configured / Actual Value | Notes |
| :--- | :--- | :--- | :--- |
| **Deployment Topology** | App instance count & scaling model | `[UNKNOWN]` | Single node vs multi-instance (note: in-memory simple STOMP broker vs external broker relay) |
| **App Server** | CPU (vCPU) | `[UNKNOWN]` | — |
| **App Server** | RAM | `[UNKNOWN]` | — |
| **App Server** | Disk & IOPS | `[UNKNOWN]` | — |
| **App Server** | Network bandwidth | `[UNKNOWN]` | — |
| **JVM** | Heap (`-Xms` / `-Xmx`) & GC | `[UNKNOWN]` | Not explicitly configured in repo |
| **Web Server (Tomcat)** | `server.tomcat.threads.max` / `max-connections` | `[UNKNOWN]` | Currently unset in `application*.yaml` (uses Spring Boot defaults) |
| **DB Pool (HikariCP)** | `spring.datasource.hikari.maximum-pool-size` | `[UNKNOWN]` | Currently unset in `application*.yaml` (uses HikariCP default `10`) |
| **PostgreSQL** | CPU / RAM / Storage limit | `[UNKNOWN]` | — |
| **PostgreSQL** | `max_connections` / `shared_buffers` | `[UNKNOWN]` | Currently unset in `docker-compose.yml` |
| **Redis** | RAM / `maxmemory` / eviction policy | `[UNKNOWN]` | Currently unset in `docker-compose.yml` |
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
| *(none yet)* | — | — | — |
