# Domain Model

**Version:** 0.3 — proposed personal-finance domain  
**Status:** Domain baseline; the implemented backend slices cover accounts, categories, income/expense transactions, full reversals, and paired internal transfers

## 1. Design principles

- Financial facts are authoritative and auditable.
- Balances and summaries are derived, not client-controlled fields.
- Posted transactions are corrected through explicit compensating records.
- A transfer is a paired movement, not income plus expense.
- Planning constructs reference financial facts; they do not duplicate them.
- Every financial resource is owned by an authenticated user and protected by object-level authorization.
- Analytics is derived from an authorized, versioned data contract.
- AI is read-only and never becomes the source of financial truth.

## 2. Core entities

### User
The current API derives its internal `ActorId` deterministically from the exact, case-sensitive issuer and subject (`iss`, `sub`) of a validated JWT using SHA-256 over length-prefixed UTF-8 values. Email, username, and display name are not ownership identifiers. This mapping is scoped to one configured trusted issuer and is not an identity-link record. Multi-provider linking, provider changes, and account migration require an explicit internal identity-link model and migration policy. Credential secrets remain with the identity provider; interactive login, recovery, and session lifecycle are not implemented in the API slice.

### FinancialAccount
Fields: id, owner_user_id, name, account_type, currency, opening_balance, opened_on, status, timestamps. Candidate account types: CURRENT, SAVINGS, CASH, CREDIT_CARD. Credit-card semantics require a liability model decision before enabling. Opening balance is a baseline fact. Each account is owned by exactly one user in MVP.

Initial EUR monetary values use `BigDecimal` and PostgreSQL `NUMERIC`, normalized to scale 2 only when that conversion is exact. Non-zero precision beyond two fractional digits is rejected; no monetary value is silently rounded. Opening balances may be negative; posted transaction magnitudes must be positive. REST monetary values use JSON decimal strings without exponent notation, and responses use canonical strings with exactly two fractional digits.

### FinancialTransaction
Fields: id, owner_user_id, account_id, transaction_type, amount, currency, occurred_on, description, category_id, optional reversal_of_id and transfer_id, created_at.

Types: INCOME, EXPENSE, TRANSFER_IN, TRANSFER_OUT, REVERSAL. Amounts are positive magnitudes plus explicit type; calculation maps type to signed effect. PostgreSQL triggers reject ordinary UPDATE, DELETE, and TRUNCATE operations on posted transactions. These triggers are not tamper-proof: the migration owner or bootstrap superuser can alter or remove them. Runtime/migration role separation is implemented and verified through PostgreSQL 17 Testcontainers in ADR-0009; local bootstrap execution and production migration-job separation remain operational follow-up items. Each transfer leg references its transfer aggregate. Pending/import-preview records are not authoritative financial facts.

### Transfer
Fields: id, owner_user_id, source_account_id, destination_account_id, amount, currency, occurred_on, description, created_at. A transfer is an internal bookkeeping record of a movement the user already performed outside NexoFinanti; it never initiates or verifies payment. It posts immediately as exactly two immutable transaction legs: TRANSFER_OUT from the source and TRANSFER_IN to the destination. PostgreSQL triggers reject ordinary UPDATE, DELETE, and TRUNCATE operations on transfer aggregates. Both legs share the transfer ID, owner, amount, EUR currency, date, and description. Source and destination are distinct accounts belonging to the same authenticated owner. Transfers are not income or expenses. Cross-currency transfers and paired transfer reversals are deferred.

### Category
Fields: id, owner_user_id (nullable only for immutable system categories), name, kind, status, timestamps. Category kind constrains use (income/expense). Avoid global mutable categories that could leak user-specific metadata.

### Budget
Fields: id, owner_user_id, name, period_type, period_start, period_end, currency, limit_amount, status, timestamps. Budget spending is derived from eligible expense transactions and category/range rules. A transaction is not copied into a budget.

### SavingsGoal
Fields: id, owner_user_id, name, target_amount, currency, target_date, status, timestamps. Goal progress requires an explicit allocation model or a clearly labeled estimate. Do not count the same account balance or transaction twice.

### IdempotencyRecord
Fields: id, owner_user_id, operation_scope, key, request_fingerprint, response_reference, created_at, expires_at. Uniqueness is scoped to owner and operation. Same key/same payload replays the original outcome; same key/different payload conflicts. Retention and replay window must be documented.

### AuditEvent
Fields: id, owner_user_id, optional actor_subject, event_type, resource_type, resource_id, occurred_at, correlation_id, allowlisted metadata. Store only what is required for accountability; never log credentials, access tokens, full bank statement rows, or raw LLM prompts by default. PostgreSQL triggers reject ordinary UPDATE, DELETE, and TRUNCATE operations. These controls are not tamper-proof storage: a privileged database owner or superuser can alter or remove the triggers. Runtime and migration roles are separated and verified through PostgreSQL 17 Testcontainers in ADR-0009. Local bootstrap execution and production migration-job separation remain operational follow-up items.

### SecuritySession (logical model)
Session/device record or identity-provider reference, user_id, provider/session reference, created/last_seen/expiry/revocation timestamps, safe device label, risk signals. If session control is delegated to an identity provider, NexoFinanti stores only supported references and state required by the UI.

