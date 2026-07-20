# Fraud Rule Engine

A production-grade, real-time fraud screening service built with Java 25, Spring Boot 3.5, and a multi-module Maven layout. Transactions are evaluated synchronously via REST and asynchronously via Kafka. Six independent fraud rules — each returning a risk score — are composed by a rule engine that aggregates scores into a final decision (`APPROVED`, `FLAGGED`, or `BLOCKED`).

## Architecture

```
transaction-service  →  Kafka (fraud.transactions)
                                   ↓
                         fraud-service (consumer + REST API)
                                   ↓
                         PostgreSQL (audit trail)
                         Redis      (velocity / geo / dedup caches)
```

### Modules

| Module | Purpose |
|---|---|
| `fraud-common` | Shared DTOs, domain events |
| `fraud-service` | Rule engine, REST API, Kafka consumer, persistence |
| `transaction-service` | Synthetic transaction publisher (load simulation) |

### Fraud rules

| Rule | Score | Trigger |
|---|---|---|
| `CountryBlocklistRule` | 80 | Country on blocklist (KP, IR, SY, CU, MM, LY, SD, ZW) |
| `AmountThresholdRule` | 50 | Transaction ≥ R 50 000 |
| `GeographicAnomalyRule` | 45 | Transaction country differs from last-seen country |
| `NewAccountHighValueRule` | 40 | Account < 30 days old with amount ≥ R 10 000 |
| `VelocityRule` | 40 | > 5 transactions in 1 minute per customer |
| `MerchantRiskRule` | 35 | High-risk MCC code (e.g. gambling, crypto, wire transfer) |
| `DuplicateDetectionRule` | 55 | Repeated fingerprint (merchant + amount + account) within 5 minutes |
| `TimeOfDayRule` | 20 | Transaction between 00:00 – 04:59 SAST |
| `IdempotencyRule` | 60 / 409 | Duplicate `transactionId` → 409 Conflict (service layer) |

Decision thresholds: score ≥ 70 → `BLOCKED`; score ≥ 30 → `FLAGGED`; otherwise `APPROVED`.

## Prerequisites

- Java 25 (e.g. via [SDKMAN](https://sdkman.io/): `sdk install java 25-open`)
- Docker + Docker Compose (Rancher Desktop, Docker Desktop, or Colima)
- Maven 3.9+ (or use the `./mvnw` wrapper if present)

## Running locally

```bash
# 1. Start all infrastructure and services
docker compose up --build

# 2. Wait for fraud-service to be healthy (≈ 60 s)
docker compose ps        # fraud-service should show "(healthy)"
```

The following ports are exposed:

| Service | URL |
|---|---|
| fraud-service REST API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Kafka UI | http://localhost:8090 |
| Redis Commander | http://localhost:8091 |
| PostgreSQL | localhost:5432 (db: `frauddb`, user: `frauduser`) |

## Authentication

All API endpoints require the `X-API-Key` header. A development key is seeded by Flyway migration `V3`:

```
X-API-Key: test-api-key-dev-001
```

## API examples

### Assess a transaction (synchronous)

```bash
curl -s -X POST http://localhost:8080/api/v1/evaluations/assess \
  -H "Content-Type: application/json" \
  -H "X-API-Key: test-api-key-dev-001" \
  -d '{
    "transactionId": "txn-demo-001",
    "externalRef":   "EXT-001",
    "customerId":    "CUST001",
    "accountId":     "ACC001",
    "merchantId":    "MERCH001",
    "merchantCategory": "5411",
    "amount":        1000.00,
    "currency":      "ZAR",
    "countryCode":   "ZA",
    "occurredAt":    "2024-01-15T10:00:00Z"
  }' | jq .
```

High-risk example (triggers amount threshold + high-risk merchant):

```bash
curl -s -X POST http://localhost:8080/api/v1/evaluations/assess \
  -H "Content-Type: application/json" \
  -H "X-API-Key: test-api-key-dev-001" \
  -d '{
    "transactionId":    "txn-demo-002",
    "externalRef":      "EXT-002",
    "customerId":       "CUST999",
    "accountId":        "ACC999",
    "merchantId":       "CRYPTO-EXCHANGE",
    "merchantCategory": "6051",
    "amount":           75000.00,
    "currency":         "ZAR",
    "countryCode":      "ZA",
    "occurredAt":       "2024-01-15T03:00:00Z"
  }' | jq .
```

### Retrieve a single evaluation

```bash
curl -s http://localhost:8080/api/v1/evaluations/{evaluationId} \
  -H "X-API-Key: test-api-key-dev-001" | jq .
```

### List evaluations (paginated)

```bash
# All evaluations
curl -s "http://localhost:8080/api/v1/evaluations?page=0&size=10" \
  -H "X-API-Key: test-api-key-dev-001" | jq .

# Filter by decision
curl -s "http://localhost:8080/api/v1/evaluations?decision=BLOCKED" \
  -H "X-API-Key: test-api-key-dev-001" | jq .

# Filter by customer
curl -s "http://localhost:8080/api/v1/evaluations?customerId=CUST001" \
  -H "X-API-Key: test-api-key-dev-001" | jq .
```

### Aggregate statistics

```bash
curl -s http://localhost:8080/api/v1/evaluations/stats \
  -H "X-API-Key: test-api-key-dev-001" | jq .
```

### List active rules

```bash
curl -s http://localhost:8080/api/v1/rules \
  -H "X-API-Key: test-api-key-dev-001" | jq .
```

### Actuator health (no key required)

```bash
curl -s http://localhost:8080/actuator/health | jq .
```

## Running tests

```bash
# Unit and slice tests only (no Docker required)
mvn -pl fraud-service test -B

# Full build with coverage report
mvn -pl fraud-service verify -Djacoco.skip=false

# Repository integration tests require Docker (Testcontainers + PostgreSQL)
# They skip automatically when Docker is unavailable
```

Coverage report is generated at `fraud-service/target/site/jacoco/index.html`.

## Design

See [`docs/DESIGN.md`](docs/DESIGN.md) for detailed architecture decisions, rule design rationale, concurrency model (Java 25 virtual threads via `StructuredTaskScope`), and resilience patterns.

## Technology stack

| Concern | Choice |
|---|---|
| Language | Java 25 |
| Framework | Spring Boot 3.5.3 |
| Persistence | PostgreSQL 16 + Flyway + Spring Data JPA |
| Caching / state | Redis 7 (via Spring Data Redis) |
| Messaging | Apache Kafka 3.9 (KRaft mode) |
| API docs | SpringDoc OpenAPI 3 / Swagger UI |
| Observability | Micrometer + Prometheus (`/actuator/prometheus`) |
| Resilience | Resilience4j circuit breaker on Redis calls |
| Build | Maven 3.9 multi-module |
| Containerisation | Docker Compose (local) + Kubernetes manifests (`k8s/`) |
