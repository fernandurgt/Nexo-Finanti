# Local Development Troubleshooting Runbook

This runbook records the issues encountered while configuring Auth0, Postman, Spring Boot, and PostgreSQL for local NexoFinanti development on Windows 11 / PowerShell.

It is intended to prevent repeated troubleshooting and unsafe configuration changes. It does not replace the README, ADRs, or automated tests.

## Verified baseline

The following local flow was successfully exercised on 2026-12-28:

- Auth0 development tenant with a custom API using the Auth0 JWT profile and RS256.
- Native application using Authorization Code with PKCE (SHA-256).
- Postman Desktop obtaining an Auth0 access token for the API audience.
- Spring Boot OAuth2 Resource Server accepting the token.
- `GET http://localhost:8080/api/v1/accounts` returning HTTP 200 after PostgreSQL was restored.
- PostgreSQL 17 running in the existing Docker Compose container, published on host port 5433.

This proves the local authentication and read-request path used in that test. It is not a production-readiness or full authorization-isolation assessment.

## 1. PowerShell and environment configuration

### Do not execute dotenv assignments as PowerShell commands

This is valid syntax inside the root `.env` file:

```dotenv
OIDC_ISSUER_URI=https://YOUR_AUTH0_DOMAIN/
OIDC_AUDIENCE=https://YOUR_API_IDENTIFIER
OIDC_ALLOWED_CLIENT_ID=YOUR_NATIVE_APPLICATION_CLIENT_ID
```

Pasting `OIDC_ISSUER_URI=https://...` directly at a PowerShell prompt attempts to execute it as a command and fails.

Edit the root `.env` file instead:

```powershell
notepad .env
```

Save the file, then load it using the repository helper. Do not commit `.env`.

### Load variables in the same PowerShell session that starts Spring Boot

From the repository root:

```powershell
.\infra\local\load-backend-env.ps1
Push-Location .\backend
.\mvnw.cmd spring-boot:run
```

If the current directory is already `backend\`, use the correct relative path:

```powershell
..\infra\local\load-backend-env.ps1
.\mvnw.cmd spring-boot:run
```

The loader changes environment variables in the current PowerShell process. A Spring Boot process that is already running does not inherit later changes. Stop the old process with Ctrl+C, reload the environment, and start a new process after changing `.env`.

Useful safe checks (these print booleans, not credentials):

```powershell
[PSCustomObject]@{
    IssuerConfigured = -not [string]::IsNullOrWhiteSpace($env:OIDC_ISSUER_URI)
    AudienceConfigured = $env:OIDC_AUDIENCE -eq "https://YOUR_API_IDENTIFIER"
    ClientIdLoaded = -not [string]::IsNullOrWhiteSpace($env:OIDC_ALLOWED_CLIENT_ID)
    FlywayDisabled = $env:DB_MIGRATION_ENABLED -eq "false"
    MigrationCredentialsAbsent = (
        -not $env:DB_MIGRATION_USERNAME -and
        -not $env:DB_MIGRATION_PASSWORD
    )
}
```

For an exact client-ID comparison, paste the Client ID from the intended Auth0 Native application into a hidden/read-only comparison workflow; do not print the configured value:

```powershell
$auth0ClientId = Read-Host "Paste the Client ID from NexoFinanti Local Client"
$env:OIDC_ALLOWED_CLIENT_ID -ceq $auth0ClientId
```

Expected result: `True`.

## 2. Auth0 configuration checklist

Use one dedicated development tenant and keep the API and client application distinct.

- API JWT profile: `Auth0`.
- API signing algorithm: `RS256`.
- API JWE: disabled.
- API Identifier: use this exact value as `OIDC_AUDIENCE`.
- Native application: use its **Client ID** as `OIDC_ALLOWED_CLIENT_ID`.
- Issuer: use the exact HTTPS issuer shown by Auth0 discovery, including its trailing slash where present.
- The API audience and Native application Client ID are different values and must not be interchanged.
- Keep the Resource Server's client validation enabled. The backend accepts the signed `azp` and/or `client_id` claim only when every present value matches the configured allowed client ID.
- Do not change the token profile to avoid a validation error, accept arbitrary clients, or weaken issuer/audience/signature checks.

### Native application and Postman

- Use a Native application and Authorization Code with PKCE, challenge method SHA-256.
- A Native public client does not use a client secret. Leave Client Secret empty.
- Keep token sharing disabled in Postman.
- Use the callback URI that matches the actual Postman client:
  - Postman Desktop: `https://oauth.pstmn.io/v1/callback`
  - Postman Web: `https://oauth.pstmn.io/v1/browser-callback`
- The exact callback used by Postman must also be registered in Auth0 **Allowed Callback URLs**.
- Send the API `audience` in the Postman **Auth Request**. Do not add a conflicting or duplicated audience in the Token Request.
- Request the **Access Token**, not the ID Token, for API calls.
- After obtaining a token, click **Use Token**. Receiving a token is not the same as applying it to the collection/request.
- On the request, use **Inherit auth from parent** only when the token is configured on the parent collection.

### Auth0 user identity

- Confirm the exact email address in User Management before attempting login or password recovery.
- Do not create duplicate users to work around a mistyped email. Correct the existing user's email and complete its verification flow.
- Email is not the financial ownership identifier. The backend derives ownership from the validated OIDC issuer and subject (`iss` + `sub`).

## 3. Postman request checklist

For the accounts smoke test:

- Method selector: `GET`.
- URL field only: `http://localhost:8080/api/v1/accounts`.
- Do not type `GET` into the URL field; this previously produced malformed requests such as `GET GET http://...`.
- Authorization: inherit the collection's OAuth 2.0 token.
- Use a recently issued **Access Token** and click **Use Token** after issuing it.
- A successful read request may return `200 OK` with `[]` when the authenticated user has no accounts yet.

