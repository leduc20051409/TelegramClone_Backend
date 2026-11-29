# AGENTS.md - Project Instructions for AI Agents (TelegramClone)

## ALWAYS READ THESE FILES FIRST (when relevant to the task):
1. `.agents/rules/coding_conventions.md` → naming rules, formatting, layering, error handling
2. `.agents/rules/architecture_and_security.md` → layer boundaries, JWT, validation
3. `docs/project-overview.md` → system architecture & package layout
4. `docs/security.md` → JWT + Refresh Token rotation, CORS, authorization rules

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
- Tech stack: Java 21, Spring Boot 3.5, PostgreSQL 16, Redis 7, WebSocket/STOMP, JWT (`jjwt`), MapStruct
- Layering: `Controller` → `Service` (`I{Domain}Service` + `{Domain}Service`) → `Repository` (Layered Monolith + Internal Event-Driven)
- Avoid: direct database/WebSocket logic in controllers, broadcasting inside open `@Transactional`, god classes, cyclic dependencies
- Prefer: Java `record` for DTOs, `@Transactional` only in service layer (`readOnly = true` for queries), `ChatBroadcaster` + `AFTER_COMMIT` listeners for real-time events
- Testing: unit & slice tests with JUnit 5 + Mockito + Spring Boot Test

## When generating or suggesting code:
- Stick strictly to existing patterns — do not invent new ones
- Add Javadoc only for public APIs and interfaces
- Use clear, meaningful variable names (no abbreviations like `usr`, `req`, `resp`)
- Handle exceptions via `BusinessException` + `ErrorCode` + `GlobalExceptionHandler`

## Workflow for Non-Trivial Tasks (e.g., new feature, refactor, bug fix > 50 lines):
1. **Clarify & Plan First (Antigravity Planning Mode / Chat)** — For large or ambiguous features, clarify requirements and edge cases first (e.g., via `/grill-me`), then draft a plan using `/plan` (Antigravity Planning Mode / Artifact or directly in chat). Do **not** save files in `tasks/` unless the user explicitly asks to persist a plan in the repo.
   - Include in the plan:
     - Goal and acceptance criteria
     - Sequential checklist (`- [ ] Task 1`, ...) with files to touch and edge cases/risks
     - Relevant docs/modules referenced and required spec updates
   - End by asking the user to approve, edit, or reject the plan (`approve`, `edit: ...`, or `reject: ...`).
2. **Wait for Human Approval**
   - Do NOT edit or create code files until the user explicitly approves.
3. **Execute Approved Tasks & Spec-Sync Definition of Done (DoD)**
   - Implement step by step according to the approved plan, verify with relevant Maven tests (`.\mvnw.cmd test`), and report what changed.
   - **Spec-Sync DoD:** Any change to REST endpoints, DTO contracts, WebSocket events, or DB schema MUST update `docs/modules/chat-api.md` (or relevant `docs/modules/*.md`) and `docs/Schema.sql` within the same task, and stay coordinated with frontend `API_SCHEMA.md`.

Update this file whenever project conventions or workflows change.
