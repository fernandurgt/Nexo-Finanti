# Domain Model

**Version:** 0.1 — initial review draft

## 1. Principles

- Ledger entries are the source of truth for contribution activity.
- Progress and remaining amounts are derived.
- Confirmed entries are immutable.
- Corrections are new compensating entries.
- Authorization is enforced at every aggregate/resource boundary.
- Initial deployment is a modular monolith with PostgreSQL.

## 2. Entities

### User
Candidate fields: `id`, normalized unique `email`, credential/identity reference, `status`, `created_at`.

Knowing an identifier does not grant access to a user's data.

### FinancialGroup
Candidate fields: `id`, `name`, `owner_user_id`, `status`, `created_at`.

Invariant: each active group has one designated owner.

### Membership
Candidate fields: `id`, `group_id`, `user_id`, `role`, `status`, `joined_at`, `ended_at`.

Initial roles: `OWNER`, `MEMBER`. Membership history remains available for attribution. A user has at most one current membership per group.

### FinancialGoal
Candidate fields: `id`, `group_id`, `name`, `target_amount NUMERIC`, `currency`, optional `target_date`, `status`, `created_by`, `created_at`.

Invariant: positive target; explicit currency; exactly one parent group. MVP currency is EUR.

### LedgerEntry
Candidate fields: `id`, `goal_id`, `actor_user_id`, `entry_type`, `amount NUMERIC`, `currency`, `status`, optional `reference_entry_id`, optional `reason`, `idempotency_key`, `created_at`.

Invariant: positive magnitude, explicit currency, authenticated actor, immutable after confirmation. A correction references the entry it corrects and includes a reason.

### IdempotencyRecord
Candidate fields: `id`, `actor_user_id`, `operation_scope`, `idempotency_key`, `request_fingerprint`, `response_reference`, `created_at`, optional `expires_at`.

Invariant: uniqueness is enforced for the agreed actor/operation/key scope. Reuse with a different request fingerprint is a conflict.

### AuditEvent
Candidate fields: `id`, optional `actor_user_id`, `aggregate_type`, `aggregate_id`, `action`, `occurred_at`, `correlation_id`, allowlisted metadata.

Invariant: successful state changes and their audit events commit atomically.

## 3. Aggregate boundaries

- **FinancialGroup:** group identity and membership policy.
- **FinancialGoal:** goal configuration and lifecycle.
- **LedgerEntry:** immutable financial record.

A ledger application service coordinates authorization, idempotency, validation, persistence, audit, and response creation in one transaction. Avoid loading unbounded membership or ledger collections into aggregates.

## 4. Relationships

- User 1:N Membership
- FinancialGroup 1:N Membership
- FinancialGroup 1:N FinancialGoal
- FinancialGoal 1:N LedgerEntry
- LedgerEntry 0..1:1 LedgerEntry (correction reference)
- User 1:N LedgerEntry (actor)
- User 1:N AuditEvent (actor)

## 5. Ledger semantics — must be decided before implementation

Two common representations:

- **Signed amount:** contributions positive, reversals negative.
- **Positive magnitude + entry type:** amount remains positive; type determines effect.

v0.1 recommends positive magnitude plus explicit entry type. Full reversal versus partial correction, multiple corrections, and correction authorization remain unresolved. The safest initial scope may be full reversal only. Do not implement correction arithmetic until the rules are approved.

## 6. Derived values

`progress = sum(effect of eligible ledger entries)`  
`remaining = max(target_amount - progress, 0)`

Overfunding policy remains open. Initial recommendation: allow and display surplus rather than introduce race-prone target checks in the first version. Use decimal arithmetic and one currency per goal.

## 7. Authorization

- Group access requires active membership or explicit administrative permission.
- Goal access is inherited through its parent group.
- Contribution creation requires active membership and the approved role policy.
- Membership management is owner-only initially.
- Corrections require authorization within the same group/goal scope.
- Object IDs are not authorization tokens.
- Protected queries must be scoped to authorized group context.

## 8. Transactions and concurrency

- Entry, idempotency outcome, and audit event commit in one transaction.
- Database uniqueness constraints enforce idempotency scope.
- Concurrent requests with the same key converge on one result.
- Different keys may each create one valid entry.
- Verify PostgreSQL constraints/locking with integration tests; do not rely on process-local locks.

## 9. Candidate database constraints

- Unique normalized user email.
- Unique active `(group_id, user_id)` membership.
- Positive goal target and positive entry amount.
- Foreign keys for membership, goal, entry, and actor relationships.
- Unique idempotency key within the selected scope.
- Valid correction reference.
- Currency restricted to EUR in MVP.

## 10. Logical domain events

`GroupCreated`, `MemberAdded`, `MemberRemoved`, `GoalCreated`, `ContributionRecorded`, `LedgerEntryReversed`.

These are domain concepts, not a requirement for Kafka. An outbox is deferred until reliable asynchronous integration is needed.

## 11. Decisions required

1. Full reversal only or partial corrections?
2. Who may correct an entry?
3. Planned or reported contribution semantics?
4. Can goal targets change after ledger activity?
5. Historical access after membership removal?
6. Idempotency retention and replay contract?
7. Are administrative reads/actions in MVP?
