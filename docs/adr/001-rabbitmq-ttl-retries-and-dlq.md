# ADR 001: RabbitMQ TTL Retry Queues and Dead-Letter Queue for Outbound Delivery

## Status

Accepted

## Context

Webhook delivery targets third-party HTTP endpoints with unpredictable latency, intermittent 5xx errors, and occasional downtime. Executing outbound HTTP calls synchronously inside the `POST /api/v1/events` request handler would couple ingestion availability and tail latency to slow downstream receivers and quickly exhaust servlet worker threads.

We evaluated three asynchronous delivery approaches:

1. **Blocking HTTP delivery with in-process retries** — simple, but ties up HTTP threads and loses retry state on process restarts.
2. **Apache Kafka** — high throughput for partitioned event streaming, but lacks native per-message delayed redelivery and dead-letter routing without building custom retry topics, consumer pause/resume logic, or a separate scheduler.
3. **RabbitMQ with TTL retry queues and a Dead-Letter Queue (DLQ)** — supports durable work queues, per-queue message TTLs (`x-message-ttl`), and dead-letter exchange routing out of the box.

## Decision

We decouple ingestion from delivery using RabbitMQ:

- Ingested events are persisted in PostgreSQL first, and `DeliveryJob` messages are published to `hookline.events.exchange` only after transaction commit (`TransactionSynchronizationManager.afterCommit`).
- Consumers pull jobs from `hookline.delivery.queue` and perform outbound HTTP POST requests using `RestClient` with explicit connect (`5s`) and read (`10s`) timeouts.
- Transient failures route `attemptNumber + 1` to dedicated TTL retry queues (`hookline.retry.1`, `hookline.retry.2`, `hookline.retry.3` with default delays of `10s`, `60s`, and `300s`), each configured to dead-letter back to `hookline.events.exchange` on expiry.
- Once `attemptNumber >= maxAttempts`, the event status transitions to `DLQ`, the attempt is recorded as `FAILED`, and the job is routed to `hookline.dlx` / `hookline.dlq`. Operators can re-queue `DLQ` or `FAILED` events via `POST /api/v1/events/{id}/replay`.

## Consequences

- **Positive:** Ingestion stays fast (`202 Accepted`) regardless of downstream endpoint health; retry schedules survive service restarts; backoff delays are configurable via `application.yml` (allowing sub-second delays in Testcontainers integration tests).
- **Positive:** No external scheduler or polling loop is required to drive delayed retries.
- **Trade-off:** Using per-queue TTLs relies on fixed retry tiers rather than arbitrary per-message jitter, and changing a queue's `x-message-ttl` in an existing RabbitMQ broker requires recreating the queue.
