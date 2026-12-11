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

## 4. Security requirements

- Authenticate every protected request and derive user identity from trusted authentication context.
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

This document is not a penetration test, certification, or proof of resistance to compromise. Threat likelihood and impact must be revisited after implementation, provider selection, data-flow review, and deployment design. No control should be marked complete until implementation and evidence exist.
