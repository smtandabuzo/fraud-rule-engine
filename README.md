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

## Kafka security

All application-facing Kafka listeners use **SASL_SSL** — SCRAM-SHA-512 mutual authentication over TLS. The broker exposes four listeners:

| Listener | Port | Protocol | Purpose |
|---|---|---|---|
| `INIT` | 9092 | PLAINTEXT | One-shot credential provisioning only — **no host mapping, unreachable outside Docker** |
| `INTERNAL` | 9094 | SASL_SSL | Docker Compose services (`fraud-service`, `transaction-service`, Kafka UI) |
| `EXTERNAL` | 29092 | SASL_SSL | Host machine — IDE runs, local CLI tooling |
| `CONTROLLER` | 9093 | PLAINTEXT | KRaft internal consensus — never client-facing |

### Why the INIT listener exists

SCRAM-SHA-512 credentials are stored in Kafka's metadata log, not in a static configuration file. This means credentials must be written to a running broker via `kafka-configs.sh`. If every listener requires SASL authentication, `kafka-configs.sh` has no connection to create the first user — a bootstrap deadlock.

The `kafka-init` one-shot container resolves this by connecting to the `INIT` listener (PLAINTEXT, Docker-internal only) to provision two SCRAM principals into the metadata log before any application service starts. Once provisioned, `kafka-init` exits and is never restarted. All subsequent connections exclusively use `INTERNAL` or `EXTERNAL` (both SASL_SSL).

This is the same pattern used by production Kafka operators (Strimzi, Confluent Operator): an internal admin channel protected by network segmentation rather than authentication. In Kubernetes, a `NetworkPolicy` restricts the admin port to the operator namespace. In Docker Compose, the equivalent is that port 9092 has no host mapping — it exists only on the private Docker bridge and is unreachable from outside the stack.

### SCRAM principals

The `kafka-init` container provisions two least-privilege principals, one per service:

| Principal | Default password env var | Default value | Used by |
|---|---|---|---|
| `fraud-service` | `KAFKA_FRAUD_SERVICE_PASSWORD` | `fraud-service-secret` | `fraud-service` consumer + producer |
| `transaction-service` | `KAFKA_TXN_SERVICE_PASSWORD` | `txn-service-secret` | `transaction-service` producer |

Override before starting the stack:
```bash
export KAFKA_FRAUD_SERVICE_PASSWORD=your-strong-password
export KAFKA_TXN_SERVICE_PASSWORD=your-strong-password
docker compose up --build
```

### TLS certificates

`docker/kafka/certs/` contains development-only, self-signed certificates (CA CN: `fraud-engine-dev-ca`, valid 365 days). They are committed to the repository because they have no value outside this codebase. The broker certificate includes SANs for both `kafka` (Docker-internal hostname) and `localhost` (host access), so hostname verification is enabled and passes on both connection paths.

In production, replace with certificates issued by your corporate PKI and store passwords in your secrets manager (Vault, AWS Secrets Manager, Kubernetes Secrets with external-secrets-operator).

To regenerate after expiry:
```bash
# Re-run the generation commands in docs/DESIGN.md § Certificate generation
# Commit the three output files: ca.crt, broker.keystore.jks, client.truststore.jks
# Private keys (*.key) are gitignored and must not be committed
```

### Running outside Docker (IDE / local CLI)

When running `fraud-service` or `transaction-service` directly from an IDE, set:
```bash
export KAFKA_BOOTSTRAP_SERVERS=localhost:29092
export KAFKA_SASL_USERNAME=fraud-service          # or transaction-service
export KAFKA_SASL_PASSWORD=fraud-service-secret   # must match the value used at stack startup
export KAFKA_SSL_TRUSTSTORE_LOCATION=/absolute/path/to/docker/kafka/certs/client.truststore.jks
export KAFKA_SSL_TRUSTSTORE_PASSWORD=dev-kafka-secret
```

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
| Messaging | Apache Kafka 3.9 (KRaft, SASL_SSL, SCRAM-SHA-512) |
| API docs | SpringDoc OpenAPI 3 / Swagger UI |
| Observability | Micrometer + Prometheus (`/actuator/prometheus`) |
| Resilience | Resilience4j circuit breaker on Redis calls |
| Build | Maven 3.9 multi-module |
| Containerisation | Docker Compose (local) + Kubernetes manifests (`k8s/`) |
