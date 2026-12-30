# hookline

Multi-tenant webhook and payment event engine built for reliable asynchronous delivery, idempotent ingestion, and verifiable outbound signing. Incoming events are authenticated per tenant, rate-limited and deduplicated in Redis, persisted in PostgreSQL, and dispatched asynchronously through RabbitMQ with HMAC-SHA256 signatures, exponential backoff retries, dead-letter queuing, and replay support.

## Architecture

```mermaid
flowchart LR
    Client["Client / Producer"] -->|POST /api/v1/events<br/>X-API-Key + Idempotency-Key| API["Spring Boot 4.2 API"]
    Dashboard["React + TypeScript Dashboard"] -->|REST API| API

    API -->|Lua Rate Limit &<br/>SETNX Idempotency| Redis[("Redis 8")]
    API -->|Persist Event &<br/>Query Endpoints| Postgres[("PostgreSQL 19")]
    API -->|After-Commit<br/>DeliveryJob| Exchange["RabbitMQ 4<br/>hookline.events.exchange"]

    Exchange --> DeliveryQ["hookline.delivery.queue"]
    DeliveryQ --> Worker["Async Delivery Worker"]
    Worker -->|Record Attempts &<br/>Update Status| Postgres
    Worker -->|Signed POST<br/>X-Hookline-Signature| Target["Webhook Target URL"]

    Worker -->|Retryable Failure| RetryQ["TTL Retry Queues<br/>retry.1 / retry.2 / retry.3"]
    RetryQ -->|TTL Expiry| Exchange
    Worker -->|Max Attempts Exhausted| DLQ["hookline.dlx / hookline.dlq"]
```

## Tech Stack

- **Backend:** Java 25, Spring Boot 4.2.1, Spring Data JPA, Liquibase 5, Spring Data Redis, Spring RabbitMQ, Testcontainers 2
- **Data & Messaging:** PostgreSQL 19, Redis 8 (Valkey 8 on AWS), RabbitMQ 4
- **Frontend:** React 19, TypeScript, Vite 8, Tailwind CSS v4, Vitest
- **Infrastructure:** Docker Compose, multi-stage Dockerfiles, Terraform (AWS), GitHub Actions

## Local Quickstart

### 1. Start Backing Services

```bash
docker compose up -d
```

Local service endpoints:

- PostgreSQL 19: `localhost:5432` (`hookline` / `hookline`, db: `hookline`)
- Redis 8: `localhost:6379`
- RabbitMQ 4: `localhost:5672` (Management UI: `http://localhost:15672`, `hookline` / `hookline`)

### 2. Run the Backend & Frontend

```bash
# Terminal 1 — Backend API (http://localhost:8080)
cd backend
./mvnw spring-boot:run

# Terminal 2 — Dashboard UI (http://localhost:5173)
cd frontend
npm ci
npm run dev
```

### 3. End-to-End Walkthrough (`curl`)

```bash
# 1. Create a tenant (returns raw API key and HMAC signing secret once)
curl -s -X POST http://localhost:8080/api/v1/tenants \
  -H "Content-Type: application/json" \
  -d '{"name":"Acme Payments","rateLimitPerMinute":60}'

# 2. Register a webhook endpoint for the tenant
curl -s -X POST http://localhost:8080/api/v1/endpoints \
  -H "Content-Type: application/json" \
  -H "X-API-Key: <API_KEY>" \
  -d '{"url":"https://webhook.site/<your-id>","eventTypes":["payment.succeeded"]}'

# 3. Ingest an idempotent event (returns 202 Accepted; re-sending returns 200 OK with X-Idempotent-Replayed: true)
curl -i -X POST http://localhost:8080/api/v1/events \
  -H "Content-Type: application/json" \
  -H "X-API-Key: <API_KEY>" \
  -H "Idempotency-Key: pay-order-1001" \
  -d '{"eventType":"payment.succeeded","payload":{"orderId":"ord_1001","amount":4999,"currency":"USD"}}'
```

Inspect delivery attempts or replay a `DLQ`/`FAILED` event:

```bash
curl -s http://localhost:8080/api/v1/events/<EVENT_ID>/attempts -H "X-API-Key: <API_KEY>"
curl -s -X POST http://localhost:8080/api/v1/events/<EVENT_ID>/replay -H "X-API-Key: <API_KEY>"
```

## Testing

```bash
# Backend integration tests (Testcontainers: PostgreSQL 19, Redis 8, RabbitMQ 4)
cd backend && ./mvnw test

# Frontend lint, unit/component tests, and production build
cd frontend && npm run lint && npm run test && npm run build
```

## Architecture Decision Records

- [ADR 001: RabbitMQ TTL Retry Queues and Dead-Letter Queue](docs/adr/001-rabbitmq-ttl-retries-and-dlq.md)
- [ADR 002: Atomic Redis Lua Rate Limiting and SETNX Idempotency Keys](docs/adr/002-redis-lua-rate-limiting-and-idempotency.md)
- [ADR 003: Credential Security — SHA-256 API Keys, AES-256-GCM Secrets, and HMAC-SHA256 Signatures](docs/adr/003-credential-security-sha256-aes-gcm-hmac.md)

## AWS Deployment (Terraform)

The `infra/` directory provisions a VPC, RDS PostgreSQL, ElastiCache Valkey, Amazon MQ for RabbitMQ, ECR, ECS Fargate + ALB, AWS Secrets Manager, and an S3 + CloudFront static dashboard configured for low-cost demo spin-up and teardown.

```bash
cd infra
cp terraform.tfvars.example terraform.tfvars
# Set sensitive values via TF_VAR_db_password, TF_VAR_mq_password, TF_VAR_hookline_encryption_key

terraform init
terraform plan
terraform apply

# Tear down all resources when finished
terraform destroy
```
