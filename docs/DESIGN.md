# Fraud Rule Engine — Design Document

> See also: [README.md](../README.md) for quick-start, API examples, and running instructions.

## Table of Contents

- [Business Context](#business-context)
- [System Overview](#system-overview)
- [Module Responsibilities](#module-responsibilities)
- [Fraud Rule Engine Design](#fraud-rule-engine-design)
  - [Concurrent Evaluation via Virtual Threads](#concurrent-evaluation-via-virtual-threads)
  - [Weighted Composite Scoring](#weighted-composite-scoring)
  - [Rule Inventory](#rule-inventory)
- [Layering (Separation of Concerns)](#layering-separation-of-concerns)
- [Event-Driven Design](#event-driven-design)
  - [Past-Tense Naming](#past-tense-naming)
  - [Kafka Configuration](#kafka-configuration)
- [Virtual Threads](#virtual-threads)
- [Distributed Tracing](#distributed-tracing)
  - [Stack](#stack)
  - [Propagation](#propagation)
  - [Log Correlation](#log-correlation)
  - [Configuration](#configuration)
- [Metrics and Monitoring](#metrics-and-monitoring)
  - [Stack](#stack-1)
  - [What Is Scraped](#what-is-scraped)
  - [Grafana Dashboard](#grafana-dashboard)
  - [Running Locally (Docker Compose)](#running-locally-docker-compose)
  - [Running on Kubernetes](#running-on-kubernetes)
- [Event Schema Contract](#event-schema-contract)
  - [Why Avro and Schema Registry](#why-avro-and-schema-registry)
  - [Schema Registry Wire Format](#schema-registry-wire-format)
  - [Registered Schemas](#registered-schemas)
  - [Schema Evolution Contract](#schema-evolution-contract)
  - [Amount as a Decimal String](#amount-as-a-decimal-string)
  - [Checking Registered Schemas](#checking-registered-schemas)
- [Resilience](#resilience)
  - [Redis Circuit Breaker](#redis-circuit-breaker)
- [Security](#security)
- [Scalability](#scalability)
- [Trade-Off Table](#trade-off-table)
- [Testing](#testing)
  - [Test Pyramid](#test-pyramid)
  - [What Is Intentionally Not Covered](#what-is-intentionally-not-covered)
- [Performance Results](#performance-results)
  - [Test Scenarios](#test-scenarios)
  - [Findings and Production Mitigations](#findings-and-production-mitigations)
- [What I Would Add With More Time](#what-i-would-add-with-more-time)

---

## Business Context

The fraud engine is designed for a payment or lending platform that needs to make immediate risk decisions on incoming transactions. Its job is to protect the business from fraud, support compliance and audit requirements, and keep customer friction low by approving low-risk traffic quickly while escalating suspicious activity.

The system therefore balances three goals: fast decisioning, a traceable audit trail, and flexible rule configuration. That business need drives the architecture: synchronous REST for immediate checks, Kafka for event-driven processing, PostgreSQL for durable history, Redis for short-lived state, and a rule engine that can evolve without changing the API surface when the existing transaction contract is sufficient.

### Business Requirements

| Requirement | Why it matters |
|---|---|
| Real-time decisioning | The business needs to approve, flag, or block transactions immediately. |
| Fraud mitigation | Rules must detect risky patterns and lower fraud exposure. |
| Audit trail | Every evaluation must be stored for investigation, reporting, and compliance. |
| Flexible policy changes | Thresholds and rule inputs should be configurable without reworking the entire service. |
| Low-friction UX | Safe transactions should pass quickly so legitimate customers are not delayed. |
| Multiple ingestion paths | The platform must support both synchronous API calls and Kafka-based event processing. |

### Example Scenario

Consider `20260727-00981` for **QuickBet Nigeria Ltd** (MCC `7995`): `74,500 ZAR`, new account, country `NG`, at `02:13 SAST`. This single transaction exercises the design well because several independent rules can fire together — blocked country, amount threshold, merchant risk, new-account high value, and time-of-day — and the engine still returns one decision with a full per-rule audit trail.

That makes the design robust: the same transaction can arrive through REST or Kafka, the rule engine can evaluate it concurrently, and the result is stored and published without coupling the rules to the delivery mechanism.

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

## System Overview

The Fraud Rule Engine processes financial transactions from two entry points — a synchronous REST API and an asynchronous Kafka consumer — evaluates each transaction against nine configurable fraud rules concurrently, persists the full evaluation audit trail to PostgreSQL, and publishes the result as a domain event to a downstream Kafka topic.

## Why Java Fits This System

Java is a strong fit for this backend because the service is enterprise-oriented, stateful, and integration-heavy. The codebase benefits from Java's strong typing, mature Spring ecosystem, stable JVM performance, and straightforward support for concurrent request handling, Kafka consumers, JPA/Hibernate persistence, security, and observability.

That combination matters here because the system needs to keep the rule engine, API layer, persistence model, and asynchronous messaging consistent over time. Java gives us a clear domain model, predictable runtime behavior, and a large ecosystem of proven libraries for the exact infrastructure this service uses.

```
┌─────────────────────────────────────────────────────────────────────────┐
│                        fraud-rule-engine                                │
│                                                                         │
│  ┌──────────────────┐     transaction.received     ┌─────────────────┐ │
│  │  transaction-    │─────────────────────────────▶│  Kafka Consumer │ │
│  │  service         │                              │  (fraud-service) │ │
│  │  (event source)  │                              └────────┬────────┘ │
│  └──────────────────┘                                       │          │
│                                                             ▼          │
│  ┌──────────────────┐     POST /api/v1/            ┌─────────────────┐ │
│  │  REST Client     │──────evaluations/assess─────▶│  REST API       │ │
│  │  (synchronous)   │                              │  (fraud-service) │ │
│  └──────────────────┘                              └────────┬────────┘ │
│                                                             │          │
│                                                             ▼          │
│                                                   ┌──────────────────┐ │
│                                                   │ FraudRuleEngine  │ │
│                                                   │ (virtual threads │ │
│                                                   │  9 rules run     │ │
│                                                   │  concurrently)   │ │
│                                                   └────────┬─────────┘ │
│                                          ┌─────────────────┼────────┐  │
│                                          ▼                 ▼        ▼  │
│                                     ┌─────────┐    ┌────────┐  ┌──────┐│
│                                     │PostgreSQL│    │ Redis  │  │Kafka ││
│                                     │(audit   │    │(state: │  │event ││
│                                     │ trail)  │    │velocity│  │out)  ││
│                                     └─────────┘    │dup/geo)│  └──────┘│
│                                                    └────────┘          │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## Module Responsibilities

| Module | Responsibility |
|---|---|
| `fraud-common` | Avro event schemas (`.avsc`), Avro-generated `SpecificRecord` classes (`TransactionReceived`, `FraudEvaluationCompleted`), topic constants |
| `transaction-service` | Upstream payment processing service. Publishes `TransactionReceived` events to Kafka at a configurable rate, simulating a real payment flow with standard, suspicious, and high-risk transaction profiles |
| `fraud-service` | Core engine — Kafka consumer, rule evaluation, ORM persistence, REST API |

---

## Fraud Rule Engine Design

### Concurrent Evaluation via Virtual Threads

All nine rules are evaluated concurrently using `Executors.newVirtualThreadPerTaskExecutor()`. Each rule is submitted as an independent `Future` subtask on a virtual thread. If any rule throws an unexpected exception, it propagates as a `FraudEngineException`. `StructuredTaskScope` (JEP 505) remains a preview API in Java 25; using the GA executor gives the same concurrent virtual-thread execution without requiring `--enable-preview`.

Evaluation wall-clock time equals the slowest single rule, not the sum of all rules.

### Weighted Composite Scoring

Each rule contributes an independent score when triggered. Scores are summed (capped at 100) to produce the final `riskScore`.

| Score range | Decision |
|---|---|
| 0–29 | `APPROVED` |
| 30–69 | `FLAGGED` |
| 70–100 | `BLOCKED` |

`FraudDecision` is a sealed interface with nested record implementations (`Approved`, `Flagged`, `Blocked`). Pattern matching for switch handles all branches exhaustively at compile time.

### Rule Inventory

| Rule | Max Score | State | Trigger condition |
|---|---|---|---|
| `VELOCITY_CHECK` | 40 | Redis ZSET | > 5 transactions from same account within 60s |
| `AMOUNT_THRESHOLD` | 50 | Stateless | Amount > R50,000 |
| `IDEMPOTENCY_CHECK` | 60 | PostgreSQL | Same `transactionId` already evaluated |
| `DUPLICATE_DETECTION` | 55 | Redis | Same merchant+amount+account fingerprint within 5min |
| `MERCHANT_RISK` | 35 | Stateless | MCC in high-risk category list (gambling, crypto, wire transfer) |
| `TIME_OF_DAY` | 20 | Stateless | Transaction between 00:00–04:59 SAST (hour < 5) |
| `GEOGRAPHIC_ANOMALY` | 45 | Redis | Country code differs from last known location |
| `NEW_ACCOUNT_HIGH_VALUE` | 40 | Stateless | New account + amount > R10,000 |
| `COUNTRY_BLOCKLIST` | 80 | Stateless | Country in blocked jurisdiction list (default: NG, KP, IR — configurable via `fraud.rules.blocked-countries`) |

Rules are injected as `List<FraudRule>` Spring beans. Adding a new rule requires implementing the `FraudRule` interface and annotating the class `@Component` — no changes to `FraudRuleEngine`.

---

## Layering (Separation of Concerns)

```
api/controller    →  HTTP routing, input validation, response mapping. Zero business logic.
domain/service    →  All business logic. Orchestrates engine, persistence, event publishing.
engine/           →  Rule evaluation only. No persistence, no HTTP concerns.
kafka/            →  Event translation only. Delegates to service layer.
persistence/      →  All DB interaction. No business logic outside repositories.
```

Violations of this contract (e.g., a controller calling a repository directly) are treated as architectural defects.

---

## Event-Driven Design

### Past-Tense Naming

Events represent facts that have already occurred:
- `TransactionReceived` — a transaction was received by the upstream payment system
- `FraudEvaluationCompleted` — a fraud evaluation finished

Noun-based names (`TransactionEvent`) are avoided because they are ambiguous — they don't communicate whether the event is a command, a query result, or a domain fact.

### Kafka Configuration

- **KRaft mode** — no Zookeeper. Single combined broker+controller node in both Docker Compose and Kubernetes; scales to a multi-node cluster in production with no config changes other than `KAFKA_CONTROLLER_QUORUM_VOTERS`.
- **Kubernetes StatefulSet** (`k8s/kafka.yaml`) uses `apache/kafka:latest` (official ASF image). The Bitnami Kafka image is no longer freely available — Bitnami Secure Images require a paid subscription (gated since August 2025). SCRAM-SHA-512 credentials are bootstrapped in the init container via `kafka-storage.sh --add-scram` before the broker starts, so no PLAINTEXT listener is needed. `deploy.sh` regenerates TLS certificates on every run and restarts the StatefulSet so the broker always picks up the current keystore.
- **Producer**: `acks=all`, `retries=3`, `enable.idempotence=true` — strongest durability guarantee; producer-side deduplication prevents retry-induced duplicates.
- **Consumer**: DLT (Dead Letter Topic) with 3 retries + 1s fixed backoff for transient failures. `DeserializationException` and `IllegalArgumentException` bypass retries entirely and go straight to `transaction.received.DLT`, preventing a poison pill from stalling the partition.
- **DLT consumer** (`DltConsumer`): a separate `@KafkaListener` on `transaction.received.DLT` using a `ByteArrayDeserializer` consumer factory so it can receive any payload — including messages that failed deserialization in the first place. Extracts `kafka_dlt-original-topic`, `kafka_dlt-exception-fqcn`, and `kafka_dlt-exception-message` headers and logs a structured ERROR for alerting. The MDC field `dltOriginalTopic` scopes the log line for correlation. A separate group ID (`{group-id}-dlt`) and `dltListenerContainerFactory` isolate the DLT consumer from the main processing pipeline.
- **Idempotent consumer**: duplicate `TransactionReceived` events (Kafka at-least-once delivery) are detected at the service layer via `existsByTransactionId` and silently acknowledged without re-processing. `TransactionAlreadyProcessedException` is caught inside the consumer and is NOT re-thrown — the message is acked and never delivered to the DLT.

---

## Virtual Threads

`spring.threads.virtual.enabled=true` applies virtual threads to all Tomcat request threads. The Kafka listener container factory is additionally configured with a `SimpleAsyncTaskExecutor` with `setVirtualThreads(true)`, ensuring Kafka consumer threads are also virtual.

`FraudRuleEngine` submits each rule to a `newVirtualThreadPerTaskExecutor()` — each rule runs as a virtual thread. Because virtual threads are cheap to create, concurrent rule evaluation adds no meaningful overhead even at high throughput.

---

## Distributed Tracing

### Stack

OpenTelemetry traces are exported via the OTLP/HTTP protocol to Jaeger all-in-one (`jaegertracing/all-in-one:1.62`). The Spring Boot integration uses the Micrometer Tracing bridge (`micrometer-tracing-bridge-otel`) which converts Micrometer `Observation` spans to OTel SDK spans transparently. No Java agent is required.

```
transaction-service                          fraud-service
      │                                            │
      │  ┌─────────────────────────────────────────┴──────────────────────────┐
      │  │                 Trace: e2e-transaction                              │
      │  │                                                                     │
      ▼  ▼                                                                     │
 publish span              receive span             evaluate span              │
(transaction.received)  → (transaction.received)  → (fraud.evaluation)        │
                                                         │                     │
                                                         └── publish span      │
                                                         (fraud.evaluation     │
                                                          .completed)          │
      └──────────────────────────────────────────────────────────────────────┘
                         all spans share one traceId
```

### Propagation

Trace context is carried as a W3C `traceparent` header in Kafka message metadata. Spring Kafka automatically injects this header on the producer side and extracts it on the consumer side when observation is enabled.

| Instrumentation point | How |
|---|---|
| HTTP request into `fraud-service` | Auto-instrumented by Spring MVC observation |
| `transaction-service` → Kafka publish | Spring Kafka `KafkaTemplate.setObservationEnabled(true)` injects `traceparent` |
| `fraud-service` Kafka consumer | `ContainerProperties.setObservationEnabled(true)` reads `traceparent`, creates child span |
| `FraudEvaluationService.evaluate()` | `@Observed(name = "fraud.evaluation")` creates a named child span via `ObservedAspect` |
| `fraud-service` → Kafka publish | `KafkaTemplate.setObservationEnabled(true)` on the `FraudEvaluationCompleted` producer |

### Log correlation

`traceId` and `spanId` are automatically injected into MDC by Micrometer Tracing and appear in every log line:

```
2026-07-22 20:00:01.123 [virtual-thread-1] INFO  traceId=4bf92f3577b34da6a3ce929d0e0e4736 spanId=00f067aa0ba902b7 ...
```

This allows correlating all log lines for a single end-to-end transaction by filtering on `traceId`.

### Configuration

| Property | Default | Docker Compose override | Notes |
|---|---|---|---|
| `management.tracing.sampling.probability` | `${OTEL_SAMPLING_PROBABILITY:0.05}` | `1.0` | **5% in production** — at 1 000 RPS, 100% sampling generates ~86 M spans/day and adds measurable overhead on every request. 5% gives a statistically representative view at a fraction of the cost. Docker Compose overrides to 100% so every local trace is visible. In production, tune based on traffic: `0.01`–`0.10` is typical. |
| `management.otlp.tracing.endpoint` | `http://${OTEL_COLLECTOR_HOST:localhost}:4318/v1/traces` | — | `OTEL_COLLECTOR_HOST=jaeger` in Docker/K8s; defaults to `localhost` for IDE runs that port-forward Jaeger. |

---

## Metrics and Monitoring

### Stack

Metrics are collected via **Micrometer** and scraped by **Prometheus** every 15 seconds from `/actuator/prometheus`. **Grafana** visualises them in a pre-provisioned dashboard that auto-loads on startup.

```
fraud-service                  Prometheus                  Grafana
  :8080/actuator/prometheus  ←  scrape every 15s  →  visualise (port 3000)
```

`micrometer-registry-prometheus` is on the classpath; Spring Boot auto-configures the `/actuator/prometheus` endpoint with no additional code.

### What is scraped

| Metric family | Example metric | Why it matters |
|---|---|---|
| HTTP server | `http_server_requests_seconds_{count,sum,bucket}` | Latency percentiles (p50/p95/p99) and error rate |
| HikariCP | `hikaricp_connections_{active,idle,pending,max}` | DB pool saturation — the bottleneck found in load testing |
| HikariCP timeouts | `hikaricp_connections_timeout_total` | Leading indicator of connection pool exhaustion |
| JVM heap | `jvm_memory_{used,max}_bytes{area="heap"}` | Memory leak detection over soak period |
| JVM threads | `jvm_threads_live_threads` | Virtual thread count; should be much higher than platform threads |
| GC | `jvm_gc_pause_seconds_{sum,count}` | Latency impact of garbage collection |
| Resilience4j | `resilience4j_circuitbreaker_state{name="redis"}` | Redis circuit breaker state (0=CLOSED, 1=OPEN, 2=HALF_OPEN) |
| Kafka consumer | `kafka_consumer_fetch_manager_records_lag` | Consumer lag — unprocessed events building up |

### Grafana dashboard

The pre-provisioned dashboard (`docker/grafana/dashboards/fraud-engine.json`) loads automatically in Grafana. It has four panel rows:

1. **HTTP** — request rate by status, latency percentiles, error rate %
2. **Database** — HikariCP active / idle / pending / max connections, connection timeouts
3. **JVM** — heap utilisation %, live threads, GC pause time
4. **Infrastructure** — Redis circuit breaker state, Kafka consumer lag

### Running locally (Docker Compose)

```bash
docker compose up -d

# Grafana (admin / admin by default, override with GRAFANA_PASSWORD env var)
open http://localhost:3000

# Prometheus
open http://localhost:9090
```

### Running on Kubernetes

```bash
# Monitoring is deployed automatically by deploy.sh.
# Port-forward to access from the host:
kubectl port-forward svc/grafana    3000:3000 -n fraud-engine &
kubectl port-forward svc/prometheus 9090:9090 -n fraud-engine &
open http://localhost:3000
```

Prometheus uses Kubernetes endpoint service discovery in K8s — it picks up the `fraud-service` pod automatically via the `prometheus.io/scrape: "true"` annotation on `k8s/service.yaml`. No manual target configuration is required when the service scales out.

---

## Event Schema Contract

### Why Avro and Schema Registry

Both Kafka events — `TransactionReceived` and `FraudEvaluationCompleted` — are encoded as **Apache Avro** with schemas registered in **Confluent Schema Registry** (port 8081).

JSON serialization would work for a single team owning both ends of the pipe. Avro is the right choice here for three reasons:

1. **Schema-first discipline** — the `.avsc` files in `fraud-common/src/main/avro/` are the authoritative contract. Both services compile against the generated classes; you cannot publish a field that does not exist in the schema.
2. **Wire efficiency** — Avro binary is roughly 3–10× smaller than equivalent JSON for a typical financial transaction payload. At 1 000 RPS this matters.
3. **Schema evolution enforcement** — Schema Registry rejects registrations that break the declared compatibility mode. A downstream consumer is protected from unexpected payload changes even if the upstream team does not coordinate.

### Schema Registry wire format

Every Avro message on the wire uses the Confluent framing:

```
[ 0x00 ][ 4-byte schema ID ][ Avro binary payload ]
```

The magic byte (`0x00`) allows consumers to distinguish Avro from legacy formats. The schema ID is resolved against Schema Registry at startup; the actual schema bytes are never repeated on the wire after the first registration.

### Registered schemas

#### `TransactionReceived` — `transaction.received`

| Field | Avro type | Java type | Notes |
|---|---|---|---|
| `transactionId` | `string` | `String` | UUID |
| `externalRef` | `string` | `String` | Upstream reference |
| `customerId` | `string` | `String` | |
| `accountId` | `string` | `String` | |
| `merchantId` | `string` | `String` | |
| `merchantCategory` | `string` | `String` | ISO MCC |
| `amount` | `string` | `String` | Decimal string — preserves precision without a custom logical type |
| `currency` | `string` | `String` | ISO 4217 |
| `countryCode` | `string` | `String` | ISO 3166-1 alpha-2 |
| `ipAddress` | `["null","string"]` | `String` (nullable) | Optional; defaults to `null` |
| `occurredAt` | `long` / `timestamp-millis` | `Instant` | Epoch milliseconds; `TimestampMillisConversion` maps to `java.time.Instant` |

#### `FraudEvaluationCompleted` — `fraud.evaluation.completed`

| Field | Avro type | Java type | Notes |
|---|---|---|---|
| `evaluationId` | `string` | `String` | UUID |
| `transactionId` | `string` | `String` | Correlates to `TransactionReceived` |
| `customerId` | `string` | `String` | |
| `decision` | `string` | `String` | `APPROVED`, `FLAGGED`, or `BLOCKED` |
| `riskScore` | `int` | `int` | Composite weighted score |
| `evaluatedAt` | `long` / `timestamp-millis` | `Instant` | |

### Schema evolution contract

Both schemas are registered with **BACKWARD** compatibility — the default and safest mode. A new schema version is BACKWARD compatible if consumers running the old schema can read messages written with the new schema.

| Change | BACKWARD compatible? | Notes |
|---|---|---|
| Add optional field with `default` | ✅ Yes | Old consumers ignore the new field |
| Remove a field | ✅ Yes | Old consumers already don't use it |
| Add required field (no `default`) | ❌ No | Old consumers cannot read new messages |
| Rename a field | ❌ No | Treated as remove + add |
| Change field type (e.g. `int` → `long`) | ❌ No | Schema Registry rejects the registration |

**Rule of thumb for this project:** any new field must either have a `default` (for optional fields) or use a `["null", "string"]` union with `"default": null` (for nullable reference types). Never remove a field that a consumer depends on without a coordinated deployment.

### Amount as a decimal string

`amount` is typed as `string` rather than using Avro `bytes` + a custom decimal logical type. Rationale:

- Avro's built-in `decimal` logical type (bytes + precision/scale) requires all consumers to understand the precision/scale metadata. A mismatch silently produces wrong values.
- `string` round-trips through `new BigDecimal(event.getAmount())` without precision loss and is immediately human-readable in Kafka UI or Registry browser without a custom decoder.
- The trade-off is a few extra bytes per message — negligible at this scale.

### Checking registered schemas

```bash
# List all subjects
curl -s http://localhost:8081/subjects | jq

# Fetch latest TransactionReceived schema
curl -s http://localhost:8081/subjects/transaction.received-value/versions/latest | jq .schema | python3 -m json.tool

# Test compatibility before registering a candidate schema
curl -s -X POST \
  http://localhost:8081/compatibility/subjects/transaction.received-value/versions/latest \
  -H "Content-Type: application/vnd.schemaregistry.v1+json" \
  -d '{"schema": "{\"type\":\"record\",...}"}' | jq
```

---

## Resilience

### Redis circuit breaker

All three Redis operations — velocity recording, duplicate fingerprint check, and geographic location update — are routed through `RedisCircuitBreakerFacade`, which wraps every call in a Resilience4j `CircuitBreaker("redis")` configured via `application.yml`.

| Operation | Safe default on open circuit | Effect |
|---|---|---|
| `velocityRecord` | Returns `null` (treated as count 0) | Velocity rule does not trigger — no false blocks |
| `isDuplicate` | Returns `false` | Duplicate detection does not trigger — no false blocks |
| `getAndSetLocation` | Returns `null` (treated as "no prior location") | Geographic anomaly rule does not trigger |

A Redis outage therefore degrades gracefully: stateless rules (amount, country, merchant, time-of-day) continue to function normally, stateful rules become permissive. No evaluation fails with a 500 error because of Redis unavailability.

The circuit breaker opens after a configurable failure rate threshold and transitions to half-open automatically, resuming Redis calls once the connection recovers.

---

## Security

- API key authentication via `X-API-Key` header. Keys are stored as BCrypt hashes in `api_keys` table — the plain-text key is never persisted.
- `SecurityConfig` is fully `STATELESS` — no server-side session state.
- All exceptions are handled by `GlobalExceptionHandler` with a unified `ErrorResponse` shape. No stack traces, class names, or DB schema details are exposed to callers.
- MDC fields (`clientName`, `transactionId`, `customerId`) are used in logs; no PII, amounts, or account numbers are logged.
- OpenAPI documentation secured with `X-API-Key` scheme so Swagger UI prompts for the key.

---

## Scalability

- All collection endpoints are paginated — `Page<T>` responses, no unbounded queries.
- Stateful fraud rules (`VelocityRule`, `DuplicateDetectionRule`, `GeographicAnomalyRule`) use Redis, not in-process state. The service can scale horizontally without breaking rule correctness.
- Kubernetes HPA scales between 2 and 10 replicas based on CPU (70%) and memory (80%) utilisation, with a 120s scaleUp stabilisation window and a 1-pod/60s rate limit to prevent JVM startup CPU spikes from triggering a scale-out cascade.
- Separate `FraudEvaluationAnalyticsRepository` (ISP) isolates aggregate analytics queries from CRUD operations — analytics queries can be routed to a read replica without changing the CRUD repository.

---

## Trade-Off Table

| Decision | Chosen approach | Alternative | Why |
|---|---|---|---|
| Kafka mode | KRaft (no Zookeeper) | Zookeeper-based | KRaft is GA since Kafka 3.3, eliminates an operational dependency, and is the team standard |
| Dual entry points | REST + Kafka consumer | Kafka-only | REST enables synchronous fraud decisions (needed before payment routing); Kafka enables async post-processing and cross-system event propagation |
| Rule state | Redis | In-process cache | Redis is safe across multiple service replicas; in-process Caffeine breaks velocity/duplicate detection when horizontally scaled |
| Rule evaluation | Concurrent (virtual thread executor) | Sequential | Wall-clock time = slowest rule, not sum; virtual threads make this zero-cost |
| API authentication | API key + BCrypt | JWT | Simpler to demo; JWT would be preferred in production for per-user resource scoping |
| Rule extensibility | `@Component` bean injection | Database-driven rules | Simpler; rules are business logic, not user data; DB-driven rules would add operational complexity without a clear requirement |
| Deployment environment | Rancher Desktop (k3s) | AWS EKS | EKS costs $73/month for the control plane alone before a single pod runs. The full stack (EKS + t3.large worker + MSK) would cost ~$140/month; free-tier EC2 (t3.micro, 1 GB RAM) is insufficient for a 3.5 GB steady-state footprint. Rancher Desktop runs the identical manifests at zero cost and demonstrates the same production patterns. |
| Secrets management | HashiCorp Vault + External Secrets Operator | Plain K8s Secrets | Plain Secrets store credentials as base64 in etcd (not encrypted by default) and require credentials in source control to provision. Vault + ESO keeps plaintext out of git, provides a single audit trail for all secret access, and supports rotation without pod restarts. Static-token auth used here is a dev shortcut; production uses Kubernetes service-account auth with per-namespace Vault policies. |

---

## Testing

### Test pyramid

| Layer | Technology | What is covered |
|---|---|---|
| Unit — rule logic | JUnit 5, AssertJ | Each of the nine `FraudRule` implementations in isolation; boundary values for thresholds, BCrypt hash verification for `IdempotencyRule`, circuit-breaker fallback paths in `RedisCircuitBreakerFacade` |
| Unit — engine | JUnit 5, Mockito | `FraudRuleEngine` concurrent evaluation, score aggregation, cap at 100, decision thresholds |
| Unit — Kafka consumer | JUnit 5, Mockito | `TransactionEventConsumer` — happy path delegates to service, `TransactionAlreadyProcessedException` silently acked (not re-thrown to DLT), transient/illegal-argument exceptions propagate to `DefaultErrorHandler` |
| Unit — DLT consumer | JUnit 5, AssertJ | `DltConsumer` — all DLT headers present, missing headers (corrupt payload), raw bytes from `DeserializationException` scenario, `headerString` utility null-safety |
| Web slice | `@WebMvcTest`, Mockito | `FraudEvaluationController` — request validation, 201/409/401 response shapes, pagination envelope |
| Repository integration | `@DataJpaTest`, Testcontainers (PostgreSQL) | `FraudEvaluationRepository` — `@EntityGraph` eager-loads `ruleResults`, `findByDecision`, `findByCustomerId`, idempotency check |
| Functional / E2E | Locust (`load-tests/`) | Full HTTP path: rule correctness assertions, auth boundary, idempotency, pagination schema |

### What is intentionally not covered

- No integration test for the full `HTTP → engine → Kafka publish → persist` path. Kafka publish is fire-and-forget with async error logging (circuit-broken at Redis, not Kafka); end-to-end Kafka path is covered by the running stack and the transaction-service consumer flow.
- No contract tests between `transaction-service` and `fraud-service`. This is listed under "What I Would Add With More Time".

---

## Performance Results

All tests ran against a single `fraud-service` pod on Rancher Desktop (k3s, arm64) with 6 GB VM RAM.
Locust accessed the service via `kubectl port-forward` — the port-forward proxy adds ~5–15 ms overhead
that would not be present in a real ingress/load-balancer path.

### Test scenarios

| Scenario | Users | Duration | Requests | Errors | RPS | p50 | p95 | p99 | Finding |
|---|---|---|---|---|---|---|---|---|---|
| Functional | 1 | 2 min | 107 | **0 (0%)** | 0.9 | 130 ms | 180 ms | 230 ms | All 10 assertion types pass |
| Load | 50 | 5 min | 3,105 | **0 (0%)** | 10.4 | 3,200 ms | 6,400 ms | 7,900 ms | Single pod sustains 0% errors; latency rises under concurrency |
| Stress | 200 | 10 min | 2,669 | 2,412 **(90%)** | 5.6 | 30,000 ms | 61,000 ms | 89,000 ms | HikariCP pool exhausted (20 connections, 195 waiters) |
| Soak | 10 | 15 min | 2,083 | 23 **(1.1%)** | 2.3 | 150 ms | 840 ms | 31,000 ms | Stable baseline; rare p99 spikes from transient DB pool contention |
| Spike | 0→100→150 | 4 min | 755 | 165 **(22%)** | 4.0 | 1,000 ms | 34,000 ms | 40,000 ms | Recovers as load drops back to 10 users |

### Findings and production mitigations

**Breaking point:** HikariCP connection pool (default `spring.datasource.hikari.maximum-pool-size=10`, raised to 20 here) is exhausted when concurrent users exceed ~100. Every request requiring a DB connection — including the API-key lookup in `ApiKeyAuthFilter` — stalls for up to 30 s before timing out.

| Finding | Root cause | Production mitigation |
|---|---|---|
| Latency rises steeply at 50+ concurrent users | Single pod, single HikariCP pool | HPA scales out to 10 replicas; each pod has its own pool |
| 90% error rate at 200 users (stress) | HikariCP pool exhaustion | Scale horizontally; add read replica routed by `FraudEvaluationAnalyticsRepository` |
| p50 stable at 150 ms (soak, 10 users); p95 840 ms | No memory or connection leak over 15 min | Confirms no resource leak at sustainable load |
| Service degrades then **recovers** (spike) | DB pool released when load drops | Circuit breaker on DB (Resilience4j) would fail-fast earlier and reduce wait-queue build-up |

**Load test artefacts** (HTML reports + CSV histograms) are in `load-tests/results/`.

---

## What I Would Add With More Time

- **Per-client resource authorization**: associate each API key with an allowed customer scope; enforce at the repository query level. Currently any authenticated client can query any customer's evaluations.
- ~~**OpenTelemetry distributed tracing**~~ — implemented: W3C `traceparent` propagation across HTTP and Kafka; see `§ Distributed Tracing`.
- ~~**Schema registry**: register `TransactionReceived` and `FraudEvaluationCompleted` in Confluent Schema Registry or Apicurio with Avro schemas; document the schema evolution contract.~~ — implemented: Confluent Schema Registry 7.8 with Avro SpecificRecord, BACKWARD compatibility; see `§ Event Schema Contract`.
- **Contract tests**: Pact consumer-driven contract tests between `transaction-service` and `fraud-service` to catch schema breaking changes before they reach production.
- **Rule weight configuration via DB**: allow operations to tune rule weights and thresholds at runtime without a deployment.
