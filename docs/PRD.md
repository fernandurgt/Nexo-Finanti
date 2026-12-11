# Product Requirements Document

**Version:** 0.1  
**Status:** Draft for review  
**Product:** Nexo Finance Platform (provisional)

## 1. Context and problem

People coordinating a shared financial goal need a common record of the goal, its members, recorded contributions, progress, and corrections. The MVP provides planning and record keeping only; it does not process or verify payments.

This project must demonstrate backend engineering fundamentals: domain modeling, relational integrity, transactional correctness, authorization, idempotency, automated testing, and evidence-based performance work.

## 2. Goals

1. Users can create groups and shared goals.
2. Authorized members can record contributions against goals.
3. Goal progress is derived from valid ledger entries.
4. Confirmed entries remain immutable; corrections are explicit.
5. Group and object-level authorization is enforced server-side.
6. Retried writes do not create duplicate entries.
7. Critical behavior is covered by automated tests, including concurrency tests.

## 3. Non-goals

- Holding, transferring, receiving, or custody of money.
- Bank connectivity, Open Banking, payment initiation, or card processing.
- Investment, credit, tax, or regulated financial advice.
- Full personal budgeting or expense management.
- Microservices, Kafka, Redis, Kubernetes, or AI-driven financial decisions without a justified later need.

## 4. Working personas

- **Group creator:** creates a group, manages membership, and defines goals.
- **Group member:** views authorized group information and records permitted contributions.
- **Maintainer:** operates the service and reviews audit events.

These personas are assumptions requiring user validation.

## 5. Core journeys

1. An authenticated user creates a group and becomes its owner.
2. The owner adds members through a controlled flow.
3. An authorized member creates a goal with name, target amount, EUR currency, and optional target date.
4. An authorized member records a contribution.
5. The system derives progress from ledger entries.
6. A mistake is corrected by a compensating entry; the original remains visible.

## 6. Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| FR-01 | Create a group; creator becomes owner. | Must |
| FR-02 | Owner can add a member. | Must |
| FR-03 | Members can view authorized group data. | Must |
| FR-04 | Authorized member can create a goal. | Must |
| FR-05 | Authorized member can record a positive contribution. | Must |
| FR-06 | Progress is derived; clients cannot set balances. | Must |
| FR-07 | Confirmed ledger entries cannot be edited or deleted. | Must |
| FR-08 | Authorized correction creates a compensating entry with a reason. | Must |
| FR-09 | Write operations support idempotency keys. | Must |
| FR-10 | Security-relevant actions generate audit events. | Must |
| FR-11 | Authorized ledger history is paginated. | Should |
| FR-12 | Goal completion is derived from progress and target. | Should |

## 7. Business rules

- Use Java `BigDecimal` and PostgreSQL `NUMERIC`; never use binary floating point for money.
- Every amount has an explicit currency. MVP supports EUR only.
- Goal target and contribution magnitude must be positive.
- A goal belongs to exactly one group.
- Every ledger entry has an authenticated actor.
- Access to a group, goal, or entry requires server-verified authorization.
- Confirmed entries are immutable; corrections use compensating entries.
- Progress is derived from eligible ledger entries, not independently mutable.
- A contribution record is not proof of a real-world payment.
- Membership removal must not erase historical attribution.
- State changes and their audit records commit atomically.

## 8. Non-functional requirements

### Correctness
- Transactional writes persist all required domain and audit data atomically.
- Concurrent writes cannot lose accepted entries.
- Idempotent retries cannot create duplicates.

### Security
- Authentication for protected operations.
- Deny-by-default, least privilege, and object-level authorization.
- Validate at API and domain boundaries.
- Secrets are externalized and never committed.
- Logs must not contain secrets or unnecessary personal data.

### Reliability
- Versioned, reproducible database migrations.
- Explicit health/readiness behavior.
- Stable client errors without stack traces or sensitive internals.

### Performance
No throughput or latency claim is made in v0.1. Establish targets only after a working vertical slice and reproducible test environment exist. Optimize based on profiling, query plans, and repeatable load tests.

## 9. Acceptance criteria

### Groups and authorization
- Creating a group makes the creator its owner.
- A non-member cannot access protected group resources.
- A member without management permission cannot add members.

### Goals
- A valid positive EUR target can be saved by an authorized member.
- Invalid amounts or unsupported currencies fail without partial persistence.

### Ledger
- A valid authorized contribution creates exactly one entry.
- Same idempotency key and same request returns the original outcome.
- Same key with a different payload is rejected as a conflict.
- Confirmed entries cannot be updated or deleted.
- A correction creates a new entry referencing the original; the original is unchanged.

### Concurrency and audit
- Concurrent accepted requests are each represented exactly once.
- Derived progress equals the sum of eligible ledger effects.
- A successful state change and its audit event commit atomically.
- PostgreSQL integration tests verify transaction and concurrency behavior.

## 10. MVP release gate

- Clean database can be created entirely by migrations.
- Authorization negative tests pass.
- Ledger, correction, idempotency, and audit tests pass.
- PostgreSQL integration tests cover concurrency.
- CI runs formatting/static checks and tests.
- Setup works from a clean checkout.

## 11. Open product decisions

1. Is the first use case family, friends, shared housing, or another group type?
2. Can any member record a contribution, or only the contributor?
3. Is a contribution planned or reported? Current assumption: reported planning record, not payment confirmation.
4. Can a goal target change after ledger activity?
5. What can removed members see in historical records?
6. Can ownership be transferred?
