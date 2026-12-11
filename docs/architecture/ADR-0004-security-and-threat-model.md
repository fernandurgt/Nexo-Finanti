# ADR-0004: Security Architecture and Threat-Model Baseline

- Status: Accepted as design constraints; implementation pending
- Date: 2026-12-11

## Security objectives

Protect confidentiality and integrity of personal financial data, prevent unauthorized operations, limit account-takeover impact, detect relevant access anomalies, and support safe recovery and investigation.

## Controls to design and validate

### Identity and sessions
- Prefer WebAuthn/passkeys through a well-maintained identity provider or security-reviewed implementation.
- Define MFA and recovery policy; recovery must not be weaker than the primary authentication path.
- Use controlled session lifetime, rotation/revocation, and CSRF protection where cookie-based sessions are used.
- Provide active session/device inventory where the identity architecture supports reliable revocation.
- Do not treat IP address or device fingerprint as proof of identity.

### Authorization and API
- Deny by default; derive the user subject from validated authentication context.
- Enforce owner-scoped access for every read, write, export, background job, and analytics request.
- Apply request validation, payload/file limits, rate limits, and safe error responses.
- Add negative tests for IDOR/BOLA, privilege escalation, cross-user exports, and session revocation.

### Data protection
- Minimize personal and financial data in logs, traces, analytics requests, and AI prompts.
- Use TLS in transit and managed encryption at rest; document key and rotation responsibilities.
- Keep secrets out of source, images, logs, and test fixtures.
- Define retention/deletion for imported statements, audit records, and derived analytics.

### Imports and AI
- Treat uploaded files, descriptions, and imported text as untrusted input.
- Validate content and resource limits; preview before applying; make confirmation idempotent.
- Keep LLM access read-only and allowlisted; enforce user authorization before tool execution.
- Test prompt injection, data exfiltration attempts, malformed outputs, provider timeouts, and cross-user isolation.

### Detection and response
- Emit privacy-safe security events for authentication, recovery, session changes, exports, and high-risk actions.
- Use risk signals for step-up verification and alerting; avoid claiming automated detection prevents all account compromise.
- Document user notification, session revocation, credential rotation, backup restoration, and incident triage.

## Initial threat scenarios

| Threat | Assets / impact | Required mitigations and tests |
|---|---|---|
| Credential stuffing / brute force | Account takeover | Rate limits, passkeys/MFA, monitoring, recovery controls |
| Stolen session | Financial data exposure | Short sessions, rotation, revocation, step-up verification |
| IDOR/BOLA | Cross-user account/transaction access | Owner-scoped queries and negative tests |
| Malicious statement file | Data corruption or resource exhaustion | File limits, parser hardening, isolated processing, preview |
| Prompt injection in imported text | Unauthorized AI tool use or data leakage | No arbitrary tools, strict schemas, server-side authorization |
| Service credential compromise | Unauthorized internal calls | Narrow scopes, rotation, network controls, auditing |
| Sensitive telemetry leakage | Privacy breach | Allowlists, redaction tests, retention limits |

## Acceptance rule

A documented control is not a validated control. Each mitigation must map to code, a test, operational configuration, or an explicitly accepted residual risk. A formal review is required before production use.
