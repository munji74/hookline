# ADR 002: Atomic Redis Lua Rate Limiting and SETNX Idempotency Keys

## Status

Accepted

## Context

Payment and webhook producers frequently retry HTTP requests when network timeouts occur, and misconfigured or bursty tenants can flood the ingestion API. Both protections sit on the hot path of `POST /api/v1/events` and must remain accurate under concurrent requests across multiple backend replicas:

- Naive check-then-increment rate limiting (`GET`, compare, `INCR`, `EXPIRE`) suffers from race conditions and can leave keys without a TTL if a process crashes between `INCR` and `EXPIRE`.
- Relying solely on PostgreSQL unique-constraint violations for idempotency pushes duplicate traffic straight into database writes and connection pools.

## Decision

We use Redis 8 as the fast coordination layer in front of PostgreSQL:

1. **Per-Tenant Rate Limiting (`RateLimiterService`):**
   - Uses a fixed 60-second window keyed by `ratelimit:{tenantId}:{epochMinute}`.
   - Executes a single atomic Redis Lua script that runs `INCR`, conditionally sets `EXPIRE` when the counter reaches `1`, and returns `{currentCount, ttl}`.
   - Requests exceeding `tenant.rateLimitPerMinute` fail fast with `429 Too Many Requests`, `Retry-After`, and `X-RateLimit-Remaining: 0`.
2. **Idempotency Enforcement (`IdempotencyService`):**
   - Requires a non-blank `Idempotency-Key` header on `POST /api/v1/events`.
   - Claims `idempotency:{tenantId}:{idempotencyKey}` atomically via `SETNX` (`setIfAbsent`) with a `"PENDING"` sentinel and a 24-hour TTL before inserting into PostgreSQL, then updates the value to the persisted `eventId`.
   - Concurrent or repeat requests see the existing key and return the original event with `200 OK` and `X-Idempotent-Replayed: true` without creating a duplicate row.
   - PostgreSQL retains a composite unique constraint (`uk_events_tenant_idempotency_key`) as the durable source of truth if a Redis key expires after 24 hours.

## Consequences

- **Positive:** Eliminates rate-limit race conditions and orphan keys without distributed locks; absorbs duplicate retries in Redis before hitting PostgreSQL.
- **Positive:** Scales horizontally across stateless Spring Boot replicas behind an ALB.
- **Trade-off:** Fixed-window rate limiting allows brief boundary bursts up to 2x across adjacent minute boundaries; Redis availability is required on the ingestion path.
