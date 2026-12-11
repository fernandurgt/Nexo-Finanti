# Quality and Performance Engineering Standard

## Code quality

- Keep domain rules independent of frameworks and transport details.
- Apply SOLID selectively; avoid speculative interfaces and generic abstractions without a real variation point.
- Use explicit input/output models, centralized validation conventions, and stable error contracts.
- Keep package/module dependencies acyclic and enforce allowed dependencies with architecture tests.
- Treat migrations as reviewed production code.
- Prefer readable code and small cohesive units over cleverness or premature generalization.

## Test strategy

1. **Unit tests:** domain invariants, decimal arithmetic, balance effects, category rules, and forecast formulas.
2. **Integration tests:** PostgreSQL constraints, transactions, locking/versioning, migrations, idempotency, and audit.
3. **Security tests:** ownership isolation, BOLA/IDOR, session lifecycle, import abuse, and AI boundary.
4. **Contract tests:** Java/Python schema compatibility, error behavior, currency/date precision, and version compatibility.
5. **End-to-end tests:** critical user journeys from authentication through financial views.
6. **Resilience tests:** timeouts, dependency outage, retries, duplicate background delivery, and recovery.
7. **Performance tests:** repeatable workload and environment with load, stress, and soak profiles.

## Performance methodology

Record before every optimization:
- hardware/runtime/container limits and application configuration;
- database version, schema, indexes, and dataset scale;
- workload mix, concurrency, request duration, warm-up, and test duration;
- p50/p95/p99 latency, throughput, error rate, CPU, memory/heap/GC;
- DB query latency, query plans, connection-pool wait and saturation;
- Python execution time and queue wait where applicable.

Optimize the measured bottleneck, rerun the same workload, and publish limitations. Never use a single local benchmark as a production capacity claim.

## CI baseline

Required pipeline stages once code exists:
- Java and Python build/test;
- formatting and lint/static analysis;
- dependency vulnerability scan;
- secret scanning;
- container/image scan when images exist;
- migration validation and PostgreSQL integration tests;
- artifact provenance and protected deployment credentials.

## Operational quality

Define health/readiness, graceful shutdown, timeouts, bounded retries, correlation IDs, privacy-safe structured logs, metrics, traces, and alert thresholds. Do not log full request bodies or raw financial statement data.
