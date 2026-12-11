# ADR-0001: Evolutionary Service Architecture

- Status: Accepted for the initial implementation direction; supersedes the v0.1 modular-monolith decision as a long-term endpoint.
- Date: 2026-12-11

## Context

NexoFinanti must demonstrate strong Java backend engineering, secure financial data handling, Python analytics integration, measurable performance, and a credible evolution path toward independently scalable services.

Starting with many microservices adds network, deployment, observability, consistency, and operational failure modes before workload boundaries are known. Treating one deployable application as a permanent endpoint would unnecessarily constrain independent evolution.

## Decision

1. Build the authoritative financial core in Java 21/Spring Boot with explicit domain, application, and infrastructure boundaries and module dependency rules.
2. Keep the financial core as the sole authority for user accounts, transactions, transfers, and financial invariants.
3. Run Python/FastAPI as a separate deployable analytics service with versioned typed contracts. It is read-only with respect to financial records.
4. Use PostgreSQL as the transactional system of record. Python has no direct write access to the financial schema.
5. Use synchronous calls for bounded interactive calculations and asynchronous jobs for expensive or non-interactive analytics.
6. When committed Java state must trigger reliable asynchronous work, use a transactional outbox. Add Kafka only when independent consumers, replay, throughput, or integration requirements justify a broker.
7. Keep API gateway, Redis, Kubernetes, and additional services conditional on evidence.

## Scale and extraction criteria

A capability may be extracted when evidence shows one or more of:
- materially different scaling profile or resource requirements;
- independent availability or failure-isolation requirement;
- independent deployment cadence or team ownership;
- security or data-isolation boundary that benefits from process separation;
- operational bottleneck that cannot be handled economically in the current deployment.

Before extraction, document baseline workload, bottleneck, target, consistency implications, failure modes, and operating cost.

## Consequences

**Benefits:** clear ownership of financial truth; independent analytics deployment; testable boundaries; incremental path to distributed processing; reduced premature infrastructure.

**Trade-offs:** requires API and module discipline; introduces service-to-service authentication and network failure handling for Python; PostgreSQL remains a shared capacity constraint for the financial core.

**Rejected alternatives:**
- Full microservice decomposition before workload evidence.
- One inseparable application containing financial writes, analytics, and LLM orchestration.
- Allowing Python or an LLM to write directly to the financial database.

## Validation

This ADR defines a proposed architecture. It is not evidence that any service, scale target, or security control has been implemented.
