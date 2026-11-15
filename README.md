# Fraud Rule Engine — Fraud Screening and Synthetic Payments Engineering Lab

![CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/ci.yml/badge.svg)

This repository demonstrates **two connected capabilities**: merchant-oriented real-time fraud screening (REST/Kafka) and an evolving **synthetic payments/ATM authorization profile**. It is an engineering portfolio, not a certified payment switch or a verified live production deployment. The existing fraud rule engine evaluates nine independent rules; Specs 05–07 extend its reliability and payment-domain boundaries.

## Project map and assessor reading path

| Read | Purpose | Evidence |
| --- | --- | --- |
| **1. This README** | System purpose, capabilities, getting started and how to assess it | [Current status](docs/CURRENT-IMPLEMENTATION-STATUS.md) |
| **2. [System design](docs/DESIGN.md)** | Service boundaries, workflow and engineering trade-offs | [Architecture decisions](docs/adr/) |
| **3. [Spec 05](docs/specs/05-transactional-outbox.md)** | Durable event publication and recovery | Outbox test evidence and downstream deduplication boundary |
| **4. [Spec 06](docs/specs/06-iso8583-authorization.md)** | Durable synthetic `0100/0110` authorization and replay | Authorization tests and merged PR #3 |
| **5. [Spec 07](docs/specs/07-iso8583-atm-profile.md)** | Synthetic `0200/0210` financial and `0420/0430` reversal message profile | [Test cases](docs/specs/07-iso8583-atm-profile-test-cases.md), [evidence](docs/specs/07-iso8583-atm-profile-test-evidence.md), draft PR #4 |
| **6. Specs 08–09** | Headless ATM simulator and financial lifecycle/reversals | Planned; **not yet implemented** |

### End-to-end capability map

```text
Merchant / event client ── REST or Kafka ──> Fraud rule engine ──> evaluation + outbox ──> Kafka
                                                  ^
Synthetic ATM (planned Spec 08) ── 0200 ──> transaction-service / Spec 07 profile
                                                  |
                                   trusted synthetic authorization intent
                                                  |
                                 fraud-service / Spec 06 (separate 0100)
                                                  |
                                      fraud rules + durable replay
                                                  |
                               Spec 09 financial lifecycle (NOT implemented)
```

**Important:** A `0200` financial request is not renamed to `0100`. The `0100` request is a separate internal authorization dependency. Neither authorization approval nor the existence of a `0210` codec means a withdrawal was posted or cash dispensed. No real PAN, PIN or track data should be used.

