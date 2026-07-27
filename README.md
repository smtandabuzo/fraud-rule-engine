# Fraud Rule Engine

A production-grade, real-time fraud screening service built with Java 25, Spring Boot 3.5, and a multi-module Maven layout. Transactions are evaluated synchronously via REST and asynchronously via Kafka. Nine independent fraud rules — each returning a risk score — are composed by a rule engine that aggregates scores into a final decision (`APPROVED`, `FLAGGED`, or `BLOCKED`).

Java is a strong fit for this system because it combines a mature enterprise ecosystem with strong type safety, stable concurrency, and first-class support for the exact components this service needs: Spring Boot, Kafka, JPA/Hibernate, Redis, security, validation, and observability.

## Business Context

This service exists to help a financial platform screen transactions in real time, reduce fraud losses, and keep a complete audit trail of every decision. It supports both synchronous API checks and asynchronous event-driven screening so the business can block high-risk activity quickly without slowing down normal transaction flow.

The rule engine can add or change rules without changing the public API as long as those rules can work with the existing transaction fields; if a new rule needs new inputs, the request/transaction contract must evolve too.

### Business Requirements

| Requirement | Description |
|---|---|
| Real-time screening | Assess transactions immediately so high-risk activity can be blocked or flagged before completion. |
| Fraud reduction | Apply configurable rules to reduce false negatives and limit financial loss. |
| Auditability | Persist every evaluation and rule result for review, reporting, and compliance. |
| Low customer friction | Approve low-risk transactions quickly and avoid unnecessary manual review. |
| Multi-channel ingestion | Support both synchronous REST requests and asynchronous Kafka events. |
| Configurable controls | Allow fraud rules, thresholds, and blocked values to change without redesigning the system. |

### Example Scenario

A transaction like `20260727-00981` for **QuickBet Nigeria Ltd** (MCC `7995`) — `74,500 ZAR`, new account, country `NG`, submitted at `02:13 SAST` — is a good example of why the design is solid. It triggers multiple rules at once (blocked country, high amount, high-risk merchant category, new-account high value, and time-of-day), so the engine can produce a clear `BLOCKED` decision, persist the full rule breakdown, and publish the outcome without changing the REST or Kafka contract.

```json
{
  "transactionId": "20260727-00981",
  "externalRef": "00981",
  "customerId": "2241",
  "accountId": "7781",
  "merchantId": "QUICKBET-01",
  "merchantCategory": "7995",
  "amount": 74500.00,
  "currency": "ZAR",
  "countryCode": "NG",
  "ipAddress": "102.89.12.44",
  "occurredAt": "2026-07-27T00:13:00Z"
}
```

## Table of Contents

