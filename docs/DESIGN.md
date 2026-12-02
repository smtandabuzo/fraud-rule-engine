# Fraud Rule Engine — System Design and Engineering Decisions

This document traces the Fraud Rule Engine from its original merchant fraud-screening design through the synthetic authorization and ATM extensions. It describes architectural decisions and implementation evolution; it does **not** represent a deployed payment switch.

**Reading path:** Start with the [project overview and application walkthrough](../README.md), explore the design below, then review [implementation status and CI evidence](CURRENT-IMPLEMENTATION-STATUS.md) and the [synthetic ATM protocol specification](specs/07-iso8583-atm-profile.md).

## Contents

Navigate by architectural concern or follow the sections in order to understand the design decisions, implementation boundaries and verification approach.

| Explore | Section | What you will find |
| :--- | :--- | :--- |
| **Purpose and evolution** | [System purpose and evolution](#system-purpose-and-evolution) · [Business context](#business-context) · [Architecture orientation](#architecture-orientation--implemented-flows-and-scope) · [Design evolution](#implementation-baseline-and-design-evolution) | Business drivers, implemented core/ATM pathways, boundaries and evolution |
| **Core architecture** | [Decision boundaries and data flow](#decision-boundaries-and-data-flow) · [Synthetic ATM design](#synthetic-atm-design--policy-persistence-and-recovery) · [End-to-end application and payment flows](#end-to-end-application-and-payment-flows) · [Fraud Rule Engine Design](#fraud-rule-engine-design) | Implemented ISO ATM preflight, payment evidence, reversal recovery and core fraud decisions |
| **Events and persistence** | [Event-Driven Design](#event-driven-design) · [Event Schema Contract](#event-schema-contract) · [ORM and Schema Management](#orm-and-schema-management) | Kafka events, Avro compatibility, PostgreSQL and schema governance |
| **Platform and security** | [Service boundaries and platform architecture](#service-boundaries-and-platform-architecture) · [API Gateway](#api-gateway) · [Security](#security) · [Resilience](#resilience) | Service responsibilities, ingress, access controls, fault isolation and scaling |
| **Engineering decisions** | [Engineering choices and delivery](#engineering-choices-and-delivery) · [Design Patterns](#design-patterns) · [Trade-Off Table](#trade-off-table) | Java and virtual threads, implementation trade-offs, ADRs and development workflow |
| **Verification and operations** | [Verification, operability and future work](#verification-operability-and-future-work) · [Testing](#testing) · [Performance Results](#performance-results) · [Distributed Tracing](#distributed-tracing) | Automated testing, measured performance, observability and explicitly deferred work |

## System purpose and evolution

### Business Context

The fraud engine is designed for a payment or lending platform that needs to make immediate risk decisions on incoming transactions. Its job is to protect the business from fraud, support compliance and audit requirements, and keep customer friction low by approving low-risk traffic quickly while escalating suspicious activity.

The system therefore balances three goals: fast decisioning, a traceable audit trail, and flexible rule configuration. That business need drives the architecture: synchronous REST for immediate checks, Kafka for event-driven processing, PostgreSQL for durable history, Redis for short-lived state, and a rule engine that can evolve without changing the API surface when the existing transaction contract is sufficient.

### Business Requirements

| Requirement | Why it matters |
|---|---|
| Target business profile | The system is intended for transaction-heavy businesses such as payment processors, fintech banks/wallets, lending/BNPL providers, e-commerce marketplaces, remittance platforms, and crypto payment rails. |
| Primary operating teams | Fraud/risk operations, compliance, and platform engineering all rely on the same decision trail and controls. |
| Real-time decisioning | The business needs to approve, flag, or block transactions immediately. |
| Fraud mitigation | Rules must detect risky patterns and lower fraud exposure. |
| Audit trail | Every evaluation must be stored for investigation, reporting, and compliance. |
| Flexible policy changes | Thresholds and rule inputs should be configurable without reworking the entire service. |
| Low-friction UX | Safe transactions should pass quickly so legitimate customers are not delayed. |
| Multiple ingestion paths | The platform must support both synchronous API calls and Kafka-based event processing. |

### Architecture orientation — implemented flows and scope

This design distinguishes **the core fraud-screening system**, **the separate synthetic authorization contract** and **the synthetic ATM payment demonstration**. The historical checkpoints below explain how they evolved; the [current implementation and acceptance](CURRENT-IMPLEMENTATION-STATUS.md) and [acceptance matrix](submission/2026-11-20/11-current-acceptance-matrix.md) govern which behaviours are demonstrated today.

| Path | Implemented system responsibility | Evidence boundary |
| --- | --- | --- |
| Core REST/Kafka fraud screening | Configurable rule evaluation, persisted assessments, transactional outbox and at-least-once Kafka events | Domain-event delivery does not imply exactly-once downstream processing |
| Internal synthetic authorization (Spec 06) | Distinct JSON `0100/0110` request/response and durable replay handling | Internal demonstration; not issuer authorization |
| Synthetic ATM payments (Specs 07–09) | Framed ISO `0200/0210` over a loopback Java listener, authenticated ATM-V1 preflight and separate payment lifecycle/evidence storage | Synthetic issuer response; no live switch, cash dispensing or settlement |
| Reversal and recovery (Spec 09) | Correlated `0420/0430`, signed independent compensation-authority receipts, crash/lost-acknowledgement recovery in isolated disposable fixtures | [TC-09-013](testing/spec09-synthetic-reversal-recovery-walkthrough.md) closed for bounded synthetic scope; TC-09-014 remains open |
| Operator UI and governance | Keycloak-authenticated React/Express BFF, read-only ATM history, maker–checker changes to existing rule configurations, system audit | Additional dynamic rule-instance creation is deferred under Spec 18 |

The main ATM path calls the **existing** Spring Cloud Gateway and fraud service; payment and fraud histories have distinct PostgreSQL ownership and read models. [Illustrated walkthrough](testing/system-walkthrough.md) and [README architecture](../README.md#architecture) show the integrated components. No production AWS environment has been deployed.

### Implementation baseline and design evolution

> [Current implementation and CI evidence](CURRENT-IMPLEMENTATION-STATUS.md) distinguishes merged code, draft-branch implementation, target infrastructure and deferred scope. This design document retains the original core fraud-engine design; the newer authorization and ATM demonstration work **extends** it rather than replacing the existing architecture.

### Implementation evolution — from baseline to integrated ATM demonstration

The following is the **implemented progression**. Earlier development notes in this document are historical design rationale rather than current acceptance; the runtime and tested scopes are identified in the linked acceptance records.

1. **Spec 05 — transactional outbox:** A core fraud evaluation and its pending outbox event commit together; publication to Kafka is at least once, with downstream idempotency required.
2. **Spec 06 — internal synthetic authorization:** Durable `0100/0110` JSON authorization/replay contract separate from ISO financial-message processing. This does not represent a real issuer.
3. **Spec 07 — synthetic ISO framing and message validation:** The Java payment/transaction integration supports the restricted `0200/0210` and `0420/0430` message profiles, including correlation and controlled field validation. It is not a certified Postilion or device-protocol integration.
4. **Spec 08 — headless synthetic ATM client and loopback:** The local runner drives actual framed synthetic requests through a Java listener and authenticated fraud-preflight integration. Simulated dispense states are domain fixtures, not physical ATM actions.
5. **Spec 09 — payment lifecycle and authoritative reversal recovery:** Payment lifecycle and fraud evidence persist in a separate payment-demo PostgreSQL store. Isolated tests cover durable attempts, receipt verification, independent authority reconciliation, JVM crash and lost-acknowledgement replay; `0430/00` correlation is bounded to synthetic fixtures. TC-09-014 remains open.
6. **Specs 11–16 — governance and verification:** React/BFF ATM history, Keycloak maker–checker configuration changes, audits, real Playwright journeys, Prometheus/Grafana/Jaeger observability, Locust HTTP preflight benchmarking and BrowserStack compatibility evidence. See the [testing overview](../README.md#automated-testing-and-test-management).

**Deferred:** creation of additional fraud rule instances, immutable policy revision publication and the proposed production AWS architecture. They are not submitted as completed runtime capabilities.

### Decision boundaries and data flow

**ATM preflight, payment persistence and UI evidence — implemented synthetic path**

![Technology-branded synthetic ISO ATM transaction flow from Java loopback client through Spring gateway and fraud service to payment PostgreSQL and React history](architecture/synthetic-atm-transaction-flow.svg)

[View full-size ATM integration diagram](architecture/synthetic-atm-transaction-flow.svg) · [Local reproduction](../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react)

**Correlated reversal, signed independent authority and recovery — separately verified disposable fixtures**

![Technology-branded independent synthetic reversal and compensation authority boundary showing Java, Spring Boot, PostgreSQL, and React](architecture/spec09-reversal-technology-map.svg)

[View full-size reversal trust-boundary diagram](architecture/spec09-reversal-technology-map.svg) · [Detailed state and replay sequence](testing/spec09-synthetic-reversal-recovery-walkthrough.md)

| Boundary | Message or action | Outcome and ownership |
| --- | --- | --- |
| ATM client → loopback Java listener | Framed synthetic ISO `0200`, validated bitmap and supported fields | Typed payment identity and safe test context; no PAN/PIN/device protocol claim |
| Payment integration → Spring Cloud Gateway → fraud service | Authenticated `POST /api/v2/atm/assessments` | ATM-V1 evaluates mandatory amount, time and country controls; policy unavailable fails closed |
| Payment integration → payment-demo PostgreSQL | Persist lifecycle state and separately correlated fraud evidence | Payment authorization status and fraud rule decisions are **distinct records and authorities** |
| Java listener → ATM client | Synthetic `0210` | Approval or decline represents simulated authorization; never funds movement |
| Read-only payment-history API → Express BFF → React | Authenticated RRN search and payment details | Displays original persisted payment status and fraud evidence |
| Reversal path → independent compensation authority | Correlated `0420`, durable attempt, signed receipt, `0430` | Verified committed synthetic outcome and safe replay in isolated fixtures; no actual settlement or cash movement |

**Important design distinction:** the legacy internal Spec 06 JSON `0100/0110` contract must not be confused with the separate ATM `0200/0210` financial-message profile. A fraud `APPROVED` verdict is not an issuer authorization or evidence of dispense. Reversal `CONFIRMED` means a committed **synthetic** authority effect only.

**Current verification:** The linked [recovery walkthrough](testing/spec09-synthetic-reversal-recovery-walkthrough.md), [acceptance matrix](submission/2026-11-20/11-current-acceptance-matrix.md) and [real browser evidence](testing/playwright-genuine-browser-evidence.md) identify exact tested scopes. The core/ATM transaction flows are implemented; the independent compensation authority remains an isolated test boundary, not a production service. TC-09-013 is closed within its bounded synthetic scope; TC-09-014 is still open.

### System Overview

The application has **two distinct decision paths**. Core REST and Kafka inputs drive configurable weighted fraud screening, PostgreSQL evaluation records and the transactional outbox. The synthetic ATM path adds a loopback Java ISO `0200/0210` payment listener, authenticated ATM-V1 fraud-preflight through Spring Cloud Gateway, and **separately persisted** payment-lifecycle and fraud-evidence records. The React operations UI reads both domains through authenticated BFF/API boundaries. Kafka events and payment ISO responses are not interchangeable contracts.

For ATM-V1, three mandatory controls (`AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST`) are evaluated for the synthetic preflight; this differs from the larger core screening-rule catalogue. Existing configurations may be changed through independent maker–checker approval without redeployment. Creating arbitrary executable rules or additional rule instances is not an implemented capability.

**Local infrastructure:** Spring Cloud Gateway, fraud service, transaction/payment integration, PostgreSQL, Redis, Kafka, Keycloak and React/BFF, with optional monitoring. AWS API Gateway/EKS/RDS/MSK form a **proposed** deployment, not the running local gateway. See [technology architecture](architecture/fraud-rule-engine-technology-architecture.svg).

### Module Responsibilities

| Component | Implemented responsibility |
| --- | --- |
| `fraud-common` | Shared fraud/event contracts and Avro schemas for Kafka-driven core screening |
| `api-gateway` | Spring Cloud Gateway, Redis-backed rate limiting, Resilience4j and authenticated ATM-V1 routing |
| `fraud-service` | Core fraud rules and evaluation persistence, transactional outbox, mandatory ATM-V1 preflight, rule configuration governance and API access |
| `transaction-service` / Java ATM integration | Synthetic ISO framing and payment message contracts, loopback ATM demonstration, internal synthetic authorization interfaces and transaction publication |
| Payment integration and separate payment-demo PostgreSQL | Durable synthetic payment lifecycle, independently associated fraud-evidence records, correlated reversal/recovery fixtures and read-only history API |
| React frontend / Express BFF | Keycloak OIDC sessions, transaction/evaluation views, existing-rule maker–checker operations, audit and payment-history readback |
| Keycloak / Redis / Kafka | Development identity and roles, session/cache/rate limiting and event transport respectively; not sources of authoritative payment settlement |



### Synthetic ATM design — policy, persistence, and recovery

The ATM extension is **not** simply another caller of the core scoring endpoint. It has a separate ISO financial-message boundary, a dedicated policy assessment, durable payment evidence, and a UI read model. The boundaries below explain the implementable responsibilities without implying production device or issuer integration.

#### Authorization and fraud-policy separation

A headless synthetic ATM client sends a framed financial `0200` to a loopback-only Java listener. The payment component validates supported fields and correlation identity, then calls the authenticated `POST /api/v2/atm/assessments` fraud-preflight route via **Spring Cloud Gateway**. ATM-V1 requires `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, and `COUNTRY_BLOCKLIST`. Missing, disabled, or unavailable mandatory assessment controls are not silently treated as approval.

The returned fraud-policy verdict informs the **simulated** authorization path; the ISO `0210` response is a financial-message response in the demonstration, not the internal JSON Spec 06 `0110` contract or a real issuer decision. Parameter changes to existing rules can take effect after independent maker–checker approval without application redeployment. New rule-instance creation and immutable policy publication remain deferred.

#### Durable evidence and authenticated readback

The core fraud engine persists evaluations and outbox records in its own PostgreSQL domain. The Java payment integration independently persists the **synthetic payment lifecycle** and correlated **ATM fraud-evidence record** in a separate payment-demo database. This allows the React ATM Transactions view to show payment status and issuer-response information separately from policy verdict, correlation ID and individual rule outcomes.

An authenticated read-only payment history API passes through the Express BFF to the React application. RRN/STAN, payment ID and evidence correlation are distinct identifiers and must not be interchanged or inferred from the issuer response code. See [the live payment-history journey](../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react) and [persisted evidence acceptance](submission/2026-11-20/06-atm-fraud-evaluation-traceability-acceptance.md).

#### Reversal, independent authority and replay boundaries

The reversal fixture correlates ISO `0420/0430` to the original transaction, maintains a durable reversal-attempt identity, and uses a separately authenticated **synthetic compensation authority** with signed Ed25519 receipt verification. Reconciliation is bounded to disposable authority/payment processes and stores. The implemented tests cover selected JVM-crash and lost-acknowledgement paths, safe replay and original fraud-evidence preservation; they do not establish real cash movement or settlement.

The [recovery architecture and reproducibility guide](testing/spec09-synthetic-reversal-recovery-walkthrough.md) describes exact tested windows and open cases. A confirmed fixture outcome is never evidence of actual external financial posting; **TC-09-014 remains open**.

#### Local and proposed deployment boundaries

The running demonstration uses Docker Compose, Spring Cloud Gateway, the fraud service, Keycloak, Kafka, Redis and React/BFF; the payment-demo database, payment history API and headless Java listener are separate opt-in components. The [AWS production reference](architecture/aws-production-reference.md) is a **proposed topology only** and has not been deployed. The local loopback ATM port must not be exposed as a public payment endpoint.


---

## End-to-end application and payment flows

### Fraud Rule Engine Design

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
| `COUNTRY_BLOCKLIST` | 80 | Stateless | Country in blocked jurisdiction list (default: NG, KP, IR) |

Rules are injected as `List<FraudRule>` Spring beans. Adding a new rule requires implementing the `FraudRule` interface and annotating the class `@Component` — no changes to `FraudRuleEngine`.

### Rule Configuration

Rule weights and threshold parameters are stored in the `rule_config` and `rule_config_parameters` tables and loaded at runtime — no redeployment is required to change detection behaviour. `RuleConfigSeeder` populates defaults on first startup. Each rule reads its effective weight and parameters from `RuleConfigService` at evaluate time, falling back to `@Value` application properties if no DB entry exists.

| Configurable field | Description | Example |
|---|---|---|
| `weight` | Score contribution when the rule triggers (0–100) | Lower `COUNTRY_BLOCKLIST` weight from 80 to 60 during a suspected false-positive wave |
| `enabled` | On/off toggle without a code change | Disable `TIME_OF_DAY` for public holidays |
| `parameters` | Rule-specific thresholds (key/value map) | Raise `AMOUNT_THRESHOLD.threshold` from 50000 to 75000 for year-end retail season |

`RuleConfigService` caches the full config map in Redis (5 min TTL, key `rule-configs::all`) so rule evaluation never blocks on a DB read. The cache is evicted atomically on any `PUT /api/v1/rules/{ruleName}/config` call, ensuring the next evaluation picks up the updated values within one cache TTL.

`FraudRuleEngine` filters disabled rules before dispatching virtual-thread subtasks — a disabled rule produces no `RuleResult` and contributes nothing to the total score.

---

### Event-Driven Design

### Past-Tense Naming

Events represent facts that have already occurred:
- `TransactionReceived` — a transaction was received by the upstream payment system
- `FraudEvaluationCompleted` — a fraud evaluation finished

Noun-based names (`TransactionEvent`) are avoided because they are ambiguous — they don't communicate whether the event is a command, a query result, or a domain fact.

### Kafka Configuration

- **KRaft mode** — no Zookeeper. Single combined broker+controller node in both Docker Compose and Kubernetes; scales to a multi-node cluster in production with no config changes other than `KAFKA_CONTROLLER_QUORUM_VOTERS`.
- **Kubernetes StatefulSet** (`k8s/kafka.yaml`) uses `apache/kafka:latest` (official ASF image). The Bitnami Kafka image is no longer freely available — Bitnami Secure Images require a paid subscription (gated since August 2025). SCRAM-SHA-512 credentials are bootstrapped in the init container via `kafka-storage.sh --add-scram` before the broker starts, so no PLAINTEXT listener is needed.
- **Producer**: `acks=all`, `retries=3`, `enable.idempotence=true` — strongest durability guarantee; producer-side deduplication prevents retry-induced duplicates.
- **Consumer**: DLT (Dead Letter Topic) with 3 retries + 1s fixed backoff for transient failures. `DeserializationException` and `IllegalArgumentException` bypass retries entirely and go straight to `transaction.received.DLT`, preventing a poison pill from stalling the partition.
- **DLT consumer** (`DltConsumer`): a separate `@KafkaListener` on `transaction.received.DLT` using a `ByteArrayDeserializer` consumer factory so it can receive any payload — including messages that failed deserialization in the first place. Extracts `kafka_dlt-original-topic`, `kafka_dlt-exception-fqcn`, and `kafka_dlt-exception-message` headers and logs a structured ERROR for alerting.
- **Idempotent consumer**: duplicate `TransactionReceived` events (Kafka at-least-once delivery) are detected at the service layer via `existsByTransactionId` and silently acknowledged without re-processing.

### Ordering, Out-of-Order Delivery, and Eventual Consistency

**Partition ordering guarantee.** Kafka guarantees ordering within a partition, not across partitions. `transaction-service` publishes `TransactionReceived` events with `transactionId` as the message key; Kafka routes all events for the same key to the same partition, so events for a single transaction are always consumed in publish order.

**Out-of-order delivery between partitions.** If two transactions for the same customer land on different partitions, the consumer may process the higher-amount transaction before the lower-amount one. The fraud engine is stateless per-evaluation — each transaction is scored independently — so cross-partition reordering does not affect correctness. Rules that require time-windowed state (velocity check, duplicate detection) read from Redis at evaluation time, not from the event stream, so their correctness depends on Redis consistency, not Kafka ordering.

**At-least-once delivery and redelivery.** Spring Kafka commits offsets only after successful processing. A pod crash between processing and offset commit causes the event to be redelivered. The idempotency check (`existsByTransactionId` with a `UNIQUE` constraint) ensures redelivered events are discarded rather than producing a duplicate evaluation record.

**Eventual consistency between REST and Kafka paths.** A transaction submitted via REST is evaluated and persisted synchronously — the response carries the decision. A transaction ingested via Kafka is evaluated asynchronously; there is a window (typically < 200 ms on a healthy consumer) between the event being published and the evaluation appearing in the REST read path. Callers that need the fraud decision immediately must use the synchronous REST endpoint. The Kafka path is for post-processing, audit, and cross-system propagation where eventual consistency is acceptable.

**DLT and the consistency boundary.** A message that exhausts retries and lands on the DLT is never evaluated. The transaction is not persisted. The operations team must decide whether to replay the DLT event or treat it as a missed evaluation — there is no automatic recovery. This is a deliberate design choice: silent fallback evaluation (e.g., auto-approve a failed event) would create a fraud vector.

---

### Event Schema Contract

### Why Avro and Schema Registry

Both Kafka events — `TransactionReceived` and `FraudEvaluationCompleted` — are encoded as **Apache Avro** with schemas registered in **Confluent Schema Registry** (port 8081).

1. **Schema-first discipline** — the `.avsc` files in `fraud-common/src/main/avro/` are the authoritative contract. Both services compile against the generated classes; you cannot publish a field that does not exist in the schema.
2. **Wire efficiency** — Avro binary is roughly 3–10× smaller than equivalent JSON for a typical financial transaction payload.
3. **Schema evolution enforcement** — Schema Registry rejects registrations that break the declared compatibility mode. A downstream consumer is protected from unexpected payload changes even if the upstream team does not coordinate.

### Schema Registry Wire Format

```
[ 0x00 ][ 4-byte schema ID ][ Avro binary payload ]
```

### Registered Schemas

#### `TransactionReceived` — `transaction.received`

| Field | Avro type | Java type | Notes |
|---|---|---|---|
| `transactionId` | `string` | `String` | UUID |
| `externalRef` | `string` | `String` | Upstream reference |
| `customerId` | `string` | `String` | |
| `accountId` | `string` | `String` | |
| `merchantId` | `string` | `String` | |
| `merchantCategory` | `string` | `String` | ISO MCC |
| `amount` | `string` | `String` | Decimal string — preserves precision |
| `currency` | `string` | `String` | ISO 4217 |
| `countryCode` | `string` | `String` | ISO 3166-1 alpha-2 |
| `ipAddress` | `["null","string"]` | `String` (nullable) | Optional |
| `occurredAt` | `long` / `timestamp-millis` | `Instant` | Epoch milliseconds |

#### `FraudEvaluationCompleted` — `fraud.evaluation.completed`

| Field | Avro type | Java type | Notes |
|---|---|---|---|
| `evaluationId` | `string` | `String` | UUID |
| `transactionId` | `string` | `String` | Correlates to `TransactionReceived` |
| `customerId` | `string` | `String` | |
| `decision` | `string` | `String` | `APPROVED`, `FLAGGED`, or `BLOCKED` |
| `riskScore` | `int` | `int` | Composite weighted score |
| `evaluatedAt` | `long` / `timestamp-millis` | `Instant` | |

### Schema Evolution Contract

Both schemas are registered with **BACKWARD** compatibility.

| Change | BACKWARD compatible? |
|---|---|
| Add optional field with `default` | ✅ |
| Remove a field | ✅ |
| Add required field (no `default`) | ❌ |
| Rename a field | ❌ |
| Change field type | ❌ |

### Amount as a Decimal String

`amount` is typed as `string` rather than Avro `bytes` + a custom decimal logical type. Avro's built-in `decimal` type requires all consumers to understand the precision/scale metadata — a mismatch silently produces wrong values. `string` round-trips through `new BigDecimal(event.getAmount())` without precision loss.

### Checking Registered Schemas

```bash
curl -s http://localhost:8081/subjects | jq
curl -s http://localhost:8081/subjects/transaction.received-value/versions/latest | jq .schema | python3 -m json.tool
```

---

### ORM and Schema Management

Schema management uses **Hibernate DDL** rather than a migration tool (Flyway). Entity definitions in Java (`@Column`, `@Index`, `@Table`) are the single source of truth for schema structure — there is no risk of a migration/entity mismatch because the entity model and the schema are the same artifact.

### `ddl-auto` by environment

| Environment | Value | Behaviour |
|---|---|---|
| Production (K8s) | `validate` (default) | Hibernate verifies the DB schema matches the JPA model; fails fast on any mismatch. The schema is never modified on startup. |
| Local development (Docker Compose) | `update` (via `DDL_AUTO=update` env var) | Hibernate adds missing columns and tables automatically, allowing schema evolution without a manual step. |

`validate` is the correct production setting: it surfaces schema mismatches immediately at startup rather than allowing the service to run against an incorrect schema, and it prevents concurrent pod startups from racing to modify a shared database.

### Applying schema changes in production

When an entity field is added, the entity change is the change — no SQL is written separately. To apply it in production:

1. Add the `@Column` annotation to the entity. Development (`update` mode) confirms the change works.
2. Before the production deployment, run a short-lived K8s `Job` using the same service image with `DDL_AUTO=update`. The job applies the schema change via Hibernate and exits.
3. Deploy the main pods. `validate` mode confirms the schema is now correct and the service starts cleanly.

This keeps the entity model as the authoritative schema definition while maintaining the production discipline of explicit, observable schema changes before traffic-serving pods start.

### Audit trail immutability

`FraudEvaluationEntity` is annotated with Hibernate's `@Immutable`. This instructs Hibernate to never issue `UPDATE` statements for this entity — fraud evaluations are an append-only audit record. Any attempt to dirty and flush an existing evaluation at runtime will throw rather than silently mutate a compliance record. The API exposes no `PUT`, `PATCH`, or `DELETE` endpoints on evaluation resources; the annotation is a defence-in-depth guard against accidental writes from within the service layer.

---

## Service boundaries and platform architecture

### Layering (Separation of Concerns)

The system has five distinct layers from outermost to innermost:

```
AWS ALB            →  TLS termination (ACM), WAF rate limiting, DDoS protection (Shield Standard)
api-gateway        →  Per-key rate limiting, circuit breaking, correlation ID, key presence
api/controller     →  HTTP routing, Bean Validation, RBAC, response mapping. Zero business logic.
domain/service     →  All business logic. Orchestrates engine, persistence, event publishing.
engine/            →  Rule evaluation only. No persistence, no HTTP concerns.
kafka/             →  Event translation only. Delegates to service layer.
persistence/       →  All DB interaction. No business logic outside repositories.
```

Violations of this contract (e.g., a controller calling a repository directly, business logic in a controller instead of the service layer, database logic in the service layer instead of the repository, or fraud-service implementing gateway concerns) are treated as architectural defects.

---

### API Gateway

### Why a Gateway

A gateway centralises cross-cutting concerns that do not belong in individual services. Without a gateway these concerns are either duplicated in every service, handled inconsistently, or omitted altogether:

- **Correlation IDs** — generating a `X-Correlation-ID` in fraud-service alone means API clients never see it. Generating it at the gateway means every request, even those rejected before reaching any service, carries a traceable ID.
- **Rate limiting** — NGINX can rate-limit by IP, but a single corporate network may send thousands of legitimate requests from one IP. API-key-level limiting at the gateway gives each registered client its own independent token bucket regardless of source IP.
- **Circuit breaking** — failing fast at the gateway when fraud-service is unhealthy frees the connection pool from accumulating waiting threads. The client receives a structured 503 instead of a timeout.
- **Single ingress control point** — NetworkPolicy narrows fraud-service to accept traffic only from gateway pods, so any future change to auth, logging, or rate limiting happens in one place.

### Gateway vs Direct ALB

| Concern | AWS ALB only | + Spring Cloud Gateway |
|---|---|---|
| TLS termination | ✅ (ACM) | ✅ (handled by ALB) |
| IP-level rate limiting | ✅ (AWS WAF) | ✅ (AWS WAF first line of defence) |
| Per-API-key rate limiting | ❌ | ✅ (Redis token bucket per key) |
| Correlation ID propagation | ❌ | ✅ (`CorrelationIdFilter`) |
| Programmatic circuit breaking | ❌ | ✅ (Resilience4j reactive breaker) |
| Retry with backoff | ❌ | ✅ (GET-only, exponential) |
| Structured 503 fallback | ❌ | ✅ (`FallbackController`) |
| API key presence enforcement | ❌ | ✅ (`ApiKeyPresenceFilter`) |
| Future service routing | ❌ | ✅ (add a route entry) |

The ALB handles network-level concerns (TLS termination, WAF rate limiting, DDoS protection). The gateway handles application-level concerns (key presence, per-key limiting, circuit breaking). Neither duplicates the other's job.

### Cross-Cutting Filters

Two global filters run on every request in order:

1. **`CorrelationIdFilter`** (highest precedence) — reads `X-Correlation-ID` from the incoming request; generates a UUID if absent. Injects the ID into the downstream request headers and echoes it back on the response. This ensures every request is traceable end-to-end: gateway logs, fraud-service logs, and Jaeger spans all carry the same correlation ID.

2. **`ApiKeyPresenceFilter`** (second) — checks that `X-API-Key` is present on all `/api/**` requests. Returns a structured JSON `401` before the request consumes any rate-limit budget, route slot, or fraud-service capacity. The actual key validation and role enforcement remain in fraud-service, maintaining defense in depth.

### Rate Limiting Strategy

Rate limiting is applied at two layers with different granularities:

| Layer | Scope | Limit | Backing |
|---|---|---|---|
| AWS ALB / WAF | Per client IP | Configurable WAF rate-based rule | AWS WAF managed rules |
| api-gateway `RequestRateLimiter` | Per `X-API-Key` | 200 rps (burst 500) | Redis token bucket |

The API-key bucket uses the full `X-API-Key` header value as the Redis key. When no key is present (requests that somehow pass the presence filter), `X-Forwarded-For` is used so even unauthenticated probes are throttled.

Using the API key as the bucket key means:
- A noisy `payment-gateway` SYSTEM integration cannot exhaust capacity for `fraud-operations` FRAUD_ANALYST users.
- Rate-limit counters persist in Redis across gateway pod restarts and scaling events.
- The bucket is visible per client in Redis for operations monitoring.

### Circuit Breaking

A Resilience4j reactive circuit breaker wraps the fraud-service route:

| Condition | Value |
|---|---|
| Sliding window | 10 requests |
| Open threshold | 50% failure rate |
| Open → half-open after | 10 seconds |
| Half-open test calls | 3 |
| Slow call threshold | 2 seconds |

When the circuit opens, requests are forwarded to `/fallback` which returns:

```json
{
  "error": "SERVICE_UNAVAILABLE",
  "message": "The fraud service is temporarily unavailable. Please retry shortly."
}
```

GET requests are additionally retried up to 2 times with exponential backoff (50ms → 100ms → 500ms cap). POST is never retried because fraud evaluations are not idempotent.

---

### Load Balancing

Load balancing operates at two distinct layers in the architecture, each serving a different scope.

### AWS ALB to api-gateway

The AWS Application Load Balancer is the public entry point. The ALB is provisioned by the AWS Load Balancer Controller via the `Ingress` resource annotations in `k8s/ingress.yaml`.

| Property | Value | Rationale |
|---|---|---|
| Target type | `ip` | Routes directly to api-gateway pod IPs via VPC CNI, bypassing kube-proxy NodePorts. Enables per-pod health checking and faster deregistration during rolling deploys. |
| Health check path | `/actuator/health/readiness` | Traffic is only routed to pods that have passed the Spring Boot readiness probe — pods still initialising are excluded. |
| TLS | ACM-managed certificate | ACM handles issuance and automated renewal. No TLS secret exists in Kubernetes. |
| Rate limiting | AWS WAF v2 rate-based rules + managed rule groups | IP-level rate limiting and protection (AWSManagedRulesCommonRuleSet, AWSManagedRulesKnownBadInputsRuleSet) at the edge before traffic reaches application pods. |
| DDoS protection | Shield Standard | Included automatically with all ALBs; no additional configuration required. |
| Deregistration delay | 30 seconds | Allows in-flight requests to drain when a pod is deregistered during a rolling deploy or HPA scale-down. |

### api-gateway to fraud-service

The api-gateway communicates with fraud-service via a Kubernetes `ClusterIP` service (`fraud-service.fraud-engine.svc.cluster.local:8080`). kube-proxy (running in IPVS mode on EKS) intercepts connections to the ClusterIP virtual IP and load-balances them across available fraud-service pod IPs using round-robin.

| Property | Value |
|---|---|
| Traffic gating | Readiness probe (`/actuator/health/readiness`) — kube-proxy only routes to pods with a passing readiness check |
| Horizontal scaling | HPA scales fraud-service between 2 and 10 replicas based on CPU (70%) and memory (80%) utilisation |
| Availability during disruptions | `PodDisruptionBudget` (`minAvailable: 1`) ensures at least one pod is live during voluntary disruptions |
| Zone spread | `topologySpreadConstraints` distributes pods across availability zones for fault isolation |

### Why Spring Cloud LoadBalancer was not added

Spring Cloud LoadBalancer was considered and deliberately not added. The api-gateway's fraud-service route uses the `fraud-service` ClusterIP service name, and kube-proxy already handles L4 load balancing across the pod replicas at the kernel level (IPVS).

Adding Spring Cloud LoadBalancer would require resolving individual pod IPs and maintaining a health-check loop in the gateway process. This duplicates what kube-proxy already does more efficiently in kernel space, adds application-layer complexity, and introduces a failure mode — the Spring Cloud LoadBalancer health-check state diverging from the actual pod readiness state tracked by kube-proxy. The gateway is a thin reactive proxy; application-layer service discovery is not its responsibility.

---

### Security

### API Key Authentication

API keys are stored as **BCrypt hashes** in the `api_keys` table — the plain-text key is never persisted. `ApiKeyValidator` reads the raw key from the `X-API-Key` header, queries the repository, and verifies the submitted key against the stored hash via `BCryptPasswordEncoder.matches()`.

Keys are seeded at startup by `ApiKeyDataSeeder` (an `ApplicationRunner`) which reads key material from environment variables. A key is only written if the environment variable is set and the client name does not already exist — the seeder is fully idempotent. In Kubernetes, environment variables are populated by the External Secrets Operator from Vault, so no key material ever appears in source code or deployment manifests.

### Role-Based Access Control

Five roles map to real banking stakeholders. `@EnableMethodSecurity` activates method-level enforcement; `@PreAuthorize` on each controller method enforces the minimum required role:

| Role | Permitted operations |
|---|---|
| `ADMIN` | All endpoints |
| `RISK_MANAGER` | All endpoints including `/stats` |
| `FRAUD_ANALYST` | `POST /assess`, read evaluations and rules |
| `AUDITOR` | Read-only evaluation access |
| `SYSTEM` | `POST /assess` only |

The role is stored in `ApiKeyEntity.role` and carried through the security chain as a `SimpleGrantedAuthority("ROLE_<role>")`. `ValidatedApiKey` is a dedicated record type that carries the client name, role, and optional customer scope out of the security layer — the full entity is never exposed to controllers.

### Customer Scope Enforcement

API keys can optionally be restricted to a set of permitted customer IDs. This is modelled as a `Set<String> allowedCustomerIds` field on `ApiKeyEntity`, stored in the join table `api_key_customer_scope`. The semantics are:

| `allowedCustomerIds` | Roles | Behaviour |
|---|---|---|
| `null` / empty | `ADMIN`, `RISK_MANAGER` | Unrestricted — all customer evaluations are accessible |
| Non-empty set | `FRAUD_ANALYST`, `AUDITOR`, `SYSTEM` | Restricted — only evaluations whose `customerId` is in the set are accessible |

Enforcement happens in `FraudEvaluationQueryService`, not the controller or repository. The service receives the scope from `@AuthenticationPrincipal ValidatedApiKey`, checks it before issuing any query, and throws `CustomerScopeViolationException` when a request targets a customer ID outside the permitted set. `GlobalExceptionHandler` maps this to a structured 403 response.

Two scoped JPQL queries back the restricted read paths:
- `findAllInScope(Set<String> allowedCustomerIds, Pageable)` — returns all evaluations whose `customerId` is in the permitted set.
- `findByDecisionInScope(String decision, Set<String> allowedCustomerIds, Pageable)` — adds a decision filter on top of the scope constraint.

When a scoped client supplies a `customerId` filter that is itself within their scope, the existing `findByCustomerId` / `findByCustomerIdAndDecision` queries are reused — the service validates scope first, then delegates. This avoids redundant `IN`-clause overhead when the scope has already been confirmed.

### Request Validation

Jakarta Bean Validation annotations on `TransactionAssessmentRequest` enforce data integrity at the API boundary before any business logic runs:

| Field | Constraints |
|---|---|
| `transactionId`, `externalRef`, `customerId`, `accountId`, `merchantId` | `@NotBlank`, `@Size(max=64)` |
| `merchantCategory` | `@NotBlank`, `@Pattern` — 4-digit ISO 18245 MCC code |
| `amount` | `@NotNull`, `@DecimalMin("0.01")`, `@DecimalMax("99999999.99")`, `@Digits(integer=8, fraction=2)` |
| `currency` | `@NotBlank`, `@Pattern` — 3-letter ISO 4217 uppercase |
| `countryCode` | `@NotBlank`, `@Pattern` — 2-letter ISO 3166-1 alpha-2 uppercase |
| `ipAddress` | `@ValidIpAddress` — custom constraint; accepts IPv4, compressed IPv6, or `null` |
| `occurredAt` | `@NotNull`, `@PastOrPresent` — rejects future timestamps |

`@Validated` on the controller class activates constraint processing. `GlobalExceptionHandler` maps `ConstraintViolationException` to a structured 400 response with field-level error details.

### Defense in Depth

Security is enforced at multiple layers independently:

| Layer | Enforcement |
|---|---|
| AWS ALB | TLS termination (ACM); AWS WAF rate limiting and managed rule groups; Shield Standard DDoS protection |
| api-gateway | API key presence (structured 401 if absent); per-key rate limiting |
| fraud-service (filter) | API key validation against BCrypt hash |
| fraud-service (controller) | Role-based access via `@PreAuthorize` |
| fraud-service (validation) | Bean Validation on all request fields |

No single layer failure bypasses all others. fraud-service's NetworkPolicy additionally rejects traffic that does not originate from api-gateway pods, so direct access is impossible even within the cluster.

---

### Resilience

### Redis Circuit Breaker (fraud-service)

All three Redis operations — velocity recording, duplicate fingerprint check, and geographic location update — are routed through `RedisCircuitBreakerFacade`, which wraps every call in a Resilience4j `CircuitBreaker("redis")`.

| Operation | Safe default on open circuit |
|---|---|
| `velocityRecord` | Returns `null` (treated as count 0) — velocity rule does not trigger |
| `isDuplicate` | Returns `false` — duplicate detection does not trigger |
| `getAndSetLocation` | Returns `null` (treated as "no prior location") — geo anomaly does not trigger |

A Redis outage degrades gracefully: stateless rules continue, stateful rules become permissive. No evaluation fails with a 500 error because of Redis unavailability.

#### Redis cache key lifecycle

| Key prefix | TTL | Purpose |
|---|---|---|
| `velocity:<accountId>` | 120 s (2× velocity window) | ZSet sliding window; entries outside the window are pruned on each write |
| `dup:<fingerprint>` | 300 s (= duplicate window) | Fingerprint presence flag; expires when the detection window closes |
| `geo:<accountId>` | 30 days | Last known country; long TTL preserves baseline across restarts and quiet periods |
| `rule-configs::all` | 5 min | Spring Cache entry; lazily repopulated on first evaluation after expiry |

TTLs are calibrated to each rule's detection window — retaining state beyond it serves no fraud-detection purpose and wastes memory. `geo:*` carries a 30-day TTL because geographic baseline is a slow-changing attribute; expiring it on every restart would produce false positives for legitimate multi-country cardholders.

**Duplicate detection scope.** `DuplicateDetectionRule` fingerprints transactions as `(accountId, merchantId, amount)`. This targets card-present replay attacks where a stolen card replicates an exact prior transaction. It does not flag split transactions (same merchant, different amount) or high-frequency spend — both handled by `VelocityRule`. The boundary is intentional: duplicate detection stops exact replays; velocity detection stops rapid fraud regardless of amount variation.

### Gateway Circuit Breaker (api-gateway)

The Resilience4j reactive circuit breaker on the fraud-service route opens after 50% failures in a 10-request sliding window. While open, clients receive a structured 503 from `FallbackController` rather than waiting for a connection timeout. The circuit transitions to half-open automatically after 10 seconds and re-closes if 3 consecutive test calls succeed.

---

### Scalability

- All collection endpoints are paginated — `Page<T>` responses, no unbounded queries.
- Stateful fraud rules (`VelocityRule`, `DuplicateDetectionRule`, `GeographicAnomalyRule`) use Redis, not in-process state. The service scales horizontally without breaking rule correctness.
- Kubernetes HPA scales fraud-service between 2 and 10 replicas based on CPU (70%) and memory (80%) utilisation, with a 120s scaleUp stabilisation window and a 1-pod/60s rate limit.
- api-gateway is also deployed with 2 replicas and `topologySpreadConstraints`. It is stateless (Redis-backed rate limits) and can scale independently of fraud-service.
- `PodDisruptionBudget` (`minAvailable: 1`) ensures at least one fraud-service pod is live during voluntary disruptions (node drain, rolling deploy, HPA scale-down).
- Separate `FraudEvaluationAnalyticsRepository` (ISP) isolates aggregate analytics queries from CRUD operations — analytics queries can be routed to a read replica without changing the CRUD repository.
- The gateway's route table is the single extension point for adding new services. When `transaction-service` gains a REST API, one route entry in `api-gateway/src/main/resources/application.yml` is all that changes — the ALB, NetworkPolicy, and fraud-service are unaffected.

---

## Engineering choices and delivery

### Why Java Fits This System

Java fits this architecture because the service is enterprise-oriented, stateful, and integration-heavy. The architecture depends on a typed domain model, concurrent rule evaluation, durable persistence, messaging, and operational controls; Java gives us a stable way to express all of those concerns in one codebase.

### Clear domain model

The architecture maps cleanly to the code:

- `Transaction` captures the inbound business event.
- `FraudRule` and `FraudRuleEngine` model the decision process.
- `RuleResult` records each rule's outcome.
- `FraudEvaluation` persists the full decision trail.
- `FraudDecision` expresses the final outcome as a sealed type.

That structure keeps the API, rule engine, and persistence model aligned, and it makes the business meaning of each object obvious to the team.

### Predictable runtime behavior

Java's runtime model fits the service's mix of REST, Kafka, Redis, and PostgreSQL. Spring Boot provides a consistent request lifecycle, virtual threads keep the concurrent rule evaluation readable without callback-heavy code, and the service boundaries stay explicit through transactions and repositories. That makes the system easier to reason about under load and easier to support when a rule or integration fails.

### Proven ecosystem for this exact stack

The architecture is built from mature Java libraries that already solve the production concerns this service has:

| Concern | Java library | Why it matters |
|---|---|---|
| HTTP and lifecycle | Spring Boot | Production-ready web runtime and configuration model |
| Persistence | Spring Data JPA / Hibernate | ORM mapping, repository abstraction, lazy loading, validation |
| Messaging | Spring Kafka | Typed producers/consumers and observability integration |
| Resilience | Resilience4j | Circuit breaking around Redis dependencies |
| Metrics and tracing | Micrometer + OpenTelemetry bridge | Operational visibility across the full request path |
| API contract | SpringDoc OpenAPI | Published contract for review and testing |

This is why Java is a fit for the architecture: it provides a clear domain model, predictable runtime behavior, and a large ecosystem of proven libraries for the exact infrastructure this service uses.

```
┌──────────────────────────────────────────────────────────────────────────────┐
│                          fraud-rule-engine                                   │
│                                                                              │
│  ┌──────────────────┐    transaction.received    ┌──────────────────────┐   │
│  │  transaction-    │───────────────────────────▶│  Kafka Consumer      │   │
│  │  service         │                            │  (fraud-service)     │   │
│  │  (event source)  │                            └──────────┬───────────┘   │
│  └──────────────────┘                                       │               │
│                                                             ▼               │
│  ┌──────────────────┐    POST /api/v1/            ┌──────────────────────┐  │
│  │  REST Client     │──▶ AWS ALB ──▶              │  api-gateway         │  │
│  └──────────────────┘    (TLS, WAF)               │  (rate limit,        │  │
│                                                   │   circuit breaker,   │  │
│                                                   │   correlation ID)    │  │
│                                                   └──────────┬───────────┘  │
│                                                              │              │
│                                                             ▼               │
│                                                   ┌──────────────────────┐  │
│                                                   │  fraud-service       │  │
│                                                   │  REST API + engine   │  │
│                                                   └──────────┬───────────┘  │
│                                                              │              │
│                                                   ┌──────────┼──────────┐  │
│                                                   ▼          ▼          ▼  │
│                                             ┌──────────┐ ┌───────┐ ┌──────┐│
│                                             │ Amazon   │ │ Redis │ │Kafka ││
│                                             │ RDS      │ │(state,│ │event ││
│                                             │(audit   │ │rate   │ │out)  ││
│                                             │ trail)  │ │limit) │ └──────┘│
│                                             └──────────┘ └───────┘         │
└──────────────────────────────────────────────────────────────────────────────┘
```

---

### Virtual Threads

`spring.threads.virtual.enabled=true` applies virtual threads to all Tomcat request threads. The Kafka listener container factory is additionally configured with a `SimpleAsyncTaskExecutor` with `setVirtualThreads(true)`, ensuring Kafka consumer threads are also virtual.

`FraudRuleEngine` submits each rule to a `newVirtualThreadPerTaskExecutor()` — each rule runs as a virtual thread. Because virtual threads are cheap to create, concurrent rule evaluation adds no meaningful overhead even at high throughput.

The api-gateway is Spring WebFlux (reactive Netty), so it does not use virtual threads — its concurrency model is non-blocking I/O. This is the correct model for a proxy: it never blocks on business logic.

---

### Design Patterns

Three GoF patterns were introduced to address specific structural problems in the codebase, not for pattern coverage.

### Template Method — AbstractFraudRule

**Problem.** Each of the nine rule classes had an identical prologue: call `ruleConfigService.getWeight(name())`, decide, then construct a `RuleResult` with the same four-argument signature. The duplication was ~30 lines scattered across nine files — a single refactor to `RuleResult`'s signature would require touching all nine.

**Solution.** `AbstractFraudRule` implements the `FraudRule` interface. Its `evaluate()` method is marked `final` and acts as the template: it fetches the weight, calls `doEvaluate(transaction, weight)`, and returns the result. Each concrete rule implements only `doEvaluate()` and uses the inherited `result(triggered, weight, triggeredReason, clearedReason)` helper. `maxScore()` also moves to the base class (delegates to `getWeight()`).

**Why Template Method and not Strategy.** Strategy would move the varying part (rule logic) into a separate object, leaving the host unchanged. Here the host *is* the rule — the varying logic belongs inside the same class. Template Method keeps it that way while eliminating the boilerplate from all nine subclasses.

**`GeographicAnomalyRule` exception.** This rule has an early-return guard (`"No prior location — establishing baseline"`) that must fire before `doEvaluate()` receives a weight. The guard is a domain constraint, not boilerplate, so the rule retains it as the first line of `doEvaluate()`.

---

### Specification — FraudEvaluationSpecifications

**Problem.** `FraudEvaluationQueryService.findAll()` contained an 8-branch if/else tree routing each filter combination to a different named repository method (`findByDecision`, `findByCustomerId`, `findByCustomerIdAndDecision`, `findAllInScope`, `findByDecisionInScope`, …). Adding a third filter would require four new repository methods and four new branches.

**Solution.** `FraudEvaluationRepository` now extends `JpaSpecificationExecutor<FraudEvaluationEntity>`. `FraudEvaluationSpecifications` holds three static factory methods (`hasDecision`, `hasCustomerId`, `customerInScope`). `findAll()` builds a composed spec by chaining `.and()` — the repository call is always a single `findAll(spec, pageable)`. Adding a new filter is one static method and one line in `findAll()`.

**N+1 prevention.** The `findAll(Specification, Pageable)` override on the repository carries `@EntityGraph(attributePaths = {"ruleResults"})`. Without this, paging would produce N additional SELECT queries for `ruleResults` — one per returned entity. The `@EntityGraph` on the Specification overload is the only effective place to attach it, because the named-query methods had individual `@Query` annotations that are now gone.

**Why not QueryDSL.** QueryDSL provides similar composition but requires an annotation-processor-generated `Q`-class at build time. Specification is part of Spring Data's core API, does not require extra build tooling, and is sufficient for three composable predicates.

---

### Null Object — RedisCircuitBreakerFacade

**Problem.** `GeographicAnomalyRule`, `VelocityRule`, and `DuplicateDetectionRule` all needed to handle Redis unavailability. The alternative was a try/catch in each rule, or a nullable return threaded through the rule engine — both spread error-handling across unrelated classes.

**Solution.** `RedisCircuitBreakerFacade` wraps every Redis call in Resilience4j's circuit breaker and catches any exception at the facade boundary. The three method return types define a safe neutral value:

| Method | Neutral value | Caller behaviour |
|---|---|---|
| `velocityRecord()` | `null` | treated as count = 0, no flag |
| `isDuplicate()` | `false` | treated as not a duplicate, no block |
| `getAndSetLocation()` | `null` | treated as no prior location, baseline |

Callers — `VelocityRule`, `DuplicateDetectionRule`, `GeographicAnomalyRule` — each have existing null/zero guards that handle the degraded case without knowing Redis is absent. The `RedisCircuitBreakerFacade` class-level Javadoc names the pattern explicitly so future maintainers understand this is an intentional design choice, not missing error handling.

**Why Null Object and not Optional.** `Optional<Long>` and `Optional<String>` would surface the absence to every caller and require `.orElse(0L)`/`.orElse(null)` at each call site. The Null Object encapsulates the neutral default inside the facade — the rules stay clean and the degradation policy is in one place.

---

### Builder — FraudEvaluationEntity

**Problem.** `FraudEvaluationEntity` had both `@Setter` and `@Immutable`. `@Immutable` tells Hibernate never to issue an `UPDATE` for this table — it is an append-only audit record. `@Setter` told every reader the entity is mutable, and generated setters that would silently do nothing (Hibernate ignores dirty-checking on immutable entities). The combination was contradictory.

**Why not a positional constructor.** The entity has eleven fields, several of the same type (`transactionId`, `externalRef`, `customerId`, `accountId`, `merchantId`, `currency`, `decision` are all `String`). With a positional constructor, swapping any two adjacent same-type arguments compiles cleanly. The bug would surface only at runtime, and only if the swapped fields are actually observed.

**Solution.** `@Builder` with `@NoArgsConstructor(access = PROTECTED)` (for JPA) and `@AllArgsConstructor(access = PRIVATE)` (for the builder). Every construction site now uses named field assignment — passing `transactionId` where `externalRef` is expected becomes a compiler error, not a runtime mystery. `@Builder.Default` on `ruleResults = new ArrayList<>()` ensures the collection is always initialised regardless of which fields are set.

**Why Builder and not a static factory method.** A static factory would hide the positional constructor behind a method name but the argument list would still be positional. Builder eliminates positional assignment entirely at the call site.

---

### Trade-Off Table

| Decision | Chosen approach | Alternative | Why |
|---|---|---|---|
| API gateway | Spring Cloud Gateway (WebFlux) | NGINX as gateway / no gateway | Spring Cloud Gateway adds programmatic circuit breaking, per-key rate limiting, and correlation ID propagation that NGINX cannot provide without Lua scripting. It is idiomatic in the Spring ecosystem and extends naturally when new services are added. |
| Schema management | Hibernate DDL (`validate` in production, `update` in local dev) | Flyway migrations | ORM DDL keeps entity and schema in sync without hand-authored SQL. The entity is the schema definition; drift is structurally impossible. See `§ ORM and Schema Management`. |
| Kafka mode | KRaft (no Zookeeper) | Zookeeper-based | KRaft is GA since Kafka 3.3, eliminates an operational dependency, and is the team standard. |
| Dual entry points | REST + Kafka consumer | Kafka-only | REST enables synchronous fraud decisions (needed before payment routing); Kafka enables async post-processing and cross-system event propagation. |
| Rule state | Redis | In-process cache | Redis is safe across multiple service replicas; in-process Caffeine breaks velocity/duplicate detection when horizontally scaled. |
| Rule evaluation | Concurrent (virtual thread executor) | Sequential | Wall-clock time = slowest rule, not sum; virtual threads make this zero-cost. |
| RBAC design | Spring `@PreAuthorize` method security | Filter-level role check | Method-level annotations express intent at the business layer and compile to clear access policies per endpoint. Role names (`FRAUD_ANALYST`, `RISK_MANAGER`, etc.) map directly to real banking stakeholders. |
| Rate limiting location | AWS WAF (IP) + gateway (per-key) | One layer only | AWS WAF provides IP-level and rule-based protection at the edge including AWS managed rule groups. The gateway adds per-key Redis token buckets so noisy clients cannot starve others — key-level limiting requires application awareness of the API key and cannot be done at the ALB layer. |
| API authentication | API key + BCrypt | JWT | Simpler to demonstrate; JWT would be preferred in production for per-user resource scoping and token expiry without a database lookup. |
| Load balancing | AWS ALB (L7, target-type: ip) + kube-proxy IPVS (L4) | Spring Cloud LoadBalancer | ALB routes to api-gateway pods directly via pod IPs (bypassing kube-proxy NodePorts), giving per-pod health checking and fast deregistration. kube-proxy IPVS handles L4 load balancing from api-gateway's ClusterIP to fraud-service pods. Adding Spring Cloud LoadBalancer with static pod IPs would duplicate kube-proxy without benefit. |
| Persistence | Amazon RDS PostgreSQL 16 (Multi-AZ) | In-cluster PostgreSQL | RDS provides automated failover, point-in-time recovery, managed patching, and Multi-AZ durability without operational overhead. In-cluster PostgreSQL requires manual HA setup and backup management. |
| Secrets management | HashiCorp Vault + ESO | Plain K8s Secrets | Plain Secrets store credentials as base64 in etcd (not encrypted by default). Vault + ESO keeps plaintext out of git and provides rotation without pod restarts. |
| Rule configuration | DB-backed (`rule_config` table, Redis cache) | `application.yml` / env vars | DB-backed config allows operations to tune weights and thresholds at runtime without a deployment or pod restart. `application.yml` values become static fallbacks; the cache ensures zero latency impact on the evaluation hot path. |
| API key rotation | Immediate invalidation (no grace period) | Grace period / dual-key overlap | A banking fraud engine must treat a compromised key as immediately revoked. Grace periods create a window where a leaked key remains valid. Operations provision a new key for the client before rotating; the rotation is atomic. |
| CI coverage gate | JaCoCo ≥ 80% line coverage on business logic; boilerplate excluded | 100% coverage target / no gate | 100% is unachievable for Spring wiring and leads to low-value tests. 80% on business-logic classes is a meaningful floor that fails CI on genuine regressions without creating perverse incentives to mock everything. |

---

### Architecture Decision Records

The register below distinguishes formally identified ADRs from architectural decisions maintained in specifications and design references. A decision's **accepted** status does not necessarily mean that its implementation is deployed or fully verified.

#### Architecture Decision Records

| ADR | Decision | Status |
|---|---|---|
| [ADR-0001](adr/0001-avro-schema-registry.md) | Use Apache Avro with Confluent Schema Registry for Kafka event serialization | Accepted |
| [ADR-0002](adr/0002-redis-rate-limiting.md) | Use Redis-backed token bucket for API rate limiting | Accepted |
| [ADR-0003](adr/0003-append-only-evaluation-entity.md) | Append-only `FraudEvaluationEntity` with Hibernate `@Immutable` | Accepted |
| [ADR-0004](adr/0004-command-query-separation.md) | Separate `FraudEvaluationService` (commands) from `FraudEvaluationQueryService` (queries) | Accepted |
| [ADR-006](ADR-006-hybrid-low-cost-hosting.md) | Cost-optimised hybrid hosting | Accepted **future direction**; not provisioned |
| [ADR B01-01](specs/18-dfr-b01-policy-versioning-contract.md#adr-b01-01--controlled-fraud-service-schema-lifecycle) | Controlled fraud-service schema lifecycle using Flyway and separated migration privileges | Accepted for **bounded design scope**; migration implementation subject to separate gates |

ADR-006 is stored directly under `docs/`, and ADR B01-01 is embedded in the Spec 18 design contract; neither should be mistaken for an additional deployed capability.

#### Additional architectural decisions

These references record architectural rationale, alternatives, and constraints without implying that each is a separately numbered or formally accepted ADR.

| Area | Decision and trade-offs | Primary reference | Scope / maturity |
|---|---|---|---|
| Synthetic payment lifecycle | Durable authorization outcomes, reversal intent, replay and recovery boundaries | [Spec 09 — payment lifecycle](specs/09-payment-lifecycle-reversals-recovery.md) | Synthetic scope; consult [current acceptance](testing/current-acceptance.md) for tested and deferred cases |
| Independent compensation authority | Authenticated independent authority, signed confirmation and correlated `0420/0430` recovery | [Spec 09 authority contract](specs/09-synthetic-compensation-authority-contract.md) · [recovery walkthrough](testing/spec09-synthetic-reversal-recovery-walkthrough.md) | Bounded synthetic acceptance; not issuer settlement or physical dispense |
| Dynamic fraud-rule management | Versioned policy configuration, publication controls, and schema/evaluator compatibility | [Spec 18](specs/18-dynamic-fraud-rule-management.md) · [B01 contract](specs/18-dfr-b01-policy-versioning-contract.md) · [B02 physical design](specs/18-dfr-b02-physical-schema-design.md) | Design and incremental implementation gates; do not infer live cutover |
| Event delivery reliability | Transactional outbox, publication failure handling and lease design | [Spec 05](specs/05-transactional-outbox.md) · [outbox lease design](specs/05-outbox-lease-design.md) | Refer to individual evidence and merge status; not an unconditional deployment claim |
| AWS gateway and hosting | Proposed managed API edge, private integration, and hosting trade-offs | [AWS production reference](architecture/aws-production-reference.md) | **Proposed target only**; AWS resources not provisioned |

For implementation and release claims, use the linked [current acceptance register](testing/current-acceptance.md) rather than inferring execution from a design decision.

### SDLC and Team Workflow

This project fits a real-time engineering team by treating the SDLC as a visible workflow rather than an afterthought. In practice, a feature starts as a Jira epic or story, is broken into implementation tasks and bugs, and is refined with acceptance criteria, operational impact, and test expectations before any code is written.

Confluence is used to hold the stable project knowledge: business context, architecture decisions, API contracts, deployment steps, operational runbooks, and postmortems. Jira tracks the work as it moves through refinement, implementation, code review, testing, release, and support, so the team can see what is planned, in progress, blocked, or done.

For this fraud engine, that means:

| Stage | Jira | Confluence |
|---|---|---|
| Discovery | Epic/story creation | Problem statement, business goals, scope |
| Refinement | Acceptance criteria, subtasks, estimates | API contracts, rule behavior, edge cases |
| Build | Tasks, bugs, spikes | Technical notes, design decisions, rollout plan |
| Release | Release ticket, deployment task | Runbook, rollback steps, support notes |
| Operate | Incident and bug tickets | Postmortem, lessons learned, follow-up actions |

### Jira Epic and Story Example

**Epic:** Real-time transaction screening with auditable fraud decisions

**Story:** As a fraud analyst, I want suspicious transactions to be assessed automatically and stored with a rule-by-rule explanation so that I can review why a decision was made and respond quickly to risk events.

Acceptance criteria for this story:

| Acceptance criterion | What it proves |
|---|---|
| A valid transaction request returns a decision and a full rule breakdown. | The API is useful to fraud analysts and downstream systems. |
| A transaction is persisted with its associated rule results. | The system provides an audit trail for compliance and review. |
| Duplicate transaction IDs are rejected with a conflict response. | Idempotency and data integrity are enforced. |
| Requests without a valid API key are rejected at the gateway. | Access control is explicit and enforced at the edge. |
| A `FRAUD_ANALYST` key can submit assessments but cannot access `/stats`. | Role-based access enforces least-privilege. |
| The decision is available through the REST API and the Kafka event flow. | The same business rule works across both ingestion paths. |
| The acceptance criteria are documented in Confluence with the API contract and rollout notes. | The team has a single source of truth for delivery and operations. |

### API Contracts

API contracts are treated as shared delivery artifacts, not just controller signatures. In Confluence, the team documents the request and response schema, required headers, status codes, filtering semantics, and error behavior. Swagger/OpenAPI is the living contract published from the codebase, so the reviewed documentation and the actual API metadata stay aligned.

For `POST /api/v1/evaluations/assess`:

| Contract item | Detail |
|---|---|
| Required header | `X-API-Key` (enforced at gateway; validated and role-checked in fraud-service) |
| Required roles | `FRAUD_ANALYST`, `RISK_MANAGER`, `ADMIN`, or `SYSTEM` |
| Request fields | All eleven transaction fields; `ipAddress` is optional (`@ValidIpAddress` null-safe) |
| Validation | `amount` 0.01–99,999,999.99 with 2 dp; `currency` ISO 4217 uppercase; `countryCode` ISO 3166-1 alpha-2; `merchantCategory` 4-digit MCC; `occurredAt` not in future |
| Success response | `decision`, `riskScore`, `ruleResults`, `evaluatedAt` |
| Duplicate | `409 Conflict` for already-processed `transactionId` |
| Validation failure | `400 Bad Request` — structured field-level errors |
| Missing key | `401 Unauthorized` — returned by gateway before fraud-service is reached |
| Insufficient role | `403 Forbidden` |

### Deployment Steps

AWS infrastructure (VPC, EKS cluster, RDS Multi-AZ, WAF ACL, ACM certificate) is provisioned separately via Terraform — see [`terraform/README.md`](../terraform/README.md). Once the cluster exists, a typical production rollout:

1. Merge the approved Jira story after code review and CI success.
2. Build service images (`api-gateway`, `fraud-service`) and publish artifacts.
3. Apply updated `configmap.yaml` and `external-secrets.yaml` if configuration changed.
4. Deploy `api-gateway` first, then `fraud-service` — NetworkPolicy gates traffic at each step.
5. Verify health checks, gateway circuit breaker state, and Kafka connectivity.
6. Confirm API key secrets are present in Vault and ESO has synced them.
7. Run a smoke test through the ingress: `POST /api/v1/evaluations/assess`.
8. Monitor gateway rate-limit counters, circuit breaker state, and fraud-service HikariCP metrics for the first release window.

### Example Scenario

Consider `20260727-00981` for **QuickBet Nigeria Ltd** (MCC `7995`): `74,500 ZAR`, new account, country `NG`, at `02:13 SAST`. This single transaction exercises the design well because several independent rules fire together — blocked country, amount threshold, merchant risk, new-account high value, and time-of-day — and the engine still returns one decision with a full per-rule audit trail. This is a historical illustrative multi-rule scenario rather than the current ATM-V1 three-rule assessment; see the [current fraud and ATM boundaries](../README.md#what-the-application-does) for executable demonstrations.

## Verification, operability and future work

### Testing

### Test Pyramid

| Layer | Technology | What is covered |
|---|---|---|
| Unit — rule logic | JUnit 5, AssertJ, `@ParameterizedTest` | Each of the nine `FraudRule` implementations in isolation; numeric threshold rules (`AmountThreshold`, `VelocityCheck`) use `@CsvSource` with 5 boundary values each (well-below, just-below, at-limit, just-above, well-above) to kill off-by-one PIT mutants |
| Unit — engine | JUnit 5, Mockito | `FraudRuleEngine` concurrent evaluation, score aggregation, cap at 100, decision thresholds |
| Unit — Kafka consumer | JUnit 5, Mockito | `TransactionEventConsumer` — happy path, `TransactionAlreadyProcessedException` silently acked, transient exceptions propagate to `DefaultErrorHandler` |
| Unit — DLT consumer | JUnit 5, AssertJ | `DltConsumer` — all DLT headers, missing headers, raw bytes scenario |
| Web slice | `@WebMvcTest`, Mockito | `FraudEvaluationController`, `FraudRuleController`, `ApiKeyAdminController` — Bean Validation (400), RBAC (403), 200/201/401/403/404/409 response shapes, path-variable pattern constraints |
| Repository integration | `@DataJpaTest`, Testcontainers (PostgreSQL) | `FraudEvaluationRepository` — `@EntityGraph` eager-loads `ruleResults`, `findByDecision`, `findByCustomerId`, idempotency check |
| Full-context integration | `@SpringBootTest`, Testcontainers (PostgreSQL + Redis) | All beans wire up; `POST /assess` returns a decision end-to-end; 401 without API key; 409 on duplicate transaction ID. Kafka event publisher mocked; skips without Docker |
| Contract — message | Pact (pact-jvm 4.6, V4) | `TransactionReceived` field contract: two interactions (with and without `ipAddress`); consumer verifies `Transaction.from()` mapping; provider confirms published events satisfy the contract |
| Functional / E2E | Locust (`load-tests/`) | Full HTTP path through api-gateway: rule correctness assertions, auth boundary, role enforcement, idempotency, pagination schema |

### Coverage gate

JaCoCo is configured in `fraud-service/pom.xml` with a **≥ 80% line coverage** gate bound to the `verify` phase. Spring Boot wiring (config beans, seeders, Kafka config, DTO records, JPA entities) is excluded from measurement — only business-logic classes (rules, services, controllers, validators, engine, exception handlers) count toward the threshold. Current coverage: **86.7%**.

### Mutation testing

Line coverage measures which lines executed, not whether the assertions would catch a defect. PIT (pitest-maven 1.19.1 + pitest-junit5-plugin 1.2.2) runs in CI to measure **mutation score** — the percentage of artificially introduced defects (negated conditionals, removed return values, swapped arithmetic operators, etc.) that are caught by at least one test.

**Scope.** PIT targets the same business-logic boundary as JaCoCo: rule engine, domain services, controllers, Kafka consumer/producer, security filters, exception handler, and the Specification builder. DTOs, JPA entities, MapStruct mappers, Spring config classes, and Kafka config are excluded. Four test classes are excluded from the mutation run: the Pact consumer contract test (`FraudEvaluationCompletedContractTest`, prevents Pact file side-effects per mutant), the Pact broker verification test (`FraudEvaluationCompletedBrokerVerificationTest`, broker-dependent and would exhaust the minion timeout per fork), the `@DataJpaTest` Testcontainers suite, and `FraudServiceIntegrationTest`. The latter two are excluded because PIT forks a JVM per mutant — Testcontainers would attempt to start PostgreSQL and Redis inside each fork, exhausting the minion timeout before any test could run.

**Threshold.** CI fails if mutation score or line coverage within the PIT run falls below **70%**. This is deliberately lower than the JaCoCo gate — a 70% mutation score against the rule engine is a much stronger signal than 80% line coverage across all classes.

**Local runs are skipped by default** (`skipPitest=true` in `fraud-service/pom.xml`). To run locally:

```bash
mvn verify -pl fraud-common,fraud-service -am -DskipPitest=false
# report: fraud-service/target/pit-reports/index.html
```

### CI enforcement

`.github/workflows/ci.yml` runs on every push and pull request to `main`. Three jobs run in parallel:

**Job: `terraform-validate`**

| Step | Always runs | What it does |
|---|---|---|
| `terraform init -backend=false` | ✅ | Downloads providers; skips S3 state backend — no AWS credentials required |
| `terraform fmt -check -recursive` | ✅ | Fails if any `.tf` file is not canonically formatted |
| `terraform validate` | ✅ | Validates syntax and inter-module references without making API calls |

**Job: `mutation-test`**

| Step | Always runs | What it does |
|---|---|---|
| `mvn verify -pl fraud-common,fraud-service -am -DskipPitest=false` | ✅ | Runs PIT against business-logic classes; fails if mutation score < 70% |
| Upload PIT report | ✅ | Mutation HTML report as GitHub Actions artifact (30-day retention) |

**Job: `build-and-test`**

| Step | Always runs | What it does |
|---|---|---|
| `mvn verify` | ✅ | Compiles, runs all tests, enforces 80% JaCoCo line coverage gate on fraud-service |
| Upload JaCoCo report | ✅ | Coverage HTML report as GitHub Actions artifact (30-day retention) |
| Upload Surefire reports | ✅ | Per-class XML test results as artifact |
| Upload pact contracts | ✅ | Generated `fraud-service-transaction-service.json` and `analytics-service-fraud-service.json` as artifacts |
| Publish pacts to PactFlow | When `PACT_BROKER_BASE_URL` secret is set | Pushes the contract to `https://capitec-7913e630.pactflow.io` with commit SHA and branch |
| Ensure production environment | When `PACT_BROKER_BASE_URL` secret is set | Idempotent `POST /environments` to PactFlow REST API; 409 on repeat runs is ignored |
| Publish provider verification to PactFlow | When `PACT_BROKER_BASE_URL` secret is set | Runs `TransactionReceivedBrokerVerificationTest` via Maven `-Dpact.verifier.publishResults=true` — posts verification result against this commit SHA |
| Record transaction-service deployment | When `PACT_BROKER_BASE_URL` secret is set | `pact-broker record-deployment` marks this SHA of transaction-service as deployed to `production`; required for `can-i-deploy` environment check |
| Can I deploy? | When `PACT_BROKER_BASE_URL` secret is set | Hard gate: PactFlow confirms a verified consumer-provider pair exists for fraud-service at this SHA against the version of transaction-service currently in `production` |
| Record fraud-service deployment | When `PACT_BROKER_BASE_URL` secret is set | Marks this SHA of fraud-service as deployed to `production`; keeps the PactFlow deployment matrix current |

Repository integration tests (`@DataJpaTest` + Testcontainers PostgreSQL) execute on the Actions runner, which provides Docker natively. The module build order (`fraud-service` before `transaction-service`) ensures the pact file is generated before the provider verification reads it within the same `mvn verify` invocation.

### Consumer-Driven Contract Tests

`transaction-service` produces `TransactionReceived` events; `fraud-service` consumes them. A schema-breaking change in the producer — renaming a field, changing `amount` from a decimal string to a number, dropping `ipAddress` — would cause silent deserialization failures or runtime `NumberFormatException` at the consumer. Contract tests catch this at CI time without requiring both services to run together.

**Approach.** Field-level message contracts using pact-jvm 4.6 (V4 spec). The contract is expressed as a JSON body with type matchers, not raw Avro bytes — this decouples the contract from the serialization format and makes it readable.

In Pact's messaging model, **consumer** is the service that receives the message and **provider** is the service that produces it — these map directly to Kafka consumer and Kafka producer respectively.

**Pact consumer = Kafka consumer (`fraud-service` — `TransactionReceivedContractTest`).** Defines two interactions:

| Interaction | `ipAddress` | What is asserted |
|---|---|---|
| Standard event | present (`stringType`) | `Transaction.from()` produces a valid domain object; `amount` parses to `BigDecimal`; `occurredAt` converts to `Instant` |
| Card-not-present event | `null` | `Transaction.from()` succeeds with `null` IP; downstream rules handle it without NPE |

The test reconstructs a `TransactionReceived` Avro record from the pact-provided JSON body and passes it through the actual mapping path, so any field-access breakage surfaces as a test failure.

**Pact provider = Kafka producer (`transaction-service` — `TransactionReceivedContractVerificationTest`).** Reads the generated pact file from `../fraud-service/target/pacts/` and uses `MessageTestTarget` with `@PactVerifyProvider` to confirm the Kafka producer can generate events that satisfy both interactions. The root `pom.xml` module order (`fraud-service` before `transaction-service`) ensures the pact file exists when the provider verification runs during `mvn verify`.

**Broker verification (`TransactionReceivedBrokerVerificationTest`).** A second provider test class that reads from PactFlow (`@PactBroker`) and publishes verification results back. It is gated by `@EnabledIfEnvironmentVariable(named = "PACT_BROKER_VERIFY", matches = "true")` and is intentionally skipped during `mvn verify`. The pact does not exist in PactFlow yet at that point — it is only published in the CI step immediately after `mvn verify` completes. `PACT_BROKER_VERIFY=true` is set exclusively in the dedicated "Publish provider verification" CI step, which runs after publication. This sequencing is why the test reports 1 skipped in every normal build.

**CI flow.**

```
mvn verify
  └─ fraud-service tests       → generates fraud-service-transaction-service.json
                                  and analytics-service-fraud-service.json
  └─ transaction-service tests → reads pact file via @PactFolder, verifies both interactions

Upload pact-contracts artifact                    (always)
Publish pacts to PactFlow                         (when PACT_BROKER_BASE_URL set)
Ensure production environment                     (idempotent POST /environments, 409 ignored)
Publish transaction-service provider verification (when PACT_BROKER_BASE_URL set)
  └─ TransactionReceivedBrokerVerificationTest reads from broker
  └─ -Dpact.verifier.publishResults=true posts result against this SHA
Publish fraud-service provider verification       (when PACT_BROKER_BASE_URL set)
  └─ FraudEvaluationCompletedBrokerVerificationTest reads analytics-service pact from broker
  └─ -Dpact.verifier.publishResults=true posts result against this SHA
Record transaction-service deployment             (pact-broker record-deployment)
Can I deploy? (fraud-service)                     (hard gate — fails build if unverified)
Record fraud-service deployment                   (pact-broker record-deployment)
```

**PactFlow.** The full round-trip is wired: the consumer pacts are published with the commit SHA and branch; `TransactionReceivedBrokerVerificationTest` (transaction-service as provider) and `FraudEvaluationCompletedBrokerVerificationTest` (fraud-service as provider for the analytics-service pact) each run against the broker using `-Dpact.verifier.publishResults=true` and `-Dpact.provider.version=$SHA`, posting verification results back to PactFlow. `transaction-service` is then recorded as deployed to the `production` environment, which is what `can-i-deploy --to-environment=production` checks against. The gate is hard: a schema-breaking change in either Kafka producer that fails provider verification, or a missing deployment record, blocks the build.

### What is intentionally not covered

- ~~**No integration test for the full HTTP → engine → persist path**~~ — implemented: `FraudServiceIntegrationTest` (`@SpringBootTest`, Testcontainers PostgreSQL + Redis) verifies context assembly, end-to-end `POST /assess`, 401 enforcement, and 409 idempotency against a live database. Kafka publish remains mocked; end-to-end Kafka path is covered by the running stack.

---

### Performance Results

All tests ran against a single `fraud-service` pod on Rancher Desktop (k3s, arm64) with 6 GB VM RAM. Locust accessed the service via `kubectl port-forward` — the port-forward proxy adds ~5–15 ms overhead that would not be present in a real ingress path. The api-gateway was not in the path for these tests (direct port-forward to fraud-service); results therefore represent the fraud-service baseline, not the full production path.

### Test Scenarios

| Scenario | Users | Duration | Requests | Errors | RPS | p50 | p95 | p99 | Finding |
|---|---|---|---|---|---|---|---|---|---|
| Functional | 1 | 2 min | 107 | **0 (0%)** | 0.9 | 130 ms | 180 ms | 230 ms | All 10 assertion types pass |
| Load | 50 | 5 min | 3,105 | **0 (0%)** | 10.4 | 3,200 ms | 6,400 ms | 7,900 ms | Single pod sustains 0% errors; latency rises under concurrency |
| Stress | 200 | 10 min | 2,669 | 2,412 **(90%)** | 5.6 | 30,000 ms | 61,000 ms | 89,000 ms | HikariCP pool exhausted (20 connections, 195 waiters) |
| Soak | 10 | 15 min¹ | 2,083 | 23 **(1.1%)** | 2.3 | 150 ms | 840 ms | 31,000 ms | Stable baseline; rare p99 spikes from transient DB pool contention |
| Spike | 0→100→150 | 4 min | 755 | 165 **(22%)** | 4.0 | 1,000 ms | 34,000 ms | 40,000 ms | Recovers as load drops back to 10 users |

### Findings and Production Mitigations

**Breaking point:** HikariCP connection pool exhaustion when concurrent users exceed ~100.

| Finding | Root cause | Production mitigation |
|---|---|---|
| Latency rises steeply at 50+ concurrent users | Single pod, single HikariCP pool | HPA scales out to 10 replicas; each pod has its own pool |
| 90% error rate at 200 users (stress) | HikariCP pool exhaustion | Scale horizontally; add read replica routed by `FraudEvaluationAnalyticsRepository` |
| p50 stable at 150 ms (soak, 10 users); p95 840 ms | No memory or connection leak observed | Confirms no resource leak at sustainable load |
| Service degrades then **recovers** (spike) | DB pool released when load drops | Gateway circuit breaker would fail-fast earlier and reduce wait-queue build-up |

¹ The full soak scenario runs for 30 min (`locustfile.py SoakTestUser --run-time 30m`). This run was cut to 15 min due to local resource constraints; the results are representative of the no-leak behaviour but do not cover the full scenario duration.

**Note:** with the api-gateway in the production path, the gateway circuit breaker will open before connection timeouts cascade to clients — clients will receive structured 503 responses rather than 30 s hangs. This is a material improvement over the direct port-forward path used in load testing.

---

### Metrics and Monitoring

### Stack

Fraud-service metrics are collected via **Micrometer** and scraped by **Prometheus** every 15 seconds from `fraud-service:8080/actuator/prometheus`. Payment ISO and authority/lifecycle instrumentation is process-local only; see the [operational runbook](testing/operational-runbook.md). **Grafana** visualises them in a pre-provisioned dashboard that auto-loads on startup.

```
fraud-service                          Prometheus                  Grafana
  :8080/actuator/prometheus  ←  scrape every 15s  →  visualise (port 3000)
```

### What is scraped

| Metric family | Example metric | Why it matters |
|---|---|---|
| HTTP server | `http_server_requests_seconds_{count,sum,bucket}` | Latency percentiles (p50/p95/p99) and error rate |
| HikariCP | `hikaricp_connections_{active,idle,pending,max}` | DB pool saturation — the bottleneck found in load testing |
| HikariCP timeouts | `hikaricp_connections_timeout_total` | Leading indicator of connection pool exhaustion |
| JVM heap | `jvm_memory_{used,max}_bytes{area="heap"}` | Memory leak detection over soak period |
| JVM threads | `jvm_threads_live_threads` | Virtual thread count; should be much higher than platform threads |
| GC | `jvm_gc_pause_seconds_{sum,count}` | Latency impact of garbage collection |
| Resilience4j (gateway) | `resilience4j_circuitbreaker_state{name="fraud-service"}` | Gateway circuit breaker state |
| Resilience4j (fraud-service) | `resilience4j_circuitbreaker_state{name="redis"}` | Redis circuit breaker state |
| Kafka consumer | `kafka_consumer_fetch_manager_records_lag` | Consumer lag — unprocessed events building up |
| Fraud decisions | `fraud_decisions_total{decision="APPROVED\|FLAGGED\|BLOCKED"}` | Decision mix — shift in ratio is an early fraud-wave signal |
| Fraud risk score | `fraud_risk_score_bucket` | Score distribution histogram; p95/p99 drift indicates rule weight changes |

Custom meters are registered in `FraudMetrics` (`domain/service/FraudMetrics.java`). All three decision outcomes are pre-registered at startup so they appear in Prometheus before the first evaluation, avoiding gaps in dashboards and alert rules.

### Grafana Dashboard

The pre-provisioned dashboard (`docker/grafana/dashboards/fraud-engine.json`) loads automatically in Grafana. It has five panel rows:

1. **HTTP** — request rate by status, latency percentiles, error rate %
2. **Database** — HikariCP active / idle / pending / max connections, connection timeouts
3. **JVM** — heap utilisation %, live threads, GC pause time
4. **Infrastructure** — Redis circuit breaker state, Kafka consumer lag
5. **Fraud domain** — decision rate by outcome (APPROVED / FLAGGED / BLOCKED), risk score p50/p95/p99

### Grafana Alert Rules

Two unified alert rules are provisioned via `docker/grafana/provisioning/alerting/fraud-engine-alerts.yaml` and load automatically on Grafana startup (no manual configuration required):

| Alert | PromQL condition | For | Severity | Rationale |
|---|---|---|---|---|
| **Blocked Transaction Rate High** | `sum(rate(fraud_decisions_total{job="fraud-service",decision="BLOCKED"}[5m])) > 0.05` | 2 min | warning | A rate above 3 blocks/minute sustained for 2 minutes is either an active fraud wave or a miscalibrated rule. The 2-minute window prevents false positives from a single batch of flagged test transactions. |
| **Risk Score p99 Elevated** | `histogram_quantile(0.99, sum(rate(fraud_risk_score_bucket{job="fraud-service"}[5m])) by (le)) > 80` | 5 min | critical | A p99 above 80 for 5 minutes means 1 in 100 evaluations is scoring in the extreme risk band. Isolated spikes are expected; persistence at this level indicates either a new fraud pattern or a scoring rule weight regression. |

The Prometheus datasource is pinned with `uid: prometheus` in `provisioning/datasources/prometheus.yaml` so alert rule references are deterministic across restarts. Both rules use `noDataState: NoData` — a scrape gap does not auto-resolve an alert.

### Running on Kubernetes

```bash
kubectl port-forward svc/grafana    3000:3000 -n fraud-engine &
kubectl port-forward svc/prometheus 9090:9090 -n fraud-engine &
open http://localhost:3000
```

Prometheus uses Kubernetes endpoint service discovery — it picks up both `api-gateway` and `fraud-service` pods automatically via the `prometheus.io/scrape: "true"` annotation.

---

### Distributed Tracing

### Stack

OpenTelemetry traces are exported via the OTLP/HTTP protocol to Jaeger all-in-one (`jaegertracing/all-in-one:1.62`). The Spring Boot integration uses the Micrometer Tracing bridge (`micrometer-tracing-bridge-otel`) which converts Micrometer `Observation` spans to OTel SDK spans transparently. No Java agent is required.

Both `api-gateway` and `fraud-service` export traces. The `X-Correlation-ID` header complements the OTel `traceparent` — it is human-readable in logs and survives hops that do not propagate OTel context (e.g., legacy systems, scripts).

```
api-gateway                          fraud-service
      │                                    │
      │  ┌────────────────────────────────┴───────────────────────┐
      │  │                 Trace: e2e-transaction                  │
      │  │                                                         │
gateway span         receive span            evaluate span         │
(route filter)   → (transaction.received) → (fraud.evaluation)    │
                                                  │                │
                                                  └── publish span │
                                                  (fraud.evaluation│
                                                   .completed)     │
      └─────────────────────────────────────────────────────────┘
                       all spans share one traceId
```

### Propagation

Trace context is carried as a W3C `traceparent` header in HTTP and Kafka message metadata.

| Instrumentation point | How |
|---|---|
| HTTP request into `api-gateway` | Auto-instrumented by Spring WebFlux observation |
| Gateway → fraud-service | Spring Cloud Gateway propagates `traceparent` in the forwarded request |
| HTTP request into `fraud-service` | Auto-instrumented by Spring MVC observation |
| `transaction-service` → Kafka publish | `KafkaTemplate.setObservationEnabled(true)` injects `traceparent` |
| `fraud-service` Kafka consumer | `ContainerProperties.setObservationEnabled(true)` reads `traceparent` |
| `FraudEvaluationService.evaluate()` | `@Observed(name = "fraud.evaluation")` creates a named child span |
| Correlation ID | `CorrelationIdFilter` in gateway propagates `X-Correlation-ID` to fraud-service and back to caller |

### Log Correlation

`traceId` and `spanId` are automatically injected into MDC by Micrometer Tracing and appear in every log line:

```
2026-07-27 14:00:01.123 [virtual-thread-1] INFO  traceId=4bf92f3577b34da6a3ce929d0e0e4736 spanId=00f067aa0ba902b7 ...
```

### Configuration

| Property | Default | Local override | Notes |
|---|---|---|---|
| `management.tracing.sampling.probability` | `0.05` | `1.0` (Docker Compose) | 5% in production. At 1,000 RPS, 100% sampling generates ~86M spans/day. |
| `management.otlp.tracing.endpoint` | `http://${OTEL_COLLECTOR_HOST:localhost}:4318/v1/traces` | — | `OTEL_COLLECTOR_HOST=jaeger` in Docker/K8s |

---

### Code Quality

A post-implementation audit identified seven Java anti-patterns. Each entry records the root cause and the reasoning behind the chosen fix.

- **Command/query conflation** (`FraudEvaluationService`) — `evaluate()` (write path: run rules, persist, publish Kafka event, record metrics) shared a class with `findById()` and `findAll()` (read path: query, scope-check, paginate). Any change to the write path required pulling in `FraudEvaluationRepository`, `FraudEvaluationSpecifications`, and scope-enforcement logic as constructor dependencies, and vice versa. Extracted the read methods into `FraudEvaluationQueryService`; `FraudEvaluationService` now depends only on `FraudRuleEngine`, mapper, repository (write-only), event publisher, and `FraudMetrics`. Scope enforcement for queries lives exclusively in `FraudEvaluationQueryService`.

- **`@Lazy @Autowired` self-injection** (`RuleConfigService`) — self-injection routes internal calls through the Spring proxy to honour `@Cacheable`, but it breaks unit tests without `ReflectionTestUtils` patching and signals unclear ownership. Extracted `loadAll()` into a dedicated `RuleConfigCache` bean; Spring proxies it normally, and the dependency is testable with a plain mock.

- **`List<Object[]>` JPQL result** (`FraudEvaluationAnalyticsRepository`) — positional casts `(String) r[0]`, `(Long) r[1]` are silently wrong if the column order ever changes. Replaced with a JPQL constructor expression and a typed `DecisionCount` record; access is now by name and compiler-checked.

- **`@Setter` contradicting `@Immutable`** (`FraudEvaluationEntity`) — `@Immutable` tells Hibernate never to UPDATE this table; `@Setter` told readers every field is mutable and generated setters that silently do nothing. Fixed with the Builder pattern — see [Design Patterns](#design-patterns) above.

- **`BCryptPasswordEncoder` instantiated directly** (`ApiKeyValidator`, `ApiKeyAdminService`, `ApiKeyDataSeeder`) — three separate instances bypass the Spring lifecycle and make the work factor impossible to change in one place. A dedicated `PasswordEncoderConfig` bean puts `PasswordEncoder` under container management; it could not go in `SecurityConfig` due to a circular dependency (`SecurityConfig → ApiKeyAuthFilter → ApiKeyValidator → PasswordEncoder`).

- **Redundant `toEntity()` in `assess()`** — the controller called `toEntity()` a second time on the domain object returned by `evaluate()` (which had already persisted the entity) purely to satisfy the mapper's method signature. Added a `toResponse(FraudEvaluation)` overload that maps directly from the domain model; the transient entity allocation is gone.

- **User input echoed in 400 response** (`GlobalExceptionHandler`) — `MethodArgumentTypeMismatchException` included `ex.getValue()` in the error message. Reflecting submitted values in error responses can assist injection probing. The message now describes the expected type only.

- **`Object[][]` with `@SuppressWarnings("unchecked")`** (`RuleConfigSeeder`) — a suppressed cast is a compiler telling you the type system cannot help here. Replaced with a private `record RuleDefault(String name, int weight, Map<String, String> params)`; the cast disappears and the suppression is unnecessary.

---

### What I Would Add With More Time

- ~~**Per-client resource authorization**~~ — implemented: `ApiKeyEntity.allowedCustomerIds` (`@ElementCollection`); null = unrestricted (ADMIN/RISK_MANAGER), non-null = restricted; enforced in `FraudEvaluationQueryService`; out-of-scope requests return 403; see `§ Customer Scope Enforcement`.
- ~~**Contract tests**~~ — implemented: pact-jvm 4.6 consumer-driven contract tests for `TransactionReceived`; two interactions (with and without `ipAddress`); full PactFlow round-trip wired (consumer publishes, provider publishes verification result, `can-i-deploy` is a hard gate); see `§ Consumer-Driven Contract Tests`.
- ~~**Rule weight configuration via DB**~~ — implemented: `RuleConfigEntity` + `RuleConfigSeeder`; weights, enabled flag, and threshold parameters configurable per rule at runtime; cached in Redis; exposed via `PUT /api/v1/rules/{ruleName}/config` (RISK_MANAGER+); see `§ Rule Configuration`.
- ~~**API key rotation endpoint**~~ — implemented: `ApiKeyAdminService` + `ApiKeyAdminController`; `POST /{clientName}/rotate` immediately invalidates the old key and returns the new plaintext key once; `POST /` provisions new keys; `PATCH /{clientName}/status` activates/deactivates; `GET /` lists metadata; all endpoints restricted to `ROLE_ADMIN`; new keys generated via `SecureRandom` (32 bytes, Base64 URL-safe, 43 chars) and stored as BCrypt hashes.
- ~~**OpenTelemetry distributed tracing**~~ — implemented: W3C `traceparent` propagation across HTTP and Kafka; see `§ Distributed Tracing`.
- ~~**Schema Registry**~~ — implemented: Confluent Schema Registry 7.8 with Avro SpecificRecord, BACKWARD compatibility; see `§ Event Schema Contract`.
- ~~**API gateway**~~ — implemented: Spring Cloud Gateway with per-key rate limiting, circuit breaking, correlation ID propagation; see `§ API Gateway`.

---

