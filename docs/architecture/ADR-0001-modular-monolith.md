# ADR-0001: Start with a Modular Monolith

- Status: Accepted for v0.1
- Date: 2026-12-11

## Context
The initial domain is small enough for one deployable application and one relational database. Distributed complexity is not justified before measurable need.

## Decision
Use Java 21, Spring Boot, and PostgreSQL. Organize code around business capabilities: `identity`, `groups`, `goals`, `ledger`, `audit`, and a deliberately small `shared` module/package.

## Consequences
Benefits: simpler operations, one transaction boundary for ledger/idempotency/audit, lower infrastructure overhead, and easier integration testing.

Trade-offs: boundaries require discipline; the application scales as one unit; database contention must be measured.

## Revisit when
A module has distinct scaling, availability, ownership, or deployment needs that cannot be handled economically inside the monolith, supported by evidence.
