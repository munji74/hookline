# ADR 003: Credential Security — SHA-256 API Keys, AES-256-GCM Secrets, and HMAC-SHA256 Signatures

## Status

Accepted

## Context

`hookline` handles two distinct classes of tenant credentials with different runtime access patterns:

1. **Tenant API keys (`X-API-Key`):** Used to authenticate inbound requests. The server only needs to verify that an incoming key matches a stored tenant; it never needs to recover the plaintext key.
2. **Webhook signing secrets (`whsec_*`):** Used by the async delivery worker to sign outbound webhook payloads so downstream consumers can verify authenticity and prevent replay attacks. The server must be able to recover the raw secret at delivery time.

Storing either credential in plaintext in PostgreSQL would expose tenants if a database backup or read-only replica were compromised.

## Decision

We apply distinct cryptographic controls matching each credential's lifecycle:

- **API Keys (`hl_live_*`):** Generated with 32 bytes of `SecureRandom` entropy, returned once on `POST /api/v1/tenants`, and persisted strictly as a hex-encoded `SHA-256` digest (`tenants.api_key_hash`). Because keys are high-entropy random tokens (256 bits) rather than low-entropy user passwords, fast constant-length SHA-256 hashing enables indexed lookup on every API request without brute-force exposure.
- **Signing Secrets (`whsec_*`):** Generated with 32 bytes of `SecureRandom` entropy, returned once on tenant creation, and encrypted at rest using `AES-256-GCM` (`tenants.signing_secret_encrypted`) with a random 12-byte IV per secret and a 128-bit authentication tag derived from `HOOKLINE_ENCRYPTION_KEY` (stored in AWS Secrets Manager in production).
- **Outbound Webhook Signing:** Each delivery computes `HMAC-SHA256(signingSecret, "{unixTimestamp}.{rawJsonPayload}")` and attaches `X-Hookline-Signature: t={unixTimestamp},v1={hmacHex}` alongside `X-Hookline-Event-Id`, `X-Hookline-Event-Type`, and `X-Hookline-Delivery-Attempt`. Including the timestamp in the signed input allows receivers to reject stale replayed requests.

## Consequences

- **Positive:** Database compromise does not leak raw API keys or plaintext signing secrets; outbound webhooks are tamper-evident and replay-resistant.
- **Positive:** Zero third-party crypto dependencies — implemented with standard JDK `MessageDigest`, `Cipher` (`AES/GCM/NoPadding`), and `Mac` (`HmacSHA256`).
- **Trade-off:** Rotating `HOOKLINE_ENCRYPTION_KEY` requires re-encrypting stored `signing_secret_encrypted` values (a future key-version prefix can support zero-downtime key rotation).
