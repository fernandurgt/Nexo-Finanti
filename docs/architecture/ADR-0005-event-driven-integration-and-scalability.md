# ADR-0005: Event-Driven Integration and Scalability

- Status: Accepted as an evolution policy
- Date: 2026-12-11

## Context

NexoFinanti needs reliable background processing and a credible route to scale, without introducing distributed infrastructure before workload requirements are known.

## Decision

- Use synchronous APIs for simple user-facing operations that require an immediate result.
- Use a durable background-job pattern for imports and expensive analytics when work exceeds interactive request budgets.
- When a Java database transaction must publish an event, persist an outbox record in the same transaction.
- A separate publisher delivers outbox records at least once. Consumers must be idempotent; delivery is not described as exactly-once.
- Kafka is introduced only when measured throughput, independent consumers, replay, or integration topology justifies its operational cost.
- Redis is introduced only for a measured cache, rate-limit, or coordination need with documented invalidation and outage behavior.
- Horizontal scaling requires stateless application instances, durable externalized state, safe idempotency, and database capacity evidence.

## Consequences

The design supports asynchronous evolution and failure recovery while making delivery semantics explicit. Outbox cleanup, retries, poison-message handling, schema evolution, and consumer lag become operational responsibilities when this pattern is implemented.

## Validation required

Failure-injection tests, duplicate-delivery tests, outbox atomicity tests, load tests, and documented capacity measurements are required before claiming resilience or scale.
