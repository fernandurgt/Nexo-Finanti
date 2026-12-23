# NexoFinanti Threat Model — Initial Baseline

**Status:** Design baseline; not a completed security assessment  
**Scope:** Web application, Java API, PostgreSQL, Python analytics service, imports, AI provider integration, and operational telemetry.

## 1. Assets

- Personal financial accounts, transactions, categories, budgets, and goals.
- Authentication credentials, recovery factors, sessions, and device references.
- Imported statements and parsed transaction candidates.
- Forecast inputs, outputs, assumptions, and AI conversation context.
- Audit/security events, service credentials, encryption keys, and deployment secrets.

## 2. Trust boundaries

1. Browser/mobile client to public API.
2. User identity provider to Java API.
3. Java financial core to PostgreSQL.
4. Java API to Python analytics service.
5. Application/analytics to external LLM provider.
6. User-uploaded files to import parser and processing workers.
7. Runtime services to logs, metrics, traces, and alerting infrastructure.

## 3. Threat scenarios

| Scenario | Primary concern | Required control direction |
|---|---|---|
| Credential stuffing or brute force | Account takeover | Passkeys/MFA, rate limits, monitoring, safe recovery |
| Stolen session or CSRF | Unauthorized access/action | Session rotation/revocation, secure cookies, CSRF controls |
| BOLA/IDOR | Cross-user financial data access | User scoping on every query and negative authorization tests |
| Privilege escalation | Unauthorized export or security action | Server-side policy checks, least privilege, step-up authentication |
| Malicious CSV or parser exploit | Data corruption, injection, resource exhaustion | Size/type limits, safe parser, isolated processing, preview and explicit confirmation |
| Duplicate import/retry race | Duplicate or inconsistent records | Fingerprints, scoped idempotency, DB uniqueness and transactions |
| Prompt injection in transaction descriptions | Unauthorized tool use or data exposure | Read-only allowlisted tools, strict schemas, no arbitrary SQL/URL or write tools |
| Compromised Python service credential | Excessive internal data access | Narrow scopes, user/purpose binding, rotation, request auditing |
| Sensitive data in telemetry | Privacy breach | Data minimization, allowlisted fields, redaction tests and retention |
| Backup or secret exposure | Broad data compromise | Managed encryption, least privilege, recovery testing and key rotation |
| Forged, expired, or misdirected JWT | Unauthorized API access or frontend ID-token accepted as API authorization | Spring Security JWT decoder with trusted OIDC/JWKS discovery, exact issuer, API-audience and timestamp validation; reject missing/blank identity claims |
| Stolen bearer access token | Attacker acts as the token subject until expiry or provider revocation takes effect | TLS, short provider-controlled token lifetime and safe handling are required; this API has no token/session revocation inventory or refresh-token lifecycle |
| Issuer or subject identity collision/mapping drift | Cross-provider users could be conflated or an account could become inaccessible | Derive owner from exact case-sensitive `(iss, sub)` using length-prefixed UTF-8 SHA-256; one configured issuer only; explicit identity-link model required before multi-provider linking or migration |
| Another application sharing the OIDC project audience calls the API | A valid token for the same project could be mistaken for an authorized API client | Require `OIDC_ALLOWED_CLIENT_ID`; after signature and existing claim validation, require `client_id` and/or `azp` to exactly match; if both are present both must match. `aud` alone is not a client allowlist. |
| Compromised application database credentials or SQL injection | Unauthorized DDL, audit/ledger mutation, or cross-owner data access | Separate the runtime login from the Flyway schema owner; grant only reviewed table/column operations; revoke runtime DDL, DELETE, TRUNCATE, and trigger-function EXECUTE. Tenant row isolation remains application-enforced until a separately reviewed RLS design exists. |

## 4. Security requirements

- Authenticate every protected request and derive user identity from trusted authentication context.
- The current API resource server trusts one configured HTTPS OIDC issuer. Spring Security discovers signing keys through issuer metadata/JWKS and validates signature, exact issuer, API audience, `exp`, `nbf`, and non-blank issuer/subject; no email, username, display name, or client identity header grants ownership.
- The API additionally requires the signed JWT `client_id` and/or `azp` to match one configured allowed client ID. Both are checked when present. This restricts callers when multiple applications share a project audience; client identity from request headers, query, or body is never used.
- The `(iss, sub)` SHA-256 actor mapping is deterministic and case-sensitive. It is scoped to the trusted issuer, not a user-account linking strategy. A separately reviewed identity-link model is needed for additional issuers or account migration.
- The PostgreSQL runtime/migration role separation is implemented and verified with PostgreSQL 17 Testcontainers and GitHub Actions. `nexofinanti_migrator` owns the application schema, Flyway history, and trigger functions; `nexofinanti_app` receives only the reviewed runtime allowlist (SELECT/INSERT on required business tables, INSERT on audit events, and column-scoped UPDATE on idempotency response fields). The runtime role has no schema CREATE, DDL, DELETE, TRUNCATE, sequence, Flyway-history, or direct trigger-function EXECUTE privileges. The developer's persistent PostgreSQL bootstrap and V6/V7 migrations were executed and verified on 2026-12-23; production migration-job wiring remains outstanding.
- The runtime database grants are table-level, not row-level. Owner isolation remains enforced by application queries; a compromised runtime process or SQL injection could still read or write rows belonging to other owners. PostgreSQL row-level security is not implemented in this phase.
- Bearer-token validation does not provide interactive login, provider provisioning, account recovery, refresh-token storage, or session/device revocation. Token theft remains an exposure until token expiry or issuer-side action.
- CSRF remains disabled only while this API uses stateless Bearer tokens and does not authenticate browser requests with cookies.
- Authorize every resource access against the authenticated user; do not rely on obscurity of identifiers.
- Use phishing-resistant authentication where practical and make recovery at least as strong as normal access.
- Require explicit user confirmation before imported data changes financial records.
- Treat all imported text as untrusted; never allow it to override system instructions or tool policy.
- Bind every analytics request to a user scope and specific purpose after Java authorization.
- Minimize external AI payloads; do not send raw statement files or unnecessary transaction descriptions.
- Protect secrets and service credentials with managed storage and rotation.
- Log security events without recording passwords, tokens, full statement rows, or unnecessary personal data.

## 5. Verification plan

- Cross-user read/write/export tests for every resource.
- Authentication abuse, recovery, session revocation, and CSRF tests.
- Malformed/oversized file tests and import idempotency/duplicate tests.
- Prompt-injection and tool-boundary evaluation cases.
- Python service authorization, timeout, and credential-scope tests.
- Secret scanning, dependency scanning, static analysis, and container checks in CI.
- Restore exercise and incident-response walkthrough before production.

## 6. Residual risks and limitations

The implemented local runtime/migration role split reduces the impact of a stolen application database credential but does not provide row-level tenant isolation. The migration role owns schema objects and can change triggers or grants; the PostgreSQL bootstrap superuser can also bypass these protections. The local bootstrap helper and V6/V7 migrations were validated against the developer's persistent PostgreSQL database on 2026-12-23. Production still requires separate migration-job credential delivery, restricted DBA access, backup/restore controls, and operational review. Production still requires separate migration-job credential delivery, restricted DBA access, backup/restore controls, and operational review. Local auto-Flyway startup loads migration credentials into the backend process for convenience; production migration-job wiring is not implemented.

This document is not a penetration test, certification, or proof of resistance to compromise. Threat likelihood and impact must be revisited after implementation, provider selection, data-flow review, and deployment design. No control should be marked complete until implementation and evidence exist.