### ImportBatch
Fields: id, owner_user_id, source_format, status, file_digest, created_at, confirmed_at, counters, safe diagnostics. Raw uploaded files require strict size/type limits, appropriate content validation, private temporary storage, and a retention/deletion policy. Do not persist raw files indefinitely by default.

### ForecastRun
Fields: id, owner_user_id, model_name, model_version, input_period, forecast_horizon, assumptions, created_at, status, result reference/digest. Store enough metadata to reproduce and explain results. Avoid storing unnecessary raw personal data in analytics service.

## 3. Aggregate and service boundaries

- **Account:** account identity, currency, opening baseline, lifecycle.
- **Transaction:** immutable posted fact and correction lineage.
- **Transfer:** atomic coordination of paired transaction effects.
- **Budget:** limits and period/category definition; actual spending is a query/projection.
- **SavingsGoal:** target and progress policy; allocation semantics remain an explicit decision.
- **Identity/Security:** account authentication, session lifecycle, recovery, security events.
- **Analytics:** read-only projections and forecast requests based on authorized snapshots.

A financial application service coordinates ownership checks, idempotency, domain validation, persistence, audit, and response. Use database constraints and transactions for invariants that must survive concurrent requests.

## 4. Balance and cash-flow semantics

For an account with one currency:

    balance = opening_balance + sum(posted_transaction_effects)

Income and transfer-in have positive effect; expenses and transfer-out have negative effect. Adjustments must carry explicit semantics and authorization. Pending, rejected, or preview-only imports do not affect balance.

For a transfer between accounts, source debit and destination credit commit atomically. Transfers are excluded from consolidated income/expense totals to avoid double counting. Consolidated views must not sum unlike currencies without a disclosed exchange-rate source and valuation timestamp.

## 5. Corrections

- Posted transaction facts are never silently edited or deleted.
- The MVP supports full reversals only; partial adjustments remain deferred. The transaction API posts a full reversal as a new immutable entry and never edits or deletes the original.
- A reversal references the original, preserves the same owner/account/currency and exact amount, and creates the opposite financial effect. PostgreSQL V7 enforces target eligibility and amount/account/currency integrity.
- At most one full reversal is allowed per original. The unique reversal reference is concurrency-safe; reversals cannot be reversed and arbitrary correction chains are prohibited.
- The reversal records its effective date, authenticated actor, creation timestamp, and reason. Reversal, audit, and idempotency records commit atomically.
- Authorization verifies ownership of the original transaction. The V7 trigger and PostgreSQL 17 integration tests cover reversal-target eligibility, same-owner/account/currency/exact-amount constraints, concurrent duplicate prevention, idempotent replay, audit recording, and derived-balance restoration.

## 6. Authorization

- Every account, transaction, category, budget, goal, import, and forecast is scoped to the authenticated user.
- Never trust user IDs supplied by clients when a subject can be derived from authenticated context.
- Apply authorization to reads, writes, exports, background jobs, analytics requests, and AI tools.
- Python service credentials authenticate the calling service; they do not independently authorize access to any user's data.
- An internal request must bind user/tenant scope and purpose.

## 7. Idempotency and concurrency

- Financial write, idempotency outcome, and audit event commit atomically.
- Database uniqueness constraints enforce idempotency scope.
- Concurrent retries with the same key converge on one outcome.
- Transfer debit and credit are one transaction.
- No process-local lock is relied on for correctness.
- Use optimistic versioning or database locking only where required by observed contention and invariant design.

## 8. Analytics and AI data contract

Java supplies only authorized, minimized, versioned input. Python returns a typed result with request ID, calculation/model version, input period, currency, assumptions, generated timestamp, and warnings/limitations. AI receives only the question and approved result/context needed to explain it. It cannot issue arbitrary SQL, call arbitrary URLs, or execute financial writes. AI explanations must distinguish retrieved facts from assumptions and estimates; numeric claims must be grounded in the supplied calculation result.

## 9. Candidate database constraints

- Foreign keys from transaction/account/category to owner-scoped records.
- CHECK amount greater than zero for positive-magnitude representation.
- Currency not null and validated against supported currencies.
- Unique owner-scoped idempotency (owner_user_id, operation_scope, key).
- Unique transfer leg per role and transfer; deferred PostgreSQL constraints ensure both matching legs exist at commit.
- Unique reversal reference where policy permits one full reversal.
- Date/status constraints for imports and sessions.
- Indexes aligned to owner_user_id, account_id, occurred_at and reporting filters, verified with query plans.

## 10. Decisions required before schema freeze

1. Credit-card liability and payment semantics.
2. Credit-card liabilities and semantics. Internal transfers are same-owner, same-currency EUR bookkeeping pairs as accepted in ADR-0007; cross-currency transfer behavior is deferred.
3. Savings-goal allocation/progress semantics.
4. CSV formats, duplicate matching, and confirmation workflow.
5. Partial adjustments remain deferred; the initial MVP's full-reversal-only policy is accepted in ADR-0002.
6. Identity provider, passkey recovery, and session ownership.
7. Forecast methodology, uncertainty representation, and evaluation dataset.
