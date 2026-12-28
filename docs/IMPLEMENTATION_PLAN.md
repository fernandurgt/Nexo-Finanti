# Implementation Plan

**Baseline:** v0.3 — personal finance, intelligence, and protection  
**Rule:** each phase must produce a running, testable increment and evidence. Do not implement future infrastructure as decoration.

## Phase 0 — Product and architecture baseline

- Confirm the personal-finance domain and MVP boundary.
- Resolve account, transaction, transfer, correction, and balance semantics.
- Select identity/session strategy supporting passkeys, recovery, and revocation.
- Complete an initial threat model and privacy data-flow review.
- Define service contracts and ownership of financial truth.

**Exit gate:** approved domain invariants, threat model, API conventions, and schema decisions.

## Phase 1 — Java financial core

- Establish Java 21/Spring Boot build, modular package boundaries, PostgreSQL, and Flyway.
- Implement account creation and opening balance.
- Implement income/expense posting, pagination, and derived balance.
- Enforce ownership authorization, idempotency, audit, and safe error handling.
- Add unit tests, PostgreSQL Testcontainers integration tests, and architecture tests.

**Exit gate:** clean-checkout build and migrations; negative object-authorization tests; transactional/idempotency tests; no cross-user access.

## Phase 2 — Security foundation

- **Partial implementation:** the API accepts signed JWT access tokens from one deployment-configured HTTPS OIDC issuer, enforces an API-specific audience, and derives internal ownership from the exact validated issuer and subject. This is a resource-server boundary only; no provider or tenant has been selected or provisioned.
- **Database privilege hardening:** implemented and verified with PostgreSQL 17 Testcontainers. See ADR-0009. The local bootstrap and V6/V7 migration were executed and verified against the developer's persistent PostgreSQL database on 2026-12-23. Production migration-job wiring remains an operational follow-up item.
- Complete the user-facing identity architecture and integrate/configure the selected identity provider.
- Support passkeys/WebAuthn where feasible, MFA/recovery policy, session inventory and revocation.
- Add rate limiting, abuse controls, security events, safe notifications, secret handling, and privacy-safe logs.
- Test account recovery, session revocation, credential abuse, and access-control boundaries.

**Status:** in progress. The JWT validation and issuer/subject actor-mapping slice has automated cryptographic Bearer-token tests. The PostgreSQL runtime/migration role split is implemented and verified with PostgreSQL 17 Testcontainers. The local bootstrap and V6/V7 migration were verified against the developer's persistent PostgreSQL database on 2026-12-23 (schema v7, 10 non-internal triggers, migrator ownership, and no direct runtime EXECUTE on the V7 reversal function). Local Flyway execution is now separated from API startup; the backend receives only runtime credentials and disables automatic migration. Production migration-job wiring, RLS tenant isolation, passkeys, MFA/recovery, session lifecycle/revocation, abuse controls, provider configuration, privacy review, and external security review remain incomplete.

**Exit gate:** threat-model mitigations mapped to tests or operational controls; no unsupported anti-invasion claims. This gate is not complete.

## Phase 3 — Financial workflows

- **Implemented:** owner-scoped categories, income/expense posting, derived balances, date-filtered paginated history, and internal bookkeeping transfers with atomic paired postings. See ADR-0007.
- **Implemented and CI-verified:** full immutable transaction reversals for income/expense entries, with owner/account/currency/exact-amount validation, a required reason, idempotency, append-only audit, database-enforced one-reversal policy, and concurrent duplicate protection. GitHub Actions backend run #23 (`bb9a2b09946982c135ebf2fbc52607b1e6a07f5f`, 2026-12-23) passed: 55 tests, zero failures, zero errors, zero skips; PostgreSQL 17 migrations V1–V7, the PostgreSQL integration-report gate, Spotless, SpotBugs, and Gitleaks all passed. See ADR-0002 and ADR-0009.
- Add budgets and savings goals after their semantics are settled.
- Add statement import preview, parsing validation, duplicate candidates, explicit confirmation, idempotent processing, and reconciliation tests.

**Exit gate:** budget/goal and import workflows, reconciliation, and their financial invariants are implemented and verified against PostgreSQL.

## Phase 4 — Python analytics service

- Create a separately deployable FastAPI service with typed, versioned request/response contracts.
- Authenticate Java-to-Python calls and bind requests to authorized user scope.
- Implement deterministic cash-flow summaries and scenario simulations first.
- Add forecast methods only with evaluation criteria, representative data, uncertainty reporting, and reproducibility.
- Treat analytics service as read-only; it cannot write financial records.
- Before creating a separate runtime, verify that a real analytics capability warrants the operational boundary in [ADR-0003](architecture/ADR-0003-python-analytics-boundary.md); do not introduce Python solely to satisfy the stack.
- If no such capability exists, seek owner review of ADR-0003 before changing its accepted direction.

**Exit gate:** contract tests, authorization boundary tests, deterministic calculation tests, and reproducible analytics output.

## Phase 5 — AI assistant

- Add constrained natural-language interface over approved analytics operations.
- Keep the LLM away from direct database access and arbitrary tool/URL execution.
- Add prompt-injection tests, output validation, provider timeouts, cost/rate limits, privacy filters, and an evaluation set.
- Clearly label generated explanations and link them to the deterministic result and assumptions; distinguish facts, assumptions, and estimates.

**Exit gate:** assistant cannot trigger financial writes, leak another user's data, or invent unsupported numeric results in the evaluation suite.

## Phase 6 — Frontend and product experience

- Build the React/TypeScript dashboard around real APIs and explicit loading/empty/error states.
- Add account, transaction, budget, goal, forecast, and Security Center views incrementally.
- Apply accessibility, responsive layouts, localization, and privacy-conscious display defaults.

**Exit gate:** end-to-end flows work with real backend data; usability review covers critical journeys.

## Phase 7 — Quality, performance, and distributed evolution

- CI: build, unit/integration tests, formatting, static analysis, dependency audit, secret scanning, container checks.
- Observability: correlated structured logs, metrics, traces, health/readiness, and redaction.
- Benchmark API/database/Python paths with documented environment and workload.
- Profile JVM, SQL plans, connection pools, memory/GC, Python task execution, and network overhead.
- Add transactional outbox when reliable asynchronous publication is required.
- Introduce Kafka only when event volume, consumer independence, replay, or integration needs justify broker operations.
- Introduce Redis only for a measured cache, rate-limit, or coordination need with explicit invalidation and failure semantics.
- Validate horizontal scaling with multiple application instances and shared durable state before considering orchestration.

**Exit gate:** repeatable reports show measured baseline, bottlenecks, changes, and limitations.

## Portfolio evidence

Each important capability should leave an inspectable artifact: ADR, threat model, architecture tests, API contract, CI report, integration test, load-test script/report, dashboard, or incident/failure exercise.

Never claim production-scale capacity, penetration-test completion, or security effectiveness without evidence.
