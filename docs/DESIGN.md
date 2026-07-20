# Fraud Rule Engine — Design Document

## System Overview

The Fraud Rule Engine processes financial transactions from two entry points — a synchronous REST API and an asynchronous Kafka consumer — evaluates each transaction against nine configurable fraud rules concurrently, persists the full evaluation audit trail to PostgreSQL, and publishes the result as a domain event to a downstream Kafka topic.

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
| `fraud-common` | Shared Kafka event types (`TransactionReceived`, `FraudEvaluationCompleted`), topic constants |
| `transaction-service` | Upstream payment processing service. Publishes `TransactionReceived` events to Kafka at a configurable rate, simulating a real payment flow with standard, suspicious, and high-risk transaction profiles |
| `fraud-service` | Core engine — Kafka consumer, rule evaluation, persistence, REST API |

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
| `TIME_OF_DAY` | 20 | Stateless | Transaction between 00:00–05:00 SAST |
| `GEOGRAPHIC_ANOMALY` | 45 | Redis | Country code differs from last known location |
| `NEW_ACCOUNT_HIGH_VALUE` | 40 | Stateless | New account + amount > R10,000 |
| `COUNTRY_BLOCKLIST` | 80 | Stateless | Country in blocked jurisdiction list |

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

- **KRaft mode** — no Zookeeper. Single combined broker+controller node in Docker Compose; scales to a multi-node cluster in production with no config changes other than `KAFKA_CONTROLLER_QUORUM_VOTERS`.
- **Producer**: `acks=all`, `retries=3`, `enable.idempotence=true` — strongest durability guarantee; producer-side deduplication prevents retry-induced duplicates.
- **Consumer**: DLT (Dead Letter Topic) with 3 retries + 1s fixed backoff for transient failures. `DeserializationException` bypasses retries entirely and goes straight to `transaction.received.DLT`, preventing a poison pill from stalling the partition.
- **Idempotent consumer**: duplicate `TransactionReceived` events (Kafka at-least-once delivery) are detected at the service layer via `existsByTransactionId` and silently acknowledged without re-processing.

---

## Virtual Threads

`spring.threads.virtual.enabled=true` applies virtual threads to all Tomcat request threads. The Kafka listener container factory is additionally configured with a `SimpleAsyncTaskExecutor` with `setVirtualThreads(true)`, ensuring Kafka consumer threads are also virtual.

`FraudRuleEngine` submits each rule to a `newVirtualThreadPerTaskExecutor()` — each rule runs as a virtual thread. Because virtual threads are cheap to create, concurrent rule evaluation adds no meaningful overhead even at high throughput.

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
- Kubernetes HPA scales between 2 and 10 replicas based on CPU (70%) and memory (80%) utilisation.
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

---

## What I Would Add With More Time

- **Per-client resource authorization**: associate each API key with an allowed customer scope; enforce at the repository query level. Currently any authenticated client can query any customer's evaluations.
- **OpenTelemetry distributed tracing**: propagate trace context across HTTP requests and Kafka message headers so a single transaction can be traced end-to-end across `transaction-service` → Kafka → `fraud-service`.
- **Schema registry**: register `TransactionReceived` and `FraudEvaluationCompleted` in Confluent Schema Registry or Apicurio with Avro schemas; document the schema evolution contract.
- **Resilience4j circuit breaker**: wrap the Redis calls in a circuit breaker so a Redis outage degrades gracefully (stateful rules return safe defaults) rather than failing all evaluations.
- **Contract tests**: Pact consumer-driven contract tests between `transaction-service` and `fraud-service` to catch schema breaking changes before they reach production.
- **Rule weight configuration via DB**: allow operations to tune rule weights and thresholds at runtime without a deployment.
