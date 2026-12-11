# ADR-0002: Confirmed Ledger Entries Are Immutable

- Status: Domain principle accepted; correction mechanics partly open
- Date: 2026-12-11

## Context
Editing or deleting a confirmed contribution would erase the original record and weaken auditability.

## Decision
Confirmed entries cannot be updated or deleted through normal application operations. Corrections are new compensating entries referencing the original and containing a reason.

## Consequences
History and attribution are preserved. Read models must interpret corrections correctly. Partial reversals need additional invariants and are not yet approved.

## Open decisions
Define full versus partial reversal, correction authorization, and cumulative correction limits before implementation.
