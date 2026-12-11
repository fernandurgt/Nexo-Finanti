# ADR-0002: Financial Record Correction Policy

- Status: Accepted for initial implementation
- Date: 2026-12-11

## Context

Silent edits or deletion of posted financial transactions undermine auditability and make derived balances difficult to explain.

## Decision

- A posted transaction cannot be silently edited or deleted through normal application operations.
- The initial MVP supports full reversal only.
- A reversal is a new linked record containing original transaction reference, actor, timestamp, and reason.
- A transaction may be fully reversed at most once in the initial model.
- Partial corrections, changing the original amount, and arbitrary correction chains are deferred.
- Reversal and corresponding audit/idempotency records commit atomically.

## Consequences

History remains explainable and balance calculations can include the original and its reversal. Read models must clearly distinguish posted, reversed, and pending/import-preview records.

## Validation required

Database uniqueness and foreign-key constraints, ownership authorization, concurrent reversal tests, and balance reconciliation tests must verify the rule. This decision does not claim implementation.
