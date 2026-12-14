# ADR-0008: OIDC Resource Server and Actor Identity

- **Status:** Accepted for the backend API slice
- **Date:** 2026-12-13

## Context

Financial ownership must come from a verifiable authentication boundary, not a username, email address, request header, or caller-selected account identifier. The API needs to validate access tokens without coupling the Java service to a particular identity vendor. This decision covers API authentication only; it does not define the complete user identity and session product.

## Decision

The API is a stateless Spring Security OAuth2 Resource Server that trusts one explicitly configured OIDC issuer. Deployments provide `OIDC_ISSUER_URI`, `OIDC_AUDIENCE`, and `OIDC_ALLOWED_CLIENT_ID`; missing or blank values fail closed. The configured issuer must be HTTPS. Spring Security uses issuer metadata/JWKS discovery and its supported JWT decoder to validate the cryptographic signature, exact issuer, API audience, expiration, not-before, and non-blank issuer and subject. The API audience is a resource identifier distinct from the frontend OIDC client ID. A project audience can be shared by multiple applications, so it does not by itself prove which authorized client called the API. After cryptographic decoding and the existing validators, the API requires at least one signed JWT `client_id` or `azp` claim. Each present claim must exactly and case-sensitively match the one configured allowed client ID. If both are present, both must match; missing, blank, malformed, conflicting, or unexpected values are rejected before controller access. This remains provider-neutral and does not trust request-supplied client identifiers.

The internal `ActorId` is `oidc:<lowercase SHA-256 hex>` over the exact issuer and subject encoded as length-prefixed UTF-8 fields. Both values are case-sensitive. This avoids treating mutable or potentially reassigned email, username, or display-name claims as a financial owner identity. Authentication handling accepts a validated Spring `JwtAuthenticationToken`; it does not fall back to `Authentication.getName()`.

Only one issuer is trusted in this delivery. The identity mapping is deterministic within that issuer and is not an account-linking mechanism. Supporting another issuer, changing providers, or migrating accounts requires an explicit internal identity-link model, ownership migration plan, and user-support policy before enabling those writes.

## Consequences

- The API does not provide interactive login, registration, Authorization Code + PKCE, provider tenant setup, passkeys, MFA, recovery, refresh-token storage/rotation, session/device inventory, or revocation.
- Bearer access-token theft remains a risk until token expiry or issuer-side invalidation. The application cannot inventory or revoke sessions in this slice.
- Provider-neutral code still requires deployment configuration for an OIDC issuer that issues signed JWT access tokens with the expected API audience. No issuer or tenant is selected in this repository.
- Opaque access tokens are not accepted. Token introspection would require a separately reviewed design covering authenticated introspection, availability, caching, audience and scope semantics, and failure behavior.
- CSRF is disabled only while API authentication is stateless Bearer-token authentication and no cookie-authenticated browser session is introduced.
- This decision does not close the Phase 2 exit gate, privacy review, or external security review, and does not claim production readiness.

## Verification

Automated tests use generated local RSA keys to exercise signed Bearer-token authentication and reject missing authentication, invalid signatures, unsigned or disallowed-algorithm JWTs, wrong issuer/audience, frontend-only audiences, expired/not-yet-valid tokens, missing/blank subjects, and absent or unauthorized client claims. They accept matching `client_id`, matching `azp` alone, and matching pairs; they reject conflicting pairs. Configuration tests verify missing/blank allowed-client settings fail closed. Identity tests cover deterministic mapping, case sensitivity, issuer/subject separation, and rejection of non-JWT principals. PostgreSQL ownership tests exercise the mapped actor against persisted financial resources.
