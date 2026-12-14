# Product Requirements Document

**Version:** 0.3  
**Status:** Product direction approved; detailed requirements under refinement  
**Product:** NexoFinanti — Personal Finance Intelligence & Protection Platform

## 1. Product vision

NexoFinanti helps an individual understand their financial position, plan within their means, anticipate cash-flow pressure, and protect access to sensitive financial data.

Its differentiator combines:

1. **Explainable financial intelligence:** forecasts and what-if scenarios with visible assumptions, dates, source period, and uncertainty.
2. **Security-centered experience:** strong authentication, session/device transparency, step-up verification for risky actions, and actionable security alerts.
3. **Low-friction operations:** safe statement import, assisted categorization, recurring-pattern detection, and natural-language exploration.

The product provides information and planning tools. It does not execute or verify payments, hold money, or provide regulated investment, credit, tax, or legal advice.

## 2. Target user and problem

**Primary user:** an individual who wants one understandable view of income, expenses, cash flow, commitments, savings goals, and future scenarios while retaining control of their financial data.

**Hypotheses to validate:** fragmented financial information; difficulty anticipating cash-flow pressure; manual categorization burden; poor visibility into account access; and generic AI answers that are not grounded in financial facts. These are assumptions, not validated market findings. Interviews and usability tests are required.

## 3. Product goals

- Maintain a coherent personal financial record.
- Calculate balances and cash-flow summaries from persisted entries.
- Support budgets and savings goals without duplicating transaction facts.
- Provide deterministic, reproducible scenario calculations.
- Protect account access with strong authentication and session controls.
- Explain security-relevant activity without exposing sensitive data.
- Offer read-only AI assistance grounded in authorized, computed results.
- Demonstrate quality through tests, operational telemetry, threat modeling, and repeatable performance experiments.

## 4. MVP non-goals

- Payment initiation, movement of real money by NexoFinanti, custody, card issuing, or payment verification. Internal bookkeeping transfers record movements already completed outside the product; they do not execute or verify payments.
- Open Banking / PSD2 account aggregation.
- Investment execution, asset allocation recommendations, lending, credit scoring, tax filing, or regulated advice.
- Shared household/group workspaces or native mobile applications.
- Autonomous AI agents that create, alter, or approve financial transactions.
- Guarantees that accounts cannot be compromised or claims of predictive fraud prevention without validated evidence.
- Premature microservice proliferation, Kafka, Redis, Kubernetes, or multi-region deployment without evidence.

## 5. Primary user journeys

1. Register and establish a strong authentication method.
2. Create a financial account with opening balance and currency.
3. Record income and expenses, and record an internal bookkeeping transfer for a movement the user has already performed outside NexoFinanti.
4. Review balances and cash-flow summaries derived from those entries.
5. Import a statement, review parsing and duplicate candidates, and explicitly confirm it.
6. Create a budget or savings goal.
7. Run a scenario, change assumptions, and compare projections.
8. Review active sessions/devices and revoke an unrecognized session.
9. Ask the assistant a question grounded in an authorized analytics result with period and assumptions.

## 6. Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| FR-01 | Register and authenticate a user using a secure identity flow. | Must |
| FR-02 | Support passkeys where platform and identity infrastructure allow, with secure recovery. | Must |
| FR-03 | Create and manage personal financial accounts with explicit currency and opening balance. | Must |
| FR-04 | Record income, expenses, and transfers with validated amounts, dates, and categories. | Must |
| FR-05 | Derive balances and cash flow from persisted entries; clients cannot set authoritative balances. | Must |
| FR-06 | Preserve financial history; corrections are explicit, attributable operations. | Must |
| FR-07 | Enforce user ownership and object-level authorization on every financial resource. | Must |
| FR-08 | Support idempotent writes and safe retry semantics. | Must |
| FR-09 | Audit security-sensitive and financial state changes. | Must |
| FR-10 | Provide paginated and date-filtered transaction history. | Must |
| FR-11 | Import CSV statements through preview, validation, duplicate detection, and explicit confirmation. | Should |
| FR-12 | Provide budgets and savings goals that reference transactions without duplicating them. | Should |
| FR-13 | Provide deterministic cash-flow scenarios and evaluated forecasts. | Should |
| FR-14 | Display active sessions/devices and allow revocation. | Should |
| FR-15 | Provide configurable security notifications for relevant access events. | Should |
| FR-16 | Offer read-only AI questions over approved analytics tools and authorized user scope. | Could |
| FR-17 | Detect recurring transaction candidates and unusual spending patterns with explainable signals. | Could |

Priorities describe a proposed delivery sequence, not implemented functionality.

## 7. Domain and financial rules

- Store money as PostgreSQL NUMERIC and Java BigDecimal; never use binary floating-point for money.
- The initial EUR contract has exactly two fractional digits. Normalize values representable at that scale without rounding; reject values with non-zero precision beyond two digits. REST request and response monetary values are decimal strings without exponent notation; responses always use two fractional digits.
- Currency is explicit at account and transaction boundaries. Do not silently aggregate different currencies.
- MVP begins with EUR. Multi-currency conversion is deferred until exchange-rate source, timestamp, precision, and valuation semantics are defined.
- A transaction is an immutable financial fact after posting. Corrections use explicit reversal/adjustment records with actor, reason, and reference.
- Internal bookkeeping transfers connect distinct accounts belonging to the authenticated user, in the same EUR currency, and are represented atomically as one transfer aggregate with paired immutable TRANSFER_OUT and TRANSFER_IN legs. They record an externally completed movement; they do not initiate or verify payment. Transfer legs must not inflate income or expenses. Cross-currency transfers and transfer reversals are deferred.
- Account balance is derived from opening balance plus eligible transaction effects, or from a proven equivalent projection reconcilable to the ledger.
- Budgets and goals are planning constructs, not duplicate transaction records.
- Import preview must not mutate authoritative records. Confirmation is explicit and idempotent.
- Duplicate detection is advisory until confirmed; false positives must not silently discard legitimate transactions.
- Every query is scoped to the authenticated user. Resource identifiers are never authorization credentials.
- Time zones and date-only versus timestamp semantics must be explicit.

