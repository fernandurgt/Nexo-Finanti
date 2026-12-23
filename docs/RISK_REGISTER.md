# Risk Register

| ID | Risk | Impact | Mitigation / evidence required |
|---|---|---|---|
| R-01 | Personal-finance use case and differentiator are unvalidated. | High | Interview target users; test core journeys before broadening scope. |
| R-02 | Financial balance, transfer, and correction semantics are ambiguous. | Critical | Freeze domain invariants and test them against PostgreSQL before expanding. |
| R-03 | Broken object authorization exposes personal financial data. | Critical | Owner-scoped queries, deny-by-default policy, negative tests for every resource. |
| R-04 | Account takeover through credential abuse or recovery flaws. | Critical | Passkeys/MFA, rate limits, secure recovery, session revocation, threat model. |
| R-05 | Malicious or malformed statement import causes data corruption or resource exhaustion. | High | File limits, parser hardening, preview/confirmation, idempotency, safe storage and tests. |
| R-06 | Duplicate imports or retries duplicate financial transactions. | High | File digest, row fingerprints, scoped idempotency, conflict review. |
| R-07 | AI prompt injection or over-broad tool access leaks data or triggers unsafe actions. | Critical | Read-only allowlisted tools, server authorization, minimization, evaluation tests. |
| R-08 | Python analytics drifts from Java financial semantics. | High | Shared contract examples, versioning, deterministic parity tests, Java as source of truth. |
| R-09 | Forecasts are presented as guaranteed or misleading. | High | Assumptions, uncertainty, horizon, model version, evaluation, clear language. |
| R-10 | Sensitive financial data appears in logs, traces, prompts, or test artifacts. | Critical | Data classification, allowlists, redaction tests, synthetic fixtures, retention policy. |
| R-11 | Premature distributed architecture increases operational failure modes. | Medium | Extract services only for independent scaling, ownership, isolation, or reliability needs. |
| R-12 | Performance statements exceed measured evidence. | Medium | Reproducible benchmarks and transparent environment/methodology. |
| R-13 | Product scope becomes too broad for a credible MVP. | High | Phase gates; prioritize core records, security, and cash-flow utility. |
| R-14 | Product name conflicts with an existing mark/domain. | Medium | Verify availability before public launch or commercial positioning. |
| R-15 | Manually entered or imported records are mistaken for bank-verified facts. | High | Label provenance in entry, import, and dashboard flows; do not imply bank verification in the MVP. |
| R-16 | Privileged database access can alter or remove audit-event and financial-ledger protections and historical records. | Critical | Implemented: separate runtime and Flyway migration roles with an explicit privilege allowlist. PostgreSQL 17 Testcontainers and GitHub Actions verified migration execution, restricted runtime workflows, deferred triggers, and denied operations. This is not tamper-proof storage; the migration owner and bootstrap superuser can still alter protections. The local bootstrap helper was executed and verified against the developer's persistent PostgreSQL on 2026-12-23: roles provisioned, V6/V7 applied, 10 non-internal triggers enumerated, schema, all 6 application tables, and `flyway_schema_history` owned by the migrator, and direct runtime EXECUTE on the V7 reversal function denied. Production DBA separation, migration-job credential delivery, and privileged-access controls remain required. |
| R-17 | Inconsistent decimal precision or implicit rounding changes financial values. | High | Enforce exact two-digit EUR normalization with no rounding in Java, JSON string validation at the API boundary, PostgreSQL scale checks, and unit/integration tests. |
| R-18 | A partial or mismatched internal transfer corrupts balances or is mistaken for income/expense or payment execution. | Critical | Enforce one same-owner EUR transfer aggregate and matching immutable outbound/inbound legs in PostgreSQL, defer pair-completeness validation to commit, update balance signs, and test mismatch, duplicate, incomplete, reversal, and atomic rollback cases. Transfers only record external movements and never execute payments. |
| R-19 | A stolen bearer access token is replayed before it expires or the issuer invalidates it. | Critical | The API validates signed tokens but does not manage refresh tokens, session inventory, or revocation. Require provider/deployment token-lifetime and TLS controls; implement and test session/revocation behavior before claiming full account-takeover mitigation. |
| R-20 | Issuer misconfiguration or future multi-provider linking maps the wrong external identity to financial ownership. | Critical | Require one explicit HTTPS issuer and API audience; derive ActorId from exact `iss` + `sub`; test isolation. Keep additional issuers and account linking blocked until a reviewed identity-link model and migration plan exist. |
| R-21 | An unintended application sharing the OIDC project audience calls the financial API. | High | Require `OIDC_ALLOWED_CLIENT_ID`; validate signed `client_id` and/or `azp` after token verification, requiring every present claim to match the one configured client. Continue to verify provider token issuance and application registration during deployment review. |
| R-22 | A compromised runtime database credential or SQL injection accesses data across owner boundaries. | Critical | Separate runtime and migration roles and grant only required table/column privileges. Current tenant isolation remains in application queries, not PostgreSQL RLS; define and test a transaction-scoped RLS identity model before relying on database-enforced tenant isolation. |

## Current technical debt

- The executable Java account/category/transaction and internal-transfer APIs, Flyway PostgreSQL schema, CI verification, and local development configuration cover an initial slice only. The product is not production-ready and does not cover the broader product scope.
- The provider/tenant and account-recovery policy are not selected. A provider-neutral, single-issuer JWT resource-server boundary is implemented; it does not provision or integrate a provider tenant.
- Credit-card and multi-currency semantics remain open.
- Savings-goal allocation remains undecided. Full transaction reversals are implemented for the initial MVP; partial transaction adjustments and paired transfer reversals remain deferred.
- Interactive/production provider configuration, account recovery, passkeys/MFA, refresh-token and session/device lifecycle remain incomplete. A stolen bearer token has no application-managed revocation path. No external security review has been completed.
- Runtime/Flyway role separation and PostgreSQL 17 Testcontainers verification are implemented, including migration execution as `nexofinanti_migrator` and restricted JDBC workflows as `nexofinanti_app`. The local bootstrap helper and V6/V7 migrations have been executed and verified against the developer's persistent PostgreSQL database; production migration-job isolation and DBA controls remain outstanding. The migration owner and bootstrap superuser can still alter triggers and historical records; production migration-job isolation, DBA separation, and external audit/backup controls are not implemented.
- Application owner scoping is enforced in JDBC queries rather than PostgreSQL row-level security. A compromised runtime process or SQL injection could access rows across owners; an RLS design and transaction-scoped actor propagation remain open.
- Threat model validation and privacy review remain incomplete.
- No representative dataset, forecast evaluation, or performance baseline exists.
- No market validation or usability evidence exists.

## Risk acceptance

A risk is not closed because a control is described. Closure requires an implemented control plus test, operational evidence, or explicit documented acceptance by the product owner.