**Implementation state:** Spec 05 transactional outbox and Spec 06 synthetic authorization are merged; Spec 07 protocol, decision boundary and mocked HTTP adapter are in [draft PR #4](https://github.com/smtandabuzo/fraud-rule-engine/pull/4); Specs 08–09 are planned. Consult [status and CI evidence](docs/CURRENT-IMPLEMENTATION-STATUS.md) for exact limitations.

## Navigation

- **Start here:** [Documentation Guide](#documentation-guide) · [Business Context](#business-context) · [Architecture](#architecture)
- **Run and explore the system:** [Prerequisites](#prerequisites) · [Running locally](#running-locally) · [Authentication](#authentication) · [API examples](#api-examples) · [Error responses](#error-responses)
- **Integration contracts and security:** [Event Schema](#event-schema) · [Kafka security](#kafka-security)
- **Engineering validation and operations:** [Running tests](#running-tests) · [CI](#ci) · [Load testing](#load-testing) · [Observability](#observability)
- **Deployment architecture:** [Kubernetes deployment](#kubernetes-deployment)
- **Technical reference:** [Design](#design) · [Technology stack](#technology-stack)

## Start here

### Documentation Guide

> **Current implementation status:** [Read the current architecture and verification status](docs/CURRENT-IMPLEMENTATION-STATUS.md) before interpreting this README as a production-readiness claim. Specs 05 and 06 are merged into `main`; Spec 07 is under development in draft PR #4. The existing infrastructure sections describe the intended deployment architecture and repository configuration, not proof of a live production deployment.


**Start here for assessment and technical review:** [Documentation index](docs/README.md). It identifies the architecture, specifications, executable tests, test-case catalogue, CI evidence and known verification gaps. Read the index before interpreting CI badges as production-readiness evidence.

For the current transactional-outbox work: [Spec 05](docs/specs/05-transactional-outbox.md) · [Test cases](docs/specs/05-transactional-outbox-test-cases.md) · [Verified CI evidence](docs/specs/05-transactional-outbox-test-evidence.md).

**Verification boundary:** PostgreSQL rollback and concurrent row-claim tests have passed in GitHub Actions; Kafka outage/recovery has only been unit-tested with mocked Kafka. A real-broker recovery test and local MS Conductor verification remain outstanding. GitHub Actions artifact retention is 30 days.

### Business Context

This service exists to help a financial platform screen transactions in real time, reduce fraud losses and keep a complete audit trail of every decision. It supports both synchronous API checks and asynchronous event-driven screening so the business can block high-risk activity quickly without slowing down normal transaction flow.

The rule engine can add or change rules without changing the public API as long as those rules can work with the existing transaction fields; if a new rule needs new inputs, the request/transaction contract must evolve too.

See [docs/DESIGN.md](docs/DESIGN.md) for full business requirements, team workflow and a worked example scenario.

### Architecture

All external traffic enters through the API gateway. The gateway handles rate limiting, circuit breaking and correlation ID injection before routing requests to fraud-service. fraud-service is not directly reachable from outside the cluster.

```
External Client
      │ HTTPS
      ▼
AWS ALB        (TLS via ACM, AWS WAF rate limiting, Shield Standard DDoS protection)
      │ HTTP (target-type: ip — routes directly to pod IPs)
      ▼
api-gateway    (per-API-key rate limit, circuit breaker, correlation ID)
      │ HTTP (kube-proxy IPVS → fraud-service ClusterIP)
      ▼
fraud-service  (rule engine, REST API, Kafka consumer)
      │
      ├── Amazon RDS  (PostgreSQL 16 Multi-AZ — audit trail)
      ├── Redis       (velocity / geo / dedup caches, gateway rate-limit buckets)
      └── Kafka       (fraud.evaluation.completed)

transaction-service  →  Kafka (transaction.received)  →  fraud-service
```

For module responsibilities, fraud rule inventory, API gateway design and Java platform rationale, see [docs/DESIGN.md](docs/DESIGN.md).

## Run and explore the system

### Prerequisites

- Eclipse Temurin JDK 25 ([download](https://adoptium.net/temurin/releases/?version=25))
- Rancher Desktop (for local validation of the production deployment manifests)
- Maven 3.9+ (or use the `./mvnw` wrapper if present)

### Running locally

Start the full Docker Compose stack. API keys are seeded at startup from environment variables — set at least one before starting:

```bash
# Generate a cryptographically random key and export it
export API_KEY_RISK_MANAGEMENT=$(python3 -c "import secrets; print(secrets.token_urlsafe(32))")

# Start the full stack (api-gateway + fraud-service + infrastructure)
docker compose up --build
```

The seeder reads `API_KEY_FRAUD_OPERATIONS`, `API_KEY_RISK_MANAGEMENT`, `API_KEY_COMPLIANCE_AUDIT`, and `API_KEY_PAYMENT_GATEWAY` at startup and creates the corresponding records only if they do not already exist. Any variable that is absent is silently skipped. The plain-text key is never persisted — only its BCrypt hash is stored.

The following ports are exposed:

| Service | URL |
|---|---|
| API gateway (entry point for all API traffic) | http://localhost:8080 |
| Local Keycloak | http://localhost:8180 |
| Fraud Operations frontend and BFF | http://localhost:5173 |
| Swagger UI (via gateway) | http://localhost:8080/swagger-ui.html |
| Prometheus metrics | http://localhost:8080/actuator/prometheus |
| Grafana dashboards (admin / admin) | http://localhost:3000 |
| Prometheus | http://localhost:9090 |
| Jaeger UI (distributed traces) | http://localhost:16686 |
| Schema Registry | http://localhost:8081 |
| Kafka UI | http://localhost:8090 |
| Redis Insight | http://localhost:8091 |
| PostgreSQL | localhost:5432 (db: `frauddb`, user: `frauduser`) |

fraud-service is not exposed directly on any host port. All API traffic flows through the api-gateway.

### Fraud Operations frontend and BFF (local Compose)

Podman Desktop owns the containers and images. If using the Docker Compose CLI, its Docker-compatible context must target Podman's engine, not a separate Docker Engine. The frontend and Express BFF are built into one container and started with the rest of the stack; Keycloak is included in the default Compose configuration. The BFF connects to Redis, Keycloak, and the API gateway over the Compose network, while Keycloak advertises its browser-facing `localhost:8180` issuer. The browser receives only an HttpOnly session cookie; the API key remains in the BFF environment.

Set `API_KEY_RISK_MANAGEMENT` in the repository-root `.env` file. For an existing database, use the same key already registered in that database; the seeder does not replace existing keys. Then start the full stack:

```bash
docker compose up -d --build
```

Optionally set `SESSION_SECRET` in `.env`; Compose uses a local-development fallback if it is omitted. Open http://localhost:5173 and sign in with one of the local-only Keycloak identities. All seeded passwords are `local-only-password`; do not reuse them outside this development realm. Kafka UI is at http://localhost:8090 and connects to the configured Kafka broker and Schema Registry.

| Local user | SSO role | Frontend permissions |
|---|---|---|
| `local-admin` / `local-approver` | `SSO_Admin` | Read evaluations/rules, submit assessments, privileged approval/access permissions |
| `local-editor` | `SSO_Editor` | Read evaluations/rules and submit assessments/rule proposals |
| `local-user` | `User` | Read-only evaluation and rule access |

The current dashboard includes evaluation/rule metrics and a read-only evaluation audit trail. The audit trail does not yet cover rule, access, or approval events; the separate immutable system-change audit and dual-control workflow remain backend work. Rule configuration writes are not exposed in the frontend.

### Authentication

All `/api/**` endpoints require the `X-API-Key` header. The gateway enforces header presence and applies per-key rate limiting; fraud-service validates the key against its BCrypt-hashed store and enforces role-based access.

### Roles

| Role | Holder | Endpoint access |
|---|---|---|
| `FRAUD_ANALYST` | `fraud-operations` | POST /assess, GET evaluations, GET rules |
| `RISK_MANAGER` | `risk-management` | All analyst access + GET /stats |
| `AUDITOR` | `compliance-audit` | Read-only evaluation access |
| `SYSTEM` | `payment-gateway` | POST /assess only |
| `ADMIN` | — | Full access |

### Seeding keys

Set one or more of the following environment variables before starting the service. Each variable maps to a pre-configured client name and role:

| Environment variable | Client name | Role |
|---|---|---|
| `API_KEY_FRAUD_OPERATIONS` | `fraud-operations` | `FRAUD_ANALYST` |
| `API_KEY_RISK_MANAGEMENT` | `risk-management` | `RISK_MANAGER` |
| `API_KEY_COMPLIANCE_AUDIT` | `compliance-audit` | `AUDITOR` |
| `API_KEY_PAYMENT_GATEWAY` | `payment-gateway` | `SYSTEM` |

In Kubernetes, these are populated by the External Secrets Operator from Vault secrets. The plain-text key is never written to the database — only its BCrypt hash is persisted.

### Customer scope

API keys for `FRAUD_ANALYST`, `AUDITOR`, and `SYSTEM` roles can carry an optional set of permitted customer IDs (`allowedCustomerIds`). When set, the service enforces that read requests only access evaluations for customers within that scope — requests outside it return `403 Forbidden`. `ADMIN` and `RISK_MANAGER` keys are unrestricted.

### API examples

The examples below use `$API_KEY_RISK_MANAGEMENT`. Replace with whichever key you seeded, ensuring its role has the required access for the endpoint.

### Assess a transaction (synchronous)

```bash
curl -s -X POST http://localhost:8080/api/v1/evaluations/assess \
  -H "Content-Type: application/json" \
  -H "X-API-Key: $API_KEY_FRAUD_OPERATIONS" \
  -d '{
    "transactionId":    "20260727-00042",
    "externalRef":      "00042",
    "customerId":       "3819",
    "accountId":        "9204",
    "merchantId":       "CHECKERS-CENTURY-01",
    "merchantCategory": "5411",
    "amount":           1250.00,
    "currency":         "ZAR",
    "countryCode":      "ZA",
    "occurredAt":       "2026-07-27T10:30:00Z"
  }' | jq .
```

High-risk example (blocked country + amount threshold + high-risk merchant + time-of-day):

```bash
curl -s -X POST http://localhost:8080/api/v1/evaluations/assess \
  -H "Content-Type: application/json" \
  -H "X-API-Key: $API_KEY_FRAUD_OPERATIONS" \
  -d '{
    "transactionId":    "20260727-00981",
    "externalRef":      "00981",
    "customerId":       "2241",
    "accountId":        "7781",
    "merchantId":       "QUICKBET-01",
    "merchantCategory": "7995",
    "amount":           74500.00,
    "currency":         "ZAR",
    "countryCode":      "NG",
    "ipAddress":        "102.89.12.44",
    "occurredAt":       "2026-07-27T00:13:00Z"
  }' | jq .
```

### Retrieve a single evaluation

```bash
curl -s http://localhost:8080/api/v1/evaluations/{evaluationId} \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .
```

### List evaluations (paginated)

```bash
# All evaluations
curl -s "http://localhost:8080/api/v1/evaluations?page=0&size=10" \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .

# Filter by decision
curl -s "http://localhost:8080/api/v1/evaluations?decision=BLOCKED" \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .

# Filter by customer
curl -s "http://localhost:8080/api/v1/evaluations?customerId=CUST001" \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .
```

### Aggregate statistics

Requires `RISK_MANAGER` or `ADMIN` role:

```bash
curl -s http://localhost:8080/api/v1/evaluations/stats \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .
```

### List active rules

```bash
curl -s http://localhost:8080/api/v1/rules \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .
```

### Read rule configuration

Requires `RISK_MANAGER` or `ADMIN` role:

```bash
curl -s http://localhost:8080/api/v1/rules/AMOUNT_THRESHOLD/config \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" | jq .
```

### Update rule weight or threshold at runtime

```bash
curl -s -X PUT http://localhost:8080/api/v1/rules/AMOUNT_THRESHOLD/config \
  -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" \
  -H "Content-Type: application/json" \
  -d '{"weight": 60, "enabled": true, "parameters": {"threshold": "75000"}}' | jq .
```

The change takes effect on the next evaluation after the Redis cache expires (5 min TTL). To disable a rule entirely, set `"enabled": false`.

### API key administration

All endpoints require `ADMIN` role. The plaintext key is returned only at creation or rotation time and is never retrievable afterwards — the server stores only a BCrypt hash. Transmit and store these values with the same care as passwords.

```bash
# List all keys (metadata only — no hashes)
curl -s http://localhost:8080/api/v1/admin/keys \
  -H "X-API-Key: $API_KEY_ADMIN" | jq .

# Provision a new key
curl -s -X POST http://localhost:8080/api/v1/admin/keys \
  -H "X-API-Key: $API_KEY_ADMIN" \
  -H "Content-Type: application/json" \
  -d '{"clientName": "risk-ops", "role": "RISK_MANAGER"}' | jq .

# Provision a scoped key (FRAUD_ANALYST restricted to specific customers)
curl -s -X POST http://localhost:8080/api/v1/admin/keys \
  -H "X-API-Key: $API_KEY_ADMIN" \
  -H "Content-Type: application/json" \
  -d '{"clientName": "analyst-jhb", "role": "FRAUD_ANALYST", "allowedCustomerIds": ["CUST001","CUST002"]}' | jq .

# Rotate an existing key (old key is immediately invalidated)
curl -s -X POST http://localhost:8080/api/v1/admin/keys/risk-ops/rotate \
  -H "X-API-Key: $API_KEY_ADMIN" | jq .

# Deactivate a key without deleting it
curl -s -X PATCH http://localhost:8080/api/v1/admin/keys/risk-ops/status \
  -H "X-API-Key: $API_KEY_ADMIN" \
  -H "Content-Type: application/json" \
  -d '{"active": false}' | jq .
```

### Actuator health (no key required)

```bash
curl -s http://localhost:8080/actuator/health | jq .
```

### Error responses

All error responses share a consistent shape:

```json
{
  "timestamp": "2026-07-27T19:00:00",
  "status": 403,
  "error": "Forbidden",
  "message": "Customer CUST999 is outside the permitted scope for this API key",
  "path": "/api/v1/evaluations"
}
```

| Status | Scenario |
|---|---|
| `400 Bad Request` | Bean Validation failure (`@NotBlank`, `@Min`, `@Max`, invalid enum value, malformed JSON) |
| `401 Unauthorized` | Missing or invalid `X-API-Key` header |
| `403 Forbidden` | Valid key but insufficient role (`@PreAuthorize`), or customer ID outside permitted scope |
| `404 Not Found` | Evaluation ID does not exist |
| `405 Method Not Allowed` | Wrong HTTP verb for the path |
| `409 Conflict` | Duplicate `transactionId` (idempotency check), or provisioning a client name that already exists |
| `500 Internal Server Error` | Unhandled exception — message is generic; detail is logged server-side only |

## Integration contracts and security

### Event Schema

Both Kafka events are encoded as **Apache Avro** with schemas registered in **Confluent Schema Registry** (port 8081, BACKWARD compatibility). The `.avsc` files in `fraud-common/src/main/avro/` are the authoritative contract; Java classes are generated from them at build time.

| Topic | Event | Direction |
|---|---|---|
| `transaction.received` | `TransactionReceived` | transaction-service → fraud-service |
| `fraud.evaluation.completed` | `FraudEvaluationCompleted` | fraud-service → downstream consumers |

Avro classes are generated automatically during any Maven build. To generate without running the full build — for example, to make IDE imports resolve after a schema change:

```bash
mvn generate-sources -pl fraud-common
```

To inspect registered schemas against a running stack:

```bash
curl -s http://localhost:8081/subjects | jq
curl -s http://localhost:8081/subjects/transaction.received-value/versions/latest | jq .schema | python3 -m json.tool
```

See [docs/DESIGN.md § Event Schema Contract](docs/DESIGN.md#event-schema-contract) for the full field tables, wire format, schema evolution compatibility matrix, and the rationale for encoding `amount` as a decimal string.

### Kafka security

All application-facing Kafka listeners use **SASL_SSL** — SCRAM-SHA-512 mutual authentication over TLS.

### Listeners — Docker Compose

The Docker Compose stack exposes four listeners:

| Listener | Port | Protocol | Purpose |
|---|---|---|---|
| `INIT` | 9092 | PLAINTEXT | One-shot credential provisioning only — **no host mapping, unreachable outside Docker** |
| `INTERNAL` | 9094 | SASL_SSL | Docker Compose services (`fraud-service`, `transaction-service`, Kafka UI, Schema Registry) |
| `EXTERNAL` | 29092 | SASL_SSL | Host machine — IDE runs, local CLI tooling |
| `CONTROLLER` | 9093 | PLAINTEXT | KRaft internal consensus — never client-facing |

### Listeners — Kubernetes / AWS EKS

The K8s StatefulSet (`k8s/kafka.yaml`, `apache/kafka:3.9`) exposes two listeners. The PLAINTEXT INIT listener is not needed here because SCRAM credentials are embedded into the KRaft storage format at broker init time by an init container (`kafka-storage.sh --add-scram`), so no running broker is required to create the first user.

| Listener | Port | Protocol | Purpose |
|---|---|---|---|
| `CLIENT` | 9092 | SASL_SSL | Application pods (`fraud-service`, `transaction-service`, Schema Registry) |
| `CONTROLLER` | 9093 | SSL | KRaft internal consensus — never client-facing |

TLS certificates are generated by `deploy.sh` on every deployment run and stored as K8s Secrets (`kafka-server-certs`, `kafka-client-truststore`). The `apache/kafka` image is used instead of Bitnami because Bitnami Secure Images require a paid subscription (gated since August 2025).

### Why the INIT listener exists (Docker Compose)

SCRAM-SHA-512 credentials are stored in Kafka's metadata log, not in a static configuration file. This means credentials must be written to a running broker via `kafka-configs.sh`. If every listener requires SASL authentication, `kafka-configs.sh` has no connection to create the first user — a bootstrap deadlock.

The `kafka-init` one-shot container resolves this by connecting to the `INIT` listener (PLAINTEXT, Docker-internal only) to provision three SCRAM principals into the metadata log before any application service starts. Once provisioned, `kafka-init` exits and is never restarted. All subsequent connections exclusively use `INTERNAL` or `EXTERNAL` (both SASL_SSL).

This is the same pattern used by production Kafka operators (Strimzi, Confluent Operator): an internal admin channel protected by network segmentation rather than authentication. In Docker Compose, port 9092 has no host mapping — it exists only on the private Docker bridge. On Kubernetes/EKS, the pattern is eliminated entirely by the `--add-scram` init container approach and a `NetworkPolicy` that blocks direct pod-to-pod access on port 9092 from outside the Kafka namespace.

### SCRAM principals

Three least-privilege principals are provisioned, one per service:

| Principal | Used by |
|---|---|
| `fraud-service` | `fraud-service` consumer + producer |
| `transaction-service` | `transaction-service` producer |
| `schema-registry` | Schema Registry kafkastore connection |

**Docker Compose** — override passwords via environment variables before starting the stack:
```bash
export KAFKA_FRAUD_SERVICE_PASSWORD=your-strong-password
export KAFKA_TXN_SERVICE_PASSWORD=your-strong-password
export SCHEMA_REGISTRY_PASSWORD=your-strong-password
docker compose up --build
```

**Kubernetes / AWS EKS** — credentials are managed by HashiCorp Vault and synced into K8s Secrets by the External Secrets Operator before the Kafka pod starts. The Vault paths are:

| Secret | Vault key |
|---|---|
| Kafka fraud-service password | `secret/fraud-engine/kafka` → `fraud-service-password` |
| Kafka transaction-service password | `secret/fraud-engine/kafka` → `txn-service-password` |
| Schema Registry password | `secret/fraud-engine/kafka` → `schema-registry-password` |

To override at deploy time without editing Vault:
```bash
export KAFKA_FRAUD_PASSWORD=your-strong-password
export KAFKA_TXN_PASSWORD=your-strong-password
export KAFKA_SCHEMA_REGISTRY_PASSWORD=your-strong-password
./k8s/deploy.sh
```

### TLS certificates

**Docker Compose** — `docker/kafka/certs/` contains development-only, self-signed certificates (CA CN: `fraud-engine-dev-ca`, valid 365 days). They are committed to the repository because they carry no production value. The broker certificate includes SANs for both `kafka` (Docker-internal hostname) and `localhost` (host access), so hostname verification passes on both paths.

**Kubernetes / AWS EKS** — `deploy.sh` generates a fresh self-signed CA and broker certificate on every run using `keytool`. The resulting JKS files are stored as K8s Secrets:

| Secret name | Contents | Mounted into |
|---|---|---|
| `kafka-server-certs` | `kafka.keystore.jks` (broker cert + key) | Kafka broker pod |
| `kafka-client-truststore` | `kafka.truststore.jks` (CA cert only) | `fraud-service`, `transaction-service`, Schema Registry pods |

For production AWS deployments, replace the self-signed CA with a certificate from AWS ACM Private CA or your corporate PKI and store JKS passwords in Vault rather than as plain K8s Secret literals.

### Running in IDE / local CLI

When running `fraud-service` or `transaction-service` directly from an IDE (Docker Compose stack must be running):
```bash
export KAFKA_BOOTSTRAP_SERVERS=localhost:29092
export KAFKA_SASL_USERNAME=fraud-service          # or transaction-service
export KAFKA_SASL_PASSWORD=fraud-service-secret   # must match the value used at stack startup
export KAFKA_SSL_TRUSTSTORE_LOCATION=/absolute/path/to/docker/kafka/certs/client.truststore.jks
export KAFKA_SSL_TRUSTSTORE_PASSWORD=dev-kafka-secret
export SCHEMA_REGISTRY_HOST=localhost             # Schema Registry on port 8081
```

## Engineering validation and operations

### Running tests

```bash
# Unit and slice tests only (no Docker required)
mvn -pl fraud-common,fraud-service test -am -B

# Full build — tests, coverage gate (≥ 80%), and JaCoCo report
mvn -pl fraud-common,fraud-service verify -am -B

# Repository integration tests require Docker (Testcontainers + PostgreSQL)
# They skip automatically when Docker is unavailable

# Mutation testing (PIT) — skipped by default, enable explicitly
mvn verify -pl fraud-common,fraud-service -am -B -DskipPitest=false
```

Coverage report: `fraud-service/target/site/jacoco/index.html`  
Mutation report: `fraud-service/target/pit-reports/index.html`

### Contract tests (Pact)

Consumer-driven contract tests (Pact v4) cover both Kafka contracts. `fraud-service` plays **two roles** in the broker:

| Role | Pacticipant | Contract | Event |
|---|---|---|---|
| Consumer | `fraud-service` → `transaction-service` | `TransactionReceivedContractTest` | `transaction.received` |
| Provider | `fraud-service` ← `analytics-service` | `FraudEvaluationCompletedContractTest` + `FraudEvaluationCompletedBrokerVerificationTest` | `fraud.evaluation.completed` |

**Service dependency map**

```
transaction-service  ──(transaction.received)──▶  fraud-service  ──(fraud.evaluation.completed)──▶  analytics-service
     Provider                                   Consumer + Provider                                        Consumer
```

- `transaction-service` publishes raw transaction events; `fraud-service` consumes them to trigger rule evaluation.
- `fraud-service` publishes evaluation outcomes; `analytics-service` (and any future downstream) consumes them.
- `api-gateway` routes REST traffic to `fraud-service`; it is not a Pact pacticipant.

**Running the contracts locally**

```bash
# Contract 1 — fraud-service consumes transaction.received
# Step 1: Consumer generates the pact file
mvn -pl fraud-common,fraud-service test -am -B -Dtest=TransactionReceivedContractTest
# Writes: fraud-service/target/pacts/fraud-service-transaction-service.json

# Step 2: Provider verifies
mvn -pl fraud-common,transaction-service test -am -B -Dtest=TransactionReceivedContractVerificationTest

# Contract 2 — fraud-service produces fraud.evaluation.completed
# Step 1: Consumer pact file generated by fraud-service test (simulates analytics-service expectations)
mvn -pl fraud-common,fraud-service test -am -B -Dtest=FraudEvaluationCompletedContractTest
# Writes: fraud-service/target/pacts/analytics-service-fraud-service.json

# Step 2: Provider verification runs against PactFlow broker in CI only (PACT_BROKER_VERIFY=true)
```

`TransactionReceivedContractVerificationTest` resolves its pact via `@PactFolder("../fraud-service/target/pacts")` and runs locally. `FraudEvaluationCompletedBrokerVerificationTest` pulls pacts from PactFlow and only runs in CI (`PACT_BROKER_VERIFY=true`).

**PactFlow broker state (as of 2026-07-30, commit `c8bb41a`)**

All three pacticipants pass `can-i-deploy`:

| Pacticipant | Role | Can Deploy? | Environment |
|---|---|---|---|
| `fraud-service` | Consumer + Provider | ✅ | Production |
| `transaction-service` | Provider | ✅ | Production |
| `analytics-service` | Consumer | ✅ | — (simulated; no `record-deployment` step) |

`analytics-service` has no Production environment recorded because its pact is a **producer-defined contract**: the fraud-service team authored the `analytics-service` consumer expectations inside `FraudEvaluationCompletedContractTest` to document the guaranteed event shape before any real consumer exists. This is a deliberate pattern — it pins the `fraud.evaluation.completed` schema against breaking changes in CI and gives any future analytics-service team a machine-readable starting point. Because no real analytics-service pipeline calls `broker record-deployment`, PactFlow has no environment entry for it; `can-i-deploy` still passes because it only requires provider verification to exist, not that the consumer be recorded in an environment.

**fraud-service** — `can-i-deploy` green · Consumer (`transaction.received`) + Provider (`fraud.evaluation.completed`)

![fraud-service can-i-deploy — all required verification results published and successful](docs/images/pactflow-fraud-service-can-i-deploy.png)

![fraud-service integrations — analytics-service (Consumer) and transaction-service (Provider)](docs/images/pactflow-fraud-service-integrations.png)

**transaction-service** — `can-i-deploy` green · Provider (`transaction.received`)

![transaction-service can-i-deploy — all required verification results published and successful](docs/images/pactflow-transaction-service-can-i-deploy.png)

![transaction-service integration — fraud-service (Consumer, production)](docs/images/pactflow-transaction-service-integrations.png)

**analytics-service** — `can-i-deploy` green · Consumer (`fraud.evaluation.completed`, producer-defined pact)

![analytics-service can-i-deploy — all required verification results published and successful](docs/images/pactflow-analytics-service-can-i-deploy.png)

![analytics-service integration — fraud-service (Provider, verified)](docs/images/pactflow-analytics-service-integrations.png)

The CI pipeline publishes pacts, runs both provider verifications, records deployments for `transaction-service` and `fraud-service`, and gates `record-deployment` behind `can-i-deploy`. See [docs/DESIGN.md § Consumer-Driven Contract Tests](docs/DESIGN.md#consumer-driven-contract-tests) for the full PactFlow pipeline diagram and broker strategy.

### CI

The pipeline runs on every push and pull request to `main` via GitHub Actions (`.github/workflows/ci.yml`). Three jobs run **in parallel**, completing the full pipeline in under 5 minutes:

| Job | What it does | Typical duration |
|---|---|---|
| **Terraform Format & Validate** | `terraform init -backend=false`, `fmt -check -recursive`, `validate`. No AWS credentials required; catches formatting drift and inter-module reference errors before any infrastructure change lands. | ~25s |
| **Mutation Testing (PIT)** | PIT 1.19.1 re-runs the test suite against mutated bytecode (negated conditionals, removed return values, swapped arithmetic operators, etc.) and fails the build if the mutation score falls below **70%**. Compiled to Java 22 target for ASM compatibility. HTML + XML reports uploaded as artifacts (30-day retention). | ~4m 37s |
| **Build, Test & Coverage** | `mvn verify` across all four modules: compiles, runs the full test suite (unit + `@DataJpaTest` + Testcontainers integration tests), enforces the JaCoCo gate (≥ 80% line coverage on business-logic classes), publishes both Kafka pacts to PactFlow, runs both provider verifications, and gates `record-deployment` behind `can-i-deploy`. JaCoCo HTML, Surefire XML, and generated Pact contracts uploaded as artifacts. | ~3m 49s |

Repository integration tests (`@DataJpaTest` + Testcontainers PostgreSQL) run automatically on the Actions runner, which has Docker available. They skip when Docker is absent (local machines without a running daemon).

### Latest Verified Run

CI #52 — [`c8bb41a`](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/30555109898) · `main` · 2026-07-30

| Job | Status | Duration |
|---|---|---|
| Terraform Format & Validate | ✅ passed | 25s |
| Mutation Testing (PIT) | ✅ passed (score ≥ 70%) | 4m 37s |
| Build, Test & Coverage | ✅ passed | 3m 49s |
| **Total** | **✅ Success** | **4m 42s** |

Artifacts produced: PIT mutation report · JaCoCo coverage report · Surefire test results · generated Pact contracts (4 total, 30-day retention).

### Load testing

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

# Port-forward to api-gateway (traffic path matches production)
kubectl port-forward svc/api-gateway 8080:80 -n fraud-engine &

# Run functional (from load-tests/)
cd load-tests
locust -f locustfile.py FunctionalTestUser --headless -u 1 -r 1 \
    --run-time 2m --host http://localhost:8080 \
    --html results/functional.html --csv results/functional
```

HTML reports and CSV histograms from the last test run are in `load-tests/results/`. See `docs/DESIGN.md § Performance Results` for a summary table and findings.

### Observability

### Metrics

All modules expose `/actuator/prometheus`. Prometheus scrapes every 15 s; a pre-provisioned Grafana dashboard (`docker/grafana/dashboards/fraud-engine.json`) covers HTTP request rate (by URI and status), p50/p95/p99 latency, 5xx error rate, HikariCP connection pool saturation and timeout rate, JVM heap utilisation, live and peak virtual-thread counts, GC pause time, Redis circuit-breaker state, Kafka consumer lag on `transaction.received`, fraud decision rate by outcome (APPROVED / FLAGGED / BLOCKED), and risk score p50/p95/p99.

### Alert rules

Two Grafana unified alert rules are provisioned from `docker/grafana/provisioning/alerting/fraud-engine-alerts.yaml` and load automatically on startup alongside the dashboard — no manual configuration required:

| Alert | Condition | Pending period | Severity |
|---|---|---|---|
| **Blocked Transaction Rate High** | `rate(fraud_decisions_total{decision="BLOCKED"}[5m]) > 0.05/s` | 2 min | warning |
| **Risk Score p99 Elevated** | `histogram_quantile(0.99, fraud_risk_score_bucket) > 80` | 5 min | critical |

Alerts appear under **Alerting → Alert rules** in Grafana (http://localhost:3000). To wire notifications, add a contact point under **Alerting → Contact points** and update the default notification policy.

### Distributed tracing

`fraud-service` and `api-gateway` instrument with Micrometer Tracing backed by the OpenTelemetry SDK. Spans are exported via OTLP HTTP (port 4318) to Jaeger. The default sampling probability is **5 %** (`OTEL_SAMPLING_PROBABILITY=0.05`) — raise it to `1.0` locally when debugging. `X-Correlation-ID` is injected at the gateway edge (generated if absent), forwarded to fraud-service on the mutated request, and echoed on the response, enabling log/span correlation independent of the trace backend.

### Structured logging

All non-`local` profiles emit JSON (Logstash-Logback-Encoder). Every line carries MDC fields `traceId`, `spanId`, `clientName`, `transactionId`, and `customerId`, which correlate directly with Jaeger spans via `traceId`.

See [docs/DESIGN.md § Distributed Tracing](docs/DESIGN.md#distributed-tracing) and [§ Metrics and Monitoring](docs/DESIGN.md#metrics-and-monitoring) for the full span instrumentation inventory, sampling rate rationale, and Grafana panel breakdown.

## Deployment architecture

### Kubernetes deployment

The `k8s/` directory contains a full production deployment for AWS EKS. Prerequisites: an EKS cluster with the [AWS Load Balancer Controller](https://kubernetes-sigs.github.io/aws-load-balancer-controller/) installed, an ACM certificate and a WAF v2 Web ACL. To provision the AWS foundation (VPC, EKS, RDS, WAF, ACM) before running the deploy script, see [`terraform/README.md`](terraform/README.md). A single script provisions the entire stack:

```bash
export RDS_ENDPOINT=fraud-db.xxxxxxxx.eu-west-1.rds.amazonaws.com
export ACM_CERTIFICATE_ARN=arn:aws:acm:eu-west-1:123456789012:certificate/xxxx
export WAF_ACL_ARN=arn:aws:wafv2:eu-west-1:123456789012:regional/webacl/fraud-engine/xxxx
export POSTGRES_APP_PASSWORD=<rds-frauduser-password>
bash k8s/deploy.sh
```

Traffic path: `AWS ALB → api-gateway → fraud-service`. To access the API after deployment:

```bash
# Point a CNAME record to the ALB hostname printed at the end of deploy.sh, then:
curl -s -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" \
  https://fraud-engine.example.com/api/v1/rules | jq

# Or port-forward directly to the api-gateway (bypasses ALB, still through gateway):
kubectl port-forward svc/api-gateway 8080:80 -n fraud-engine
curl -s -H "X-API-Key: $API_KEY_RISK_MANAGEMENT" http://localhost:8080/api/v1/rules | jq
```

### Secrets management

Credentials are not stored in source control. The deploy script installs the External Secrets Operator and provisions HashiCorp Vault, which syncs secrets into native K8s Secrets before any application pod starts:

```
Vault kv (fraud-engine/postgres, kafka, redis)
    └─ ESO SecretStore → ExternalSecret → K8s Secret
                                              └─ mounted into pod as env var
```

Override any Kafka or Redis credential at deploy time without modifying files:

```bash
KAFKA_FRAUD_PASSWORD=my-pass bash k8s/deploy.sh
```

### Teardown

```bash
bash k8s/teardown.sh
```

## Technical reference

### Design

See [`docs/DESIGN.md`](docs/DESIGN.md) for detailed architecture decisions, rule design rationale, concurrency model (Java 25 virtual threads via `Executors.newVirtualThreadPerTaskExecutor()`), API gateway design, security model, and resilience patterns.

Key decisions are recorded as Architecture Decision Records in [`docs/adr/`](docs/adr/):

| ADR | Decision |
|---|---|
| [ADR-0001](docs/adr/0001-avro-schema-registry.md) | Avro + Confluent Schema Registry over plain JSON for Kafka event serialization |
| [ADR-0002](docs/adr/0002-redis-rate-limiting.md) | Redis token bucket over in-memory Caffeine for multi-replica rate limiting |
| [ADR-0003](docs/adr/0003-append-only-evaluation-entity.md) | Append-only `FraudEvaluationEntity` with `@Immutable` for audit trail integrity |
| [ADR-0004](docs/adr/0004-command-query-separation.md) | CQS split of `FraudEvaluationService` into separate command and query services |

### Technology stack

| Concern | Choice |
|---|---|
| Language | Java 25 |
| Framework | Spring Boot 3.5.3 |
| API gateway | Spring Cloud Gateway 2024.0.1 (WebFlux, reactive) |
| Persistence | Amazon RDS PostgreSQL 16.6 (Multi-AZ, gp3, KMS-encrypted) + Spring Data JPA / Hibernate (`ddl-auto: validate`) |
| Caching / state | Redis 7 (velocity, dedup, geo caches; gateway rate-limit token buckets) |
| Messaging | Apache Kafka 3.9 (KRaft, SASL_SSL, SCRAM-SHA-512) + Confluent Schema Registry 7.8 (Avro, BACKWARD compatibility) |
| Security | Spring Security — API key authentication, BCrypt hashing, role-based access control (`@PreAuthorize`) |
| Input validation | Jakarta Bean Validation — `@NotBlank`, `@Pattern`, `@DecimalMin/Max`, `@Digits`, `@PastOrPresent`, custom `@ValidIpAddress` |
| API docs | SpringDoc OpenAPI 3 / Swagger UI (springdoc 2.8.9) |
| Observability — metrics | Micrometer + Prometheus v2.54.1 (scrapes `/actuator/prometheus`), Grafana 11.2 (pre-provisioned Prometheus datasource + fraud-engine dashboard) |
| Observability — tracing | Micrometer Tracing → OpenTelemetry SDK → OTLP export → Jaeger 1.60 all-in-one; `X-Correlation-ID` propagated end-to-end |
| Logging | Logstash-Logback-Encoder 7.4 — structured JSON in all non-local profiles; MDC fields: `traceId`, `spanId`, `clientName`, `transactionId`, `customerId` |
| Resilience | Resilience4j — circuit breaker on Redis (fraud-service), circuit breaker on fraud-service route (api-gateway) |
| Build | Maven 3.9 multi-module (4 modules: common, fraud-service, transaction-service, api-gateway) |
| Containerisation | Docker Compose (local validation) + Kubernetes manifests (`k8s/`) targeting AWS EKS 1.31 |
| Secrets management | HashiCorp Vault + External Secrets Operator |
| Load balancing | AWS Load Balancer Controller 2.10 (IRSA) — provisions internet-facing ALB with ACM TLS 1.3 (`ELBSecurityPolicy-TLS13-1-2-2021-06`), AWS WAF v2 (Common + KnownBadInputs managed rule groups), Shield Standard; Spring Cloud Gateway (per-key rate limit, circuit breaker); K8s HPA (2–10 replicas), PodDisruptionBudget |
| Infrastructure as code | Terraform — VPC, EKS, RDS, ACM, WAF v2, ECR; remote state via S3 + DynamoDB |

