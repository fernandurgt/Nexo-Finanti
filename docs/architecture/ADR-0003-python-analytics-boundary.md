# ADR-0003: Python Analytics Service Boundary

- Status: Accepted for implementation direction
- Date: 2026-12-11

## Context

Python is a core capability of the product and portfolio, but financial correctness must remain consistent and centrally controlled.

## Decision

- Python/FastAPI is an independently deployable analytics service.
- Java authenticates and authorizes the user, selects permitted financial data, and sends a minimized, versioned request.
- Python performs deterministic summaries, simulations, and evaluated forecasts. It cannot create, update, or delete financial records.
- Contracts define currency, decimal representation, date/time semantics, input period, assumptions, model version, warnings, and correlation/request identifiers.
- Internal service authentication is mandatory. A service identity alone does not grant user-data access; user scope and purpose must be explicitly bound to each request.
- Interactive bounded calculations may use synchronous HTTP. Long-running forecasts use asynchronous jobs with idempotent submission, bounded retries, and observable status.
- AI orchestration consumes only approved analytics results and read-only tools. No arbitrary SQL, arbitrary URL fetching, or financial write tools.

## Consequences

Python can evolve and scale independently while Java remains the financial authority. Service contracts, authorization propagation, timeout budgets, retries, and version compatibility become explicit operational concerns.

## Validation

Contract tests, authorization-boundary tests, deterministic calculation tests, timeout/failure tests, and tests proving no direct Python database write path are required.
