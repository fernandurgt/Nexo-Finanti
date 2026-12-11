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

## Current technical debt

- Repository is documentation-only; no executable service, schema, CI, or deployment artifacts exist.
- Identity provider and account recovery policy are not selected.
- Credit-card and multi-currency semantics remain open.
- Savings-goal allocation and transaction-correction policies need final decisions.
- No formal threat model validation, privacy review, or external security assessment exists.
- No representative dataset, forecast evaluation, or performance baseline exists.
- No market validation or usability evidence exists.

## Risk acceptance

A risk is not closed because a control is described. Closure requires an implemented control plus test, operational evidence, or explicit documented acceptance by the product owner.
