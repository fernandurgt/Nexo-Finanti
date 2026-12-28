# ADR-0007: Internal Account Transfers

- Status: Accepted for the initial transfer slice
- Date: 2026-12-13

## Context

Users need to record movements between their own accounts without implying that NexoFinanti moved or verified real funds. A transfer must preserve both account balances without inflating income or expenses, and must remain explainable as one operation in both histories.

## Decision

- Transfers are internal bookkeeping operations only. The user records a movement already completed outside NexoFinanti; the API does not initiate or verify payment and does not call a bank or payment provider.
- Source and destination are distinct accounts belonging to the same authenticated owner and use the same EUR currency.
- A transfer is posted immediately. Pending, scheduled, external-payment, and cross-currency states are out of scope.
- One transfer aggregate links exactly two immutable financial transaction legs: TRANSFER_OUT on the source account and TRANSFER_IN on the destination account.
- Both legs use the same positive amount, currency, date, description, owner, and transfer identifier.
- Transfers never count as income or expense. Balance calculation applies an equal negative source effect and positive destination effect.
- Full reversal of a transfer is deferred until paired transfer-reversal semantics and their database/concurrency invariants are designed and tested. A single-leg reversal is rejected.
- The transfer aggregate and its legs, audit event, and idempotency result commit or roll back atomically.

## Consequences

PostgreSQL constraints and deferred constraint triggers protect owner/currency/account relationships, leg roles, matching fields, uniqueness, and pair completeness at commit. Triggers reject ordinary updates/deletes of transfer aggregates and posted legs. This is database enforcement against ordinary application DML, not protection against a privileged database owner or superuser who can alter schema objects.

## Validation required

PostgreSQL integration tests must prove authorization, amount validation, balance reconciliation, history linkage, idempotency, atomic rollback, paired-leg constraints, immutability, reversal denial, and fresh V1–V4 migration. Cross-currency behavior and paired transfer reversals require separate decisions and tests before implementation.
