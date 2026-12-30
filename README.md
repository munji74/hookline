# hookline

Multi-tenant webhook and payment event engine built for reliable asynchronous delivery, idempotent ingestion, and verifiable outbound signing. Incoming events are deduplicated and rate-limited per tenant before being queued for HMAC-SHA256 signed delivery with exponential backoff retries, dead-letter queuing, and replay support.

## Tech Stack

- **Backend:** Java 21+, Spring Boot 4.2.x, Liquibase, Testcontainers
- **Data & Messaging:** PostgreSQL 19, Redis 8, RabbitMQ 4
- **Frontend:** React, TypeScript, Vite, Tailwind CSS
- **Infrastructure:** Terraform (AWS), Docker Compose, GitHub Actions

## Local Setup

Prerequisites: Docker (with Compose plugin).

Start the local backing services (PostgreSQL, Redis, RabbitMQ):

```bash
docker compose up -d
```

Service endpoints:

- PostgreSQL: `localhost:5432` (database: `hookline`, user/password: `hookline`/`hookline`)
- Redis: `localhost:6379`
- RabbitMQ AMQP: `localhost:5672`
- RabbitMQ Management UI: `http://localhost:15672` (user/password: `hookline`/`hookline`)

Stop and remove containers:

```bash
docker compose down
```