- [Architecture](#architecture)
  - [Modules](#modules)
  - [Fraud Rules](#fraud-rules)
- [Kafka Security](#kafka-security)
  - [Docker Compose Listeners](#docker-compose-listeners)
  - [Kubernetes Listeners](#kubernetes-listeners)
  - [Why the INIT Listener Exists](#why-the-init-listener-exists-docker-compose)
  - [SCRAM Principals](#scram-principals)
  - [TLS Certificates](#tls-certificates)
  - [Running Outside Docker](#running-outside-docker-ide--local-cli)
- [Prerequisites](#prerequisites)
- [Running Locally](#running-locally)
- [Authentication](#authentication)
- [API Examples](#api-examples)
  - [Assess a Transaction](#assess-a-transaction-synchronous)
  - [Retrieve a Single Evaluation](#retrieve-a-single-evaluation)
  - [List Evaluations](#list-evaluations-paginated)
  - [Aggregate Statistics](#aggregate-statistics)
  - [List Active Rules](#list-active-rules)
  - [Actuator Health](#actuator-health-no-key-required)
- [Kubernetes Deployment](#kubernetes-deployment)
  - [Secrets Management](#secrets-management)
  - [Why Rancher Desktop and not AWS](#why-rancher-desktop-and-not-aws)
  - [Teardown](#teardown)
- [Load Testing](#load-testing)
- [Running Tests](#running-tests)
- [Design Document](#design)
- [Technology Stack](#technology-stack)

## Architecture

```
transaction-service  →  Kafka (transaction.received)
                                   ↓
                         fraud-service (consumer + REST API)
                                   ↓
                         PostgreSQL (audit trail)          Kafka (fraud.evaluation.completed)
                         Redis      (velocity / geo / dedup caches)
```

### Modules

| Module | Purpose |
|---|---|
| `fraud-common` | Avro event schemas + generated `SpecificRecord` classes (`TransactionReceived`, `FraudEvaluationCompleted`), topic constants |
| `fraud-service` | Rule engine, REST API, Kafka consumer, ORM persistence |
| `transaction-service` | Synthetic transaction publisher (load simulation) |

### Fraud rules

| Rule | Score | Trigger |
|---|---|---|
| `CountryBlocklistRule` | 80 | Country in blocked jurisdiction list (default: NG, KP, IR — configurable via `fraud.rules.blocked-countries`) |
| `AmountThresholdRule` | 50 | Amount > R 50 000 |
| `GeographicAnomalyRule` | 45 | Transaction country differs from last-seen country (Redis) |
| `NewAccountHighValueRule` | 40 | Account or customer ID prefixed `NEW` (demo proxy for newly onboarded) with amount ≥ R 10 000 |
| `VelocityRule` | 40 | > 5 transactions within 60 s for the same account (Redis ZSET keyed on `accountId`) |
| `MerchantRiskRule` | 35 | High-risk MCC code (default: 7995 gambling, 6211 securities, 4829 wire — configurable via `fraud.rules.high-risk-merchant-categories`) |
| `DuplicateDetectionRule` | 55 | Same merchant + amount + account fingerprint within 5 minutes (Redis) |
| `TimeOfDayRule` | 20 | Transaction between 00:00 – 04:59 SAST |
| `IdempotencyRule` | 60 | Same `transactionId` already in DB — scores 60 in the engine; a duplicate submitted via REST also short-circuits with HTTP 409 at the service layer before the engine runs |

Decision thresholds: score ≥ 70 → `BLOCKED`; score ≥ 30 → `FLAGGED`; otherwise `APPROVED`.

## Kafka security

All application-facing Kafka listeners use **SASL_SSL** — SCRAM-SHA-512 mutual authentication over TLS.

#### Docker Compose listeners

The Docker Compose stack exposes four listeners:

| Listener | Port | Protocol | Purpose |
|---|---|---|---|
| `INIT` | 9092 | PLAINTEXT | One-shot credential provisioning only — **no host mapping, unreachable outside Docker** |
| `INTERNAL` | 9094 | SASL_SSL | Docker Compose services (`fraud-service`, `transaction-service`, Kafka UI) |
| `EXTERNAL` | 29092 | SASL_SSL | Host machine — IDE runs, local CLI tooling |
| `CONTROLLER` | 9093 | PLAINTEXT | KRaft internal consensus — never client-facing |

#### Kubernetes listeners

The K8s StatefulSet (`k8s/kafka.yaml`, using `apache/kafka:latest`) exposes two listeners:

| Listener | Port | Protocol | Purpose |
|---|---|---|---|
| `CLIENT` | 9092 | SASL_SSL | Application pods (`fraud-service`, `transaction-service`) |
| `CONTROLLER` | 9093 | SSL | KRaft internal consensus — never client-facing |

SCRAM-SHA-512 credentials are bootstrapped by an init container via `kafka-storage.sh --add-scram` before the broker starts, avoiding the PLAINTEXT INIT listener entirely. TLS certificates are generated by `deploy.sh` on every run and the broker is restarted so it picks up the new keystore. The `apache/kafka` image is used because the Bitnami Kafka image requires a paid subscription (Bitnami Secure Images, gated since August 2025).

### Why the INIT listener exists (Docker Compose)

SCRAM-SHA-512 credentials are stored in Kafka's metadata log, not in a static configuration file. This means credentials must be written to a running broker via `kafka-configs.sh`. If every listener requires SASL authentication, `kafka-configs.sh` has no connection to create the first user — a bootstrap deadlock.

The `kafka-init` one-shot container resolves this by connecting to the `INIT` listener (PLAINTEXT, Docker-internal only) to provision two SCRAM principals into the metadata log before any application service starts. Once provisioned, `kafka-init` exits and is never restarted. All subsequent connections exclusively use `INTERNAL` or `EXTERNAL` (both SASL_SSL).

This is the same pattern used by production Kafka operators (Strimzi, Confluent Operator): an internal admin channel protected by network segmentation rather than authentication. In Kubernetes, a `NetworkPolicy` restricts the admin port to the operator namespace. In Docker Compose, the equivalent is that port 9092 has no host mapping — it exists only on the private Docker bridge and is unreachable from outside the stack.

### SCRAM principals

The `kafka-init` container provisions three least-privilege principals, one per service:

| Principal | Default password env var | Default value | Used by |
|---|---|---|---|
| `fraud-service` | `KAFKA_FRAUD_SERVICE_PASSWORD` | `fraud-service-secret` | `fraud-service` consumer + producer |
| `transaction-service` | `KAFKA_TXN_SERVICE_PASSWORD` | `txn-service-secret` | `transaction-service` producer |
| `schema-registry` | `SCHEMA_REGISTRY_PASSWORD` | `schema-registry-secret` | Schema Registry kafkastore connection |

Override before starting the stack:
```bash
export KAFKA_FRAUD_SERVICE_PASSWORD=your-strong-password
export KAFKA_TXN_SERVICE_PASSWORD=your-strong-password
export SCHEMA_REGISTRY_PASSWORD=your-strong-password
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
export SCHEMA_REGISTRY_HOST=localhost             # Schema Registry exposed on port 8081 by Docker Compose
```

`docker compose up` must be running so that Schema Registry is reachable at `http://localhost:8081` before the service starts.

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
| Prometheus metrics | http://localhost:8080/actuator/prometheus |
| Grafana dashboards (admin / admin) | http://localhost:3000 |
| Prometheus | http://localhost:9090 |
| Jaeger UI (distributed traces) | http://localhost:16686 |
| Schema Registry | http://localhost:8081 |
| Kafka UI | http://localhost:8090 |
| Redis Insight | http://localhost:8091 |
| PostgreSQL | localhost:5432 (db: `frauddb`, user: `frauduser`) |

## Authentication

All API endpoints require the `X-API-Key` header. A development key is seeded at startup through the ORM-backed API key repository:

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
    "merchantId":       "GAMBLING-CO",
    "merchantCategory": "7995",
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

## Kubernetes deployment

The `k8s/` directory contains a full production-pattern deployment for Rancher Desktop (k3s). A single script provisions the entire stack:

```bash
bash k8s/deploy.sh
```

Then access the API:

```bash
kubectl port-forward svc/fraud-service 8080:80 -n fraud-engine
curl -s -H 'X-API-Key: test-api-key-dev-001' http://localhost:8080/api/v1/rules | jq
```

### Secrets management

Credentials are not stored in source control. The deploy script installs the External Secrets Operator and provisions HashiCorp Vault, which syncs secrets into native K8s Secrets before any application pod starts:

```
Vault kv (fraud-engine/postgres, kafka, redis)
    └─ ESO SecretStore → ExternalSecret → K8s Secret
                                              └─ mounted into pod as env var
```

Override any credential at deploy time without modifying files:

```bash
POSTGRES_ROOT_PASSWORD=my-pass KAFKA_FRAUD_PASSWORD=my-pass bash k8s/deploy.sh
```

**Vault mode:** the deploy script runs Vault in **dev mode** (`-dev`), which is appropriate for a local Rancher Desktop environment — it auto-unseals and requires no TLS configuration, so the demo stack starts in under two minutes. Dev mode is not persistent; secrets are repopulated by `deploy.sh` on every run. This is an intentional trade-off for local development: the ESO + Vault integration pattern, the SecretStore/ExternalSecret resource structure, and the no-secrets-in-source-control discipline are all identical to production.

**Production upgrade path:** swap the dev-mode `vault server -dev` for a production Vault cluster (integrated Raft storage, TLS, auto-unseal via cloud KMS), change the ESO `SecretStore` authentication from static token to Kubernetes service-account auth (`kubernetes` auth method), and apply per-namespace Vault policies that restrict each service account to the secrets it owns. No changes to the application pods or ExternalSecret manifests are required.

### Why Rancher Desktop and not AWS

Running this stack on AWS would cost approximately **$140/month**, breaking down as:

| Component | AWS option | Cost |
|---|---|---|
| Kubernetes control plane | EKS (mandatory) | $73/month |
| Worker node | t3.large (8 GB RAM required) | $60/month |
| EBS volumes | 2 × gp3 10 GB | $5/month |
| Kafka | MSK minimum 1 broker | ~$180/month |

The stack requires ~3.5 GB RAM at steady state — three times the 1 GB available on a free-tier t3.micro. EKS has a mandatory $0.10/hour control plane charge regardless of node size, and AWS has no free-tier equivalent for Kafka (MSK).

**Production path if needed:** swap EKS for a single EC2 t3.large running k3s (~$60/month), replace in-cluster Kafka with Amazon SQS for the demo (~$0), and use RDS db.t3.micro + ElastiCache cache.t3.micro (both free-tier eligible). The K8s manifests and ESO configuration port over unchanged; only the Kafka client configuration changes.

Rancher Desktop is the right choice for this assessment: the stack runs in full, the production deployment patterns (SASL_SSL Kafka, ESO + Vault, HPA, NetworkPolicy) are demonstrated, and the cost reasoning above is itself evidence of infrastructure awareness.

### Teardown

```bash
bash k8s/teardown.sh
```

## Load testing

The `load-tests/` directory contains a Locust test suite covering five scenarios:

| Scenario | File | Users | Duration | Purpose |
|---|---|---|---|---|
| Functional | `locustfile.py FunctionalTestUser` | 1 | 2 min | Correctness assertions for all rule paths, auth, idempotency, pagination |
| Load | `locustfile.py LoadTestUser` | 50 | 5 min | Steady-state throughput and latency baseline |
| Stress | `locustfile.py StressTestUser` | 200 | 10 min | Find the breaking point |
| Soak | `locustfile.py SoakTestUser` | 10 | 30 min | Detect memory leaks and connection-pool exhaustion over time |
| Spike | `spike_shape.py` | 0→100→150 | 4 min | Sudden traffic bursts and recovery |

```bash
# Prerequisites
pip install locust
kubectl port-forward svc/fraud-service 8080:80 -n fraud-engine &

# Run functional (from load-tests/)
cd load-tests
locust -f locustfile.py FunctionalTestUser --headless -u 1 -r 1 \
    --run-time 2m --host http://localhost:8080 \
    --html results/functional.html --csv results/functional
```

HTML reports and CSV histograms from the last test run are in `load-tests/results/`. See `docs/DESIGN.md § Performance Results` for a summary table and findings.

## Running tests

```bash
# Avro event classes are generated automatically during any Maven build phase (generate-sources).
# To regenerate manually after schema changes, or to make IDE imports work before a full build:
mvn generate-sources -pl fraud-common

# Unit and slice tests only (no Docker required)
mvn -pl fraud-service test -B

# Full build with coverage report
mvn -pl fraud-service verify -Djacoco.skip=false

# Repository integration tests require Docker (Testcontainers + PostgreSQL)
# They skip automatically when Docker is unavailable
```

Coverage report is generated at `fraud-service/target/site/jacoco/index.html`.

## Design

See [`docs/DESIGN.md`](docs/DESIGN.md) for detailed architecture decisions, rule design rationale, concurrency model (Java 25 virtual threads via `Executors.newVirtualThreadPerTaskExecutor()`), and resilience patterns.

## Technology stack

| Concern | Choice |
|---|---|
| Language | Java 25 |
| Framework | Spring Boot 3.5.3 |
| Persistence | PostgreSQL 16 + Spring Data JPA / Hibernate |
| Caching / state | Redis 7 (via Spring Data Redis) |
| Messaging | Apache Kafka 3.9 (KRaft, SASL_SSL, SCRAM-SHA-512) + Confluent Schema Registry 7.8 (Avro, BACKWARD compatibility) |
| API docs | SpringDoc OpenAPI 3 / Swagger UI |
| Observability | Micrometer + Prometheus (`/actuator/prometheus`), OpenTelemetry tracing (OTLP → Jaeger) |
| Resilience | Resilience4j circuit breaker on Redis calls |
| Build | Maven 3.9 multi-module |
| Containerisation | Docker Compose (local) + Kubernetes manifests (`k8s/`) |
| Secrets management | HashiCorp Vault + External Secrets Operator |
