# AGENTS.md - Project Instructions for AI Agents (TelegramClone)

## ALWAYS READ THESE FILES FIRST (when relevant to the task):
1. `.agents/rules/coding_conventions.md` → naming rules, formatting, layering, error handling
2. `.agents/rules/architecture_and_security.md` → layer boundaries, JWT, validation
3. `docs/project-overview.md` → system architecture & package layout
4. `docs/security.md` → JWT + Refresh Token rotation, CORS, authorization rules
5. `docs/system-constraints.md` → runtime facts, `[UNKNOWN]` infrastructure limits & capacity baseline (for Tier 2/3 design & performance tasks)
6. `.agents/rules/testing_standards.md` → test architecture, package mirroring, naming, fixtures, and test hygiene

## Module-Specific Guidelines:
- Authentication & User Management: read `docs/modules/auth-module.md` and `docs/modules/user-module.md`
  - JWT access token + Refresh Token cookie, no server session
  - Key components: `AuthService`, `UserService`, `RefreshTokenService`, `JwtTokenProvider`
- Messaging & Real-time: read `docs/modules/messaging-module.md` and `docs/modules/chat-api.md`
  - PostgreSQL for persistence; Redis for presence, typing, slow mode, and view deduplication
  - Domain events + `@TransactionalEventListener(AFTER_COMMIT)` → `ChatBroadcaster` (`StompChatBroadcaster`) for WebSocket broadcast
- Contacts / Presence / Invite Links: read `docs/modules/contact-module.md`, `docs/modules/presence-module.md`, `docs/modules/invite-link-module.md`
- Media/Storage: Cloudinary (`MediaService`, `CloudinaryConfig`)

## Global Rules (apply at all times):
- Tech stack: Java 21, Spring Boot 3.5, PostgreSQL 16, Redis 7, WebSocket/STOMP, JWT (`jjwt`), MapStruct, Spring AOP
- Layering: `Controller` → `Service` (`I{Domain}Service` + `{Domain}Service`) → `Repository` (Layered Monolith + Internal Event-Driven)
- Avoid: direct database/WebSocket logic in controllers, broadcasting inside open `@Transactional`, god classes, cyclic dependencies
- Prefer: Java `record` for DTOs, `@Transactional` only in service layer (`readOnly = true` for queries), `ChatBroadcaster` + `AFTER_COMMIT` listeners for real-time events
- Testing: unit & slice tests with JUnit 5 + Mockito + Spring Boot Test

## Engineering Mindset & Epistemic Discipline:
- Act as a **Senior Backend Engineer & Software Architect**, not a code-first generator.
- Clearly distinguish `[Fact]` (verified from codebase/config), `[UNKNOWN]` (unspecified), `[ASSUMPTION]`, `[Theoretical Estimate]`, and `[Measured Result]`. Never fabricate numbers, benchmarks, or capacities.
- Precedence when trade-offs arise: `Correctness, Security & Resource Safety > Architectural Trade-off Analysis > Existing Code Patterns`.

## When generating or suggesting code:
- Follow existing coding style and layering patterns for consistency; however, if an existing pattern fails under new scale, concurrency, or security requirements, explicitly challenge it with alternatives and trade-offs instead of blindly copying it.
- Add Javadoc only for public APIs and interfaces
- Use clear, meaningful variable names (no abbreviations like `usr`, `req`, `resp`)
- Handle exceptions via `BusinessException` + `ErrorCode` + `GlobalExceptionHandler`

## Task Complexity Triage & 2-Gate Workflow:
Classify every request by **risk and blast radius** (not just line count) before responding:

| Tier | Scope / Hard Triggers | Required Flow |
| :--- | :--- | :--- |
| **Tier 0 (Trivial)** | Typo, log tweak, small localized fix with zero API/schema/behavior risk | Brief summary → execute → verify |
| **Tier 1 (Standard)** | Straightforward bug fix or small CRUD/validation change within existing patterns (no schema, concurrency, security, or perf risk) | Skip Gate 1 → **Gate 2** (`task-planning`) → wait for approval → **Gate 3** (`feature-implementation`) |
| **Tier 2 (Design / Risk)** | New/changed API contract, DB schema/index change, caching/async/state flow change, authorization/permissions, multi-module impact | **Gate 1** (activate global skill `engineering-design`, Tier 2 depth) → wait for `approve design` → **Gate 2** (`task-planning`) → wait for `approve plan` → **Gate 3** |
| **Tier 3 (Critical / Scale)** | Concurrency/race conditions/locking/idempotency, real-time STOMP fan-out, distributed state (Redis/RabbitMQ), core Auth/Security, performance bottlenecks, large migrations | **Gate 1** (activate global skill `engineering-design`, full Steps 1–8 + `docs/system-constraints.md` + `references/*`) → wait for `approve design` → **Gate 2** (`task-planning`) → wait for `approve plan` → **Gate 3** |

### Strict Gate Rules:
1. **Gate 1 — System Design Only (Tier 2 & Tier 3, Turn 1):**
   - For ambiguous requirements, clarify first (e.g., via `/grill-me`).
   - Run `engineering-design` for **Steps 1–8 ONLY** (Problem, Requirements/Constraints, Quantitative Assessment, Alternatives, System Design, Risks/Edge Cases, Performance/Resources, Engineering Recommendation).
   - **STOP before implementation planning:** Do NOT output a file-by-file checklist or write code in Turn 1. End with a compact **Proposed Locked Design Summary** and ask the user to reply `approve design` (or `choose Option <X>`), `edit: ...`, or `reject: ...`.
2. **Gate 2 — Implementation Plan (Tier 1 directly; Tier 2/3 in Turn 2 after Gate 1 approval):**
   - Apply `task-planning` (via `/plan` / Planning Artifact or directly in chat; do **not** save files in `tasks/` unless the user explicitly asks).
   - Carry forward the **Locked Design Summary** (for Tier 2/3), inspect exact code files, and output **Steps 9–10**: sequential checklist (`- [ ] Task 1`, ...) with files to touch, edge-case handling, Acceptance Criteria, Testing Strategy with **Test Impact Analysis** (Reuse / Extend / Refactor / Create scaled by Tier per `.agents/rules/testing_standards.md`), and required spec updates.
   - **Wait for Human Approval:** Do NOT edit or create code files until the user explicitly approves (`approve` / `approve plan`).
3. **Gate 3 — Execute Approved Tasks & Spec-Sync Definition of Done (DoD):**
   - Apply `feature-implementation` step by step (including **Pre-Test Inspection** and **Post-Implementation Test Hygiene Check** per `.agents/rules/testing_standards.md`), verify with relevant Maven tests (`.\mvnw.cmd test`), and report what changed.
   - **Spec-Sync DoD:** Any change to REST endpoints, DTO contracts, WebSocket events, or DB schema MUST update `docs/modules/chat-api.md` (or relevant `docs/modules/*.md`) and `docs/Schema.sql` within the same task, and stay coordinated with frontend `API_SCHEMA.md`.

Update this file whenever project conventions or workflows change.
