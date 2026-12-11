# Risk Register

| ID | Risk | Impact | Mitigation |
|---|---|---|---|
| R-01 | Product use case is not validated. | High | Interview representative users before expanding scope. |
| R-02 | Product name may conflict with an existing brand/domain. | Medium | Keep Nexo Finance provisional; check before public use. |
| R-03 | Users may mistake a record for proof of payment. | High | Explicitly label records; no payment is executed or verified. |
| R-04 | Incorrect correction semantics corrupt progress. | High | Decide reversal rules and authorization before coding. |
| R-05 | Concurrent writes create duplicates or inconsistent results. | High | Transactions, constraints, idempotency, PostgreSQL tests. |
| R-06 | Broken object authorization exposes group data. | Critical | Deny-by-default and negative tests for every resource. |
| R-07 | Secrets or personal data leak through logs/configuration. | High | Secret scanning, log allowlists, safe configuration. |
| R-08 | Premature distributed architecture increases complexity. | Medium | Keep modular monolith until measurements justify change. |
| R-09 | Performance claims exceed evidence. | Medium | Publish only reproducible benchmark results. |
| R-10 | Scope expands before core correctness. | High | Enforce MVP non-goals and phase gates. |

## Technical debt at v0.1
- No executable application or database schema is included.
- Authentication and identity-provider decisions are open.
- Ledger correction semantics are not fully resolved.
- Idempotency retention/replay contract is open.
- No threat model or performance baseline exists.