Never paste a Bearer token into chat, screenshots, issue trackers, source code, or shared Postman collections. Redact the entire `Authorization` header before sharing a Postman Console capture. If a token is exposed, stop reusing it and obtain a fresh token; assume the exposed token remains usable until its expiry unless the provider's documented revocation mechanism says otherwise.

Do not manually copy token text from arbitrary Postman UI areas or infer its JWT format from clipboard contents. A failed manual decode can simply mean the clipboard did not contain exactly the token. Prefer the backend's actual validation result and the Postman response status.

## 4. PostgreSQL and Docker Desktop

The local NexoFinanti configuration uses:

- PostgreSQL 17 Docker image: `postgres:17-alpine`.
- Host port: `5433` (configured by `POSTGRES_HOST_PORT=5433`).
- Container port: `5432`.
- JDBC URL: `jdbc:postgresql://localhost:5433/nexofinanti`.
- Runtime DB user: `nexofinanti_app`.
- Migration DB user: `nexofinanti_migrator`.

A separate Windows PostgreSQL 18 service was found listening on host port 5432. Do not assume that an open port 5432 is the NexoFinanti database, and do not change `DB_URL` to 5432 just because that port responds.

### Preflight

Start Docker Desktop and wait until the Docker Engine is running. Then, from the repository root:

```powershell
docker info --format '{{.ServerVersion}}'
docker compose --env-file .env -f infra/local/compose.yaml ps postgres
docker compose --env-file .env -f infra/local/compose.yaml exec postgres sh -lc 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
Test-NetConnection localhost -Port 5433 -InformationLevel Quiet
```

Expected: the existing `local-postgres-1` container is `Up` (preferably `healthy`), `pg_isready` reports `accepting connections`, and the host-port test returns `True`.

If the existing container is stopped, start that service without removing its data:

```powershell
docker compose --env-file .env -f infra/local/compose.yaml up -d postgres
```

The service definition uses the persistent named volume `postgres-data`. Do not run `docker compose down -v`, `docker volume prune`, remove/recreate the volume, or terminate the separate Windows PostgreSQL process as a troubleshooting shortcut.

### Database-related HTTP 500

A JDBC `Connection refused` under `CannotCreateTransactionException` is a database connectivity problem, not an OIDC validation problem. Check Docker Engine, container health, `DB_URL`, and host port 5433 before changing application code or database privileges.

## 5. Error-to-action guide

| Symptom | Likely layer / meaning | Correct next action |
|---|---|---|
| PowerShell says `OIDC_ISSUER_URI=...` is not a cmdlet | dotenv syntax was pasted into PowerShell | Edit root `.env`; run the environment loader |
| Loader path is not recognized | Current working directory is not the repository root | From repo root use ` .\infra\local\load-backend-env.ps1`; from `backend\` use `..\infra\local\load-backend-env.ps1` |
| `Jwt expired at ...` / HTTP 401 | Postman is still using an expired saved token | Obtain a fresh Access Token, click **Use Token**, and confirm the collection/request uses the new entry |
| `Token client is missing or not allowed` / HTTP 401 | `OIDC_ALLOWED_CLIENT_ID` does not match the token's authorized client claim, or the running process has stale environment | Compare with the intended Native app Client ID; reload the environment and restart Spring Boot |
| OAuth redirect/callback error | Callback configured in Postman differs from Auth0 Allowed Callback URLs | Match the exact Desktop or Web callback URI on both sides |
| Postman displays `GET GET http://...` or invalid protocol | HTTP method was typed into the URL field | Select GET in the method dropdown; URL field contains only the URL |
| HTTP 500 with JDBC `Connection refused` | PostgreSQL endpoint is unavailable or wrong | Restore Docker Desktop and the existing PG17 container; verify host port 5433 |
| HTTP 200 from `GET /api/v1/accounts` | Token accepted and read path reached the database | Record the test result; continue with no-token and owner-isolation tests |

Do not weaken JWT validation, open the API anonymously, switch to a privileged DB user, or rerun migrations to work around these symptoms.

## 6. Verified recovery sequence from 2026-12-28

The local issues were resolved in this order:

1. Corrected the Auth0 user email to the real address and successfully authenticated.
2. Configured the API audience and the Native application's Client ID correctly.
3. Replaced an expired Postman access token with a fresh one and applied it using **Use Token**.
4. Corrected the mismatch between the configured allowed Client ID and the Auth0 Native application Client ID.
5. Identified that the API's HTTP 500 was caused by PostgreSQL connection refusal, not by Auth0.
6. Started Docker Desktop and brought the existing `local-postgres-1` PostgreSQL 17 container back up on host port 5433.
7. Loaded the environment from the correct working directory and restarted Spring Boot in the same PowerShell session.
8. Confirmed `GET http://localhost:8080/api/v1/accounts` returned HTTP 200.

The successful response proves this local authenticated read path worked at that time. It does not replace the remaining security checks.

## 7. Remaining validation

Before treating the local integration as fully verified, also record evidence for:

- A request to a protected endpoint without a Bearer token returning HTTP 401.
- An expired or invalid token being rejected with HTTP 401.
- Two different Auth0 subjects receiving distinct owner scopes; user B must not read user A's accounts.
- The API process using only `nexofinanti_app` database credentials with Flyway disabled.
- The existing migration and runtime role separation remaining intact.

Keep access tokens, passwords, client secrets, and the contents of `.env` out of Git and out of shared diagnostics.
