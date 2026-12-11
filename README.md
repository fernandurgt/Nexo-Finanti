# NexoFinanti

**Personal Finance Intelligence & Protection Platform**

> Product and architecture baseline — v0.3. Documentation only; implementation has not started.

NexoFinanti helps individuals understand cash flow, plan financial goals, model future scenarios, and protect access to sensitive financial information.

## Product differentiation

- **Financial intelligence:** transparent cash-flow projections and deterministic what-if simulations.
- **Security-centered experience:** phishing-resistant authentication, session/device controls, security signals, and auditable actions.
- **Low-friction workflows:** statement import with review, assisted categorization, recurring-transaction detection, and natural-language exploration.

The product is an informational planning tool. It does not execute payments, custody funds, connect to banks in the MVP, provide investment recommendations, or guarantee fraud prevention.

## Product pillars

1. **Personal finance core:** accounts, opening balances, income, expenses, transfers, and categories.
2. **Planning:** budgets, savings goals, recurring commitments, and scenario comparisons.
3. **Financial intelligence:** explainable analytics and forecasts computed from authorized data.
4. **Security center:** passkeys, MFA/recovery policy, session inventory and revocation, and security notifications.
5. **AI assistant:** read-only natural-language access to approved analytics. The LLM is not the financial calculation engine or transaction authority.

## Architecture direction

- Java 21 + Spring Boot: authoritative financial API and domain rules.
- PostgreSQL + Flyway: transactional persistence, integrity constraints, and migrations.
- Python + FastAPI: separately deployable analytics and forecasting service.
- React + TypeScript: product interface.
- Versioned APIs and explicit service contracts.
- Transactional outbox when committed state must trigger reliable asynchronous work.
- Kafka, Redis, Kubernetes, and further service extraction only when measurable needs justify their operational cost.

Java/PostgreSQL remain the source of truth. Python computes from authorized, minimized snapshots. AI explains approved results and cannot mutate financial records.

## Repository status

This repository currently contains product and architecture documentation only. No application code, database migrations, CI pipeline, threat-model validation, or performance benchmark is claimed to exist.

## Documentation

- [Product Requirements](docs/PRD.md)
- [Domain Model](docs/domain/DOMAIN_MODEL.md)
- [Implementation Plan](docs/IMPLEMENTATION_PLAN.md)
- [Risk Register](docs/RISK_REGISTER.md)
- [Threat Model](docs/THREAT_MODEL.md)
- [Architecture Decisions](docs/architecture/)

## Engineering principles

- Correctness before throughput claims.
- Money uses decimal arithmetic and explicit currency.
- Financial state changes are auditable and protected by database constraints.
- Authorization is enforced on every object access; identifiers never grant access.
- Analytics and AI cannot mutate the financial source of truth.
- Measure bottlenecks before optimizing or distributing components.
- Publish benchmark methodology and limitations with every performance claim.
- Never commit credentials, personal financial data, or production secrets.

## Scope boundary

The MVP uses user-entered or imported data. NexoFinanti is not a bank, payment processor, broker, accounting/tax adviser, or investment adviser. Any future regulated integration requires a separate legal, security, provider, and product assessment.