## 8. Security and privacy requirements

The current Java API slice is a stateless OIDC JWT resource server: deployments configure one trusted HTTPS issuer and a distinct API audience, and the API derives ownership from the validated `(iss, sub)` pair. This validates API access tokens; it does not implement the user-facing login journey, provider/tenant provisioning, registration, passkeys, MFA, account recovery, refresh-token lifecycle, or session/device inventory and revocation. These remain product requirements and are not satisfied by the resource-server integration. Phase 2 and its security/privacy exit gates remain open.

- Prefer passkeys/WebAuthn and phishing-resistant authentication; define MFA and secure recovery where required.
- Use controlled session lifetime, refresh/session rotation, and CSRF protection where cookie-based sessions are used.
- Provide session/device inventory and revocation where the identity architecture supports reliable revocation; device fingerprinting is never sole proof of identity.
- Enforce deny-by-default authorization and ownership checks server-side for every object and operation.
- Apply rate limits and abuse controls to authentication, recovery, imports, and expensive analytics endpoints.
- Protect secrets through managed configuration; never put tokens or credentials in source control.
- Encrypt data in transit and use platform-managed encryption at rest; document key ownership and rotation.
- Minimize financial data in logs, traces, analytics requests, and LLM prompts. Use allowlisted metadata.
- Require explicit user action before importing or applying parsed records.
- AI tools are read-only, scoped, rate-limited, and constrained to approved operations. Treat user-provided text and imported files as untrusted input.
- Record security-relevant events while avoiding unnecessary sensitive payloads.
- A formal threat model and privacy review are release prerequisites, not completed controls.

## 9. Analytics and AI boundaries

- Java/PostgreSQL remain authoritative for financial records and business invariants.
- Python computes deterministic analytics from explicitly authorized, versioned data contracts.
- Every forecast includes horizon, assumptions, input period, model/version, and uncertainty or limitations.
- Forecasts are not guarantees and must not be presented as investment returns.
- AI may translate user questions into a constrained set of approved analytics operations and explain returned results. Explanations must distinguish retrieved facts from assumptions and estimates.
- AI must not generate authoritative balances, execute financial writes, infer missing facts, or make regulated recommendations.
- Validate authorization in Java before data is supplied to Python/AI. Service-to-service authentication is mandatory.
- Do not send raw transaction descriptions or unnecessary personal data to an LLM provider.

## 10. Quality attributes

### Correctness
- Financial writes and corresponding audit/idempotency records are atomic.
- Concurrent writes cannot lose or duplicate accepted transactions.
- Transfer debit and credit post atomically.
- Calculations have deterministic tests and explicitly defined rounding rules; posted EUR amounts are never silently rounded.

### Security
- Authentication, object authorization, session lifecycle, import handling, and AI boundaries have negative tests.
- Threat model covers account takeover, IDOR/BOLA, credential abuse, malicious imports, prompt injection, data leakage, and service compromise.
- Dependency, secret, static-analysis, and container checks run in CI.

### Reliability and operability
- Migrations are repeatable from an empty database.
- Health/readiness and graceful shutdown are defined.
- Services expose structured, privacy-safe logs, metrics, and traces.
- Background work is retry-safe, bounded, and observable.

### Performance and scalability
- No throughput or latency claim is made before a reproducible baseline exists.
- Establish service-level targets after the first working vertical slice.
- Measure API latency percentiles, throughput, error rate, JVM CPU/heap/GC, DB query plans, pool saturation, and Python task latency.
- Horizontal scaling must be tested with shared state externalized and safe concurrency semantics.

## 11. Acceptance criteria for the first usable slice

- A user can authenticate and create an account with an opening balance.
- The user can record an income or expense and retrieve it from a paginated history.
- Balance is derived from opening balance and posted transactions.
- A user cannot read or modify another user's account or transaction, including by changing identifiers.
- Invalid amounts, currencies, dates, and account references fail without partial writes.
- Retry of the same write request does not create a duplicate.
- Database migrations create the schema from an empty database.
- Unit and PostgreSQL integration tests verify persistence, constraints, authorization, and transaction behavior.
- CI runs build, tests, formatting/static analysis, dependency checks, and secret scanning.

## 12. Open decisions and validation

1. Is CSV import the first data-ingestion method, or should manual entry be the only first-slice input?
2. Which account types are required initially: cash/current account/savings/credit card?
3. Should credit-card liabilities be in the first domain slice or a later release?
4. The initial MVP uses full reversal only, as accepted in ADR-0002. Partial adjustments remain deferred.
5. What reporting timezone and locale behavior should launch support?
6. Which identity provider or self-managed identity approach meets passkey, recovery, and session requirements?
7. Which forecast method is appropriate after representative user data and evaluation criteria exist?

Resolve decisions that affect schema and security before implementation. Validate product hypotheses before expanding scope.
