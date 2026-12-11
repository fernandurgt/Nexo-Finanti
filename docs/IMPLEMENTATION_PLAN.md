# Implementation Plan

## Phase 0 — Product and domain baseline
Review the PRD and domain model. Resolve ledger semantics, correction policy, membership authorization, and idempotency behavior.

**Exit gate:** no unresolved ambiguity in money representation, corrections, membership permissions, or idempotency contract.

## Phase 1 — Backend foundation
Create Java 21/Spring Boot application, PostgreSQL configuration, Flyway migrations, safe configuration, authentication baseline, group/membership vertical slice, unit and PostgreSQL integration tests.

**Exit gate:** clean migrations and authorization tests pass from a clean checkout.

## Phase 2 — Goals and ledger correctness
Implement goals, contributions, immutable entries, compensating entries, idempotency, atomic audit, and concurrent-write tests.

**Exit gate:** ledger invariants, idempotency, audit atomicity, and concurrency tests pass.

## Phase 3 — Quality and delivery
Add CI, formatting/static checks, dependency and secret scanning, container build, structured logs, metrics, health/readiness, and reproducible setup docs.

**Exit gate:** clean setup and CI are reproducible.

## Phase 4 — Performance and reliability
Measure p50/p95/p99 latency, throughput, error rate, CPU/memory, connection-pool saturation, and query plans. Profile JVM/database before optimizing. Document environment, workload, methodology, and limitations.

**Exit gate:** repeatable benchmark report with bottleneck analysis.

## Later, only when justified
Outbox, Kafka, Redis, cloud deployment, orchestration, React client, and Python analytics. Do not add technologies merely to decorate the stack.
