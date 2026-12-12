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

## Gate before reversal writes are enabled

A future full reversal must reference the original transaction and preserve its owner, account, currency, and exact amount while applying the opposite financial effect. An original may have at most one full reversal; reversals cannot themselves be reversed or form arbitrary correction chains. The record must include the authenticated actor, timestamp, and non-blank reason. Reversal, audit event, and idempotency outcome must commit or roll back atomically.

Before exposing reversal writes, enforce owner/account/currency linkage and one-reversal uniqueness in the database, and enforce original amount, eligible original type, and no reversal-of-reversal lineage with database constraints/triggers or an equivalently concurrency-safe database-backed invariant. Add PostgreSQL concurrency tests racing distinct keys against the same original, plus tests for all invariants, ownership denial, exact opposite balance effect, and atomic rollback of reversal, audit, and idempotency records.
