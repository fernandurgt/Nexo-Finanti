# NexoFinanti

**Personal Finance Intelligence & Protection Platform**

> Product baseline: v0.3. The Java financial core and initial internal-transfer slice are implemented; this repository state does not claim production readiness.

NexoFinanti helps individuals understand cash flow, plan financial goals, model future scenarios, and protect access to sensitive financial information. Java/PostgreSQL are the authoritative financial source of truth. The current backend implements owner-scoped accounts, categories, income/expense transactions, and internal bookkeeping transfers.

## Implemented in the current slice

- Java 21 / Spring Boot 4.2.0 backend in `backend/`.
- PostgreSQL schema managed by Flyway.
- Owner-scoped account and category APIs.
- Income/expense posting with immutable transaction rows, user-owned category references, idempotency, and audit records.
- Full reversals of income/expense transactions as new linked immutable entries with a required reason, idempotency, and audit records.
- Atomic internal bookkeeping transfers between same-owner EUR accounts, represented by paired immutable transaction legs. Transfers record movements already performed outside NexoFinanti and do not initiate payments.
- PostgreSQL triggers reject ordinary UPDATE and DELETE operations on posted transactions and transfers, and reject TRUNCATE on both financial ledger tables.
- PostgreSQL rejects ordinary UPDATE, DELETE, and TRUNCATE operations on audit events through Flyway-installed triggers.
- Derived balances and transaction history with date filtering and deterministic pagination.
- Unit, architecture, PostgreSQL, and HTTP security tests.

The API is a stateless Spring Security OAuth2 Resource Server. Every route requires a signed JWT access token from one explicitly configured OIDC issuer. Configure `OIDC_ISSUER_URI`, `OIDC_AUDIENCE`, and `OIDC_ALLOWED_CLIENT_ID`; startup fails closed if any is missing, and the issuer must use HTTPS. Spring Security discovers signing keys from the issuer's OIDC/JWKS metadata and validates signature, exact issuer, API audience, expiration, not-before, issuer/subject identity, and the authorized client claims. The API audience is a resource identifier and must differ from the frontend OIDC client ID. Because several applications can share a project audience, `aud` alone does not identify which client called the API. At least one of the signed JWT claims `client_id` or `azp` must be present and equal the single configured allowed client ID; when both are present both must match. Email, username, request headers, and display names do not grant ownership. Financial ownership uses a deterministic SHA-256 identifier derived from the exact validated issuer and subject. No provider or tenant is selected or configured in this repository. This server integration does not provide interactive login, registration, passkeys, MFA, account recovery, refresh-token handling, or session/device revocation. No external security review has been completed.

For local development, set `OIDC_ISSUER_URI` to an HTTPS issuer that supports OIDC discovery/JWKS, `OIDC_AUDIENCE` to the API's configured resource audience, and `OIDC_ALLOWED_CLIENT_ID` to the one authorized application client ID before starting the backend. `.env.example` contains placeholders only. Do not put access tokens or provider secrets in this repository.

Audit-event and financial-ledger triggers block ordinary SQL UPDATE, DELETE, and TRUNCATE operations on their protected tables, but they do not make the records tamper-proof: the migration owner or bootstrap superuser can alter or remove the triggers. Separate `nexofinanti_app` runtime and `nexofinanti_migrator` Flyway roles are implemented and verified through PostgreSQL 17 Testcontainers. On 2026-12-23, the developer's persistent PostgreSQL database was bootstrapped and migrated from V5 to V7 as `nexofinanti_migrator`; verification confirmed all 10 non-internal triggers, the V7 reversal trigger, and ownership of `public`, all 6 application tables, and `flyway_schema_history` by `nexofinanti_migrator`. Production migration-job/DBA separation remains operational work.

EUR amounts use Java `BigDecimal` and PostgreSQL `NUMERIC` with exactly two fractional digits. REST money values are decimal strings, normalized to two digits without rounding; values with non-zero precision beyond two digits and numeric JSON tokens are rejected. The final supported account-type set still requires a product decision; credit-card liability semantics are not implemented. Do not use this state for production financial data.

## Requirements

- JDK 21.
- Docker Desktop or a Docker-compatible daemon for PostgreSQL and Testcontainers integration tests.
- Maven Wrapper is included; no system Maven is needed after Java is installed.

## Local PostgreSQL

1. Copy `.env.example` to `.env`. Set `POSTGRES_PASSWORD` to a strong local-only bootstrap-administrator password. Do not reuse it for the application roles.
2. Start PostgreSQL from the repository root:

   ```powershell
   docker compose --env-file .env -f infra/local/compose.yaml up -d postgres
   ```

3. Stop any running Spring Boot process before changing database credentials and object ownership. Keep the PostgreSQL container and its existing volume running; do not remove or recreate the volume.

4. Provision the restricted roles and local secrets:

   ```powershell
   .\infra\local\bootstrap-runtime-roles.ps1
   ```

   The helper keeps `.env` ignored, creates or updates the `nexofinanti_migrator` and `nexofinanti_app` roles, and generates distinct local-only passwords when needed. It transfers ownership of the existing NexoFinanti tables, Flyway history, and trigger functions to the migration role without deleting database data. The `POSTGRES_USER` account remains a local bootstrap administrator and must never be used by the API.

5. Apply pending database migrations in a separate one-shot process:

   ```powershell
   .\infra\local\migrate-database.ps1
   ```

   The script reads only the Flyway connection settings from the Git-ignored `.env`, runs Flyway as `nexofinanti_migrator`, and restores the current PowerShell environment when it exits. It does not start the API.

6. Load only the runtime database settings and any configured OIDC values:

   ```powershell
   .\infra\local\load-backend-env.ps1
   ```

   The loader removes any inherited migration credentials and sets `DB_MIGRATION_ENABLED=false`. The long-running API therefore receives only `nexofinanti_app` database credentials.

7. Verify the backend from `backend/`, then start it:

   ```powershell
   Push-Location .\backend
   try {
       .\mvnw.cmd verify
       if ($LASTEXITCODE -ne 0) { throw 'Backend verification failed; API startup skipped.' }
       .\mvnw.cmd spring-boot:run
   }
   finally {
       Pop-Location
   }
   ```
`DB_USERNAME` / `DB_PASSWORD` are the restricted runtime credentials. `DB_MIGRATION_USERNAME` / `DB_MIGRATION_PASSWORD` are used only by the one-shot migration command and are not loaded into the backend process. Testcontainers integration tests explicitly enable Flyway with test-only migration credentials. Production must provision the roles through deployment infrastructure and supply migration credentials only to a dedicated migration job; the local scripts are for development only.

## Build and tests

From `backend/`:

```powershell
.\mvnw.cmd verify
```

The test suite uses PostgreSQL Testcontainers. If Docker is unavailable, those integration tests are skipped and PostgreSQL behavior has not been validated; H2 is not used as a substitute.

## API contract

See [OpenAPI](docs/api/openapi.yaml). All routes require an authenticated actor from the deployment's Spring Security integration.

## Not implemented in this phase

Statement import, budgets, savings goals, partial transaction adjustments, cross-currency transfers, paired transfer reversals, Python analytics, forecasts, AI, React UI, passkey enrollment/recovery, and deployment.

## Product and architecture documentation

- [PRD](docs/PRD.md)
- [Domain model](docs/domain/DOMAIN_MODEL.md)
- [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Threat model](docs/THREAT_MODEL.md)
- [Local development troubleshooting](docs/LOCAL_DEVELOPMENT_TROUBLESHOOTING.md)
- [Architecture decisions](docs/architecture/)
