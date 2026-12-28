# ADR-0006: EUR Monetary Contract

- Status: Accepted for the initial implementation
- Date: 2026-12-13

## Context

Financial values must retain one consistent precision across Java calculations, PostgreSQL persistence, and REST clients. Implicit rounding or JSON numeric coercion can make accepted input differ from the value a client intended to submit.

## Decision

- The initial implementation supports EUR only and represents monetary values with Java `BigDecimal` and PostgreSQL `NUMERIC`.
- Canonical monetary values have exactly two fractional digits. Values that can be normalized to scale 2 without changing their numeric value are accepted; non-zero precision beyond two fractional digits is rejected. No monetary rounding is performed.
- Negative opening balances remain valid. Posted transaction magnitudes must be positive.
- REST requests and responses represent all monetary fields as JSON decimal strings without exponent notation. Requests accept integer strings or one/two fractional digits; responses always contain exactly two fractional digits.
- PostgreSQL constraints independently reject account opening balances and transaction amounts with non-zero digits beyond scale 2.
- Idempotency fingerprints use canonical scale-2 decimal strings.

## Consequences

Clients must quote monetary JSON values. Inputs such as `"10"`, `"10.5"`, and `"10.50"` normalize to the same canonical value; `"10.234"` is rejected. Numeric JSON tokens and exponent notation are rejected. Database constraints provide defense in depth if application validation is bypassed.

## Validation

Unit tests verify normalization and precision rejection. PostgreSQL integration tests verify database constraints and migration behavior. HTTP tests verify JSON token types, request validation, and canonical response strings.
