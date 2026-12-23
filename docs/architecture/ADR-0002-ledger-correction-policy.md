# ADR-0002: Financial Record Correction Policy

- Status: Accepted
- Date: 2026-12-11

## Context

Silent edits or deletion of posted financial transactions undermine auditability and make derived balances difficult to explain.

## Decision

- A posted transaction cannot be silently edited or deleted through normal application operations.
- The initial MVP supports full reversal only.
- A reversal is a new linked record containing the original transaction reference, authenticated actor, creation timestamp, effective date, and non-blank reason.
- A transaction may be fully reversed at most once in the initial model.
- Partial corrections, changing the original amount, and arbitrary correction chains are deferred.
- Reversal and corresponding audit/idempotency records commit atomically.
- Only income and expense transactions are eligible; transfer legs and reversal records cannot be reversal targets.

## Consequences

History remains explainable and balance calculations include the original and its opposite-effect reversal. Read models distinguish posted, reversed, transfer, and pending/import-preview records.

## Verification

The full-reversal implementation and PostgreSQL 17 integration tests are included in the Phase 3 increment. The GitHub Actions result for the implementing commit is the acceptance evidence.

The integration suite covers:
- owner-scoped API access and concealment of foreign or mismatched resources;
- exact original account, currency, and amount preservation;
- rejection of transfer legs, partial amounts, and reversal-of-reversal attempts;
- one-reversal uniqueness, including concurrent requests using different idempotency keys;
- scoped idempotent replay, conflict handling, audit recording, and atomic writes;
- restoration of derived balances for income and expense reversals.

Partial adjustments, transfer reversals, and statement-import corrections remain deferred.
