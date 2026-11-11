# 00: Avro Schemas, Kafka Topics & Event Idempotency

## Purpose & Scope

Describe the existing Avro event contracts, Kafka publishing and consumption paths, error routing, and transaction-level duplicate handling in `fraud-common`, `transaction-service`, and `fraud-service`. These paths define Kafka events; no HTTP routes are part of this event flow.

## Key Entry Points (Classes, Schemas & Routes)

- `fraud-common/src/main/avro/TransactionReceived.avsc` — transaction submitted for screening.
- `fraud-common/src/main/avro/FraudEvaluationCompleted.avsc` — completed fraud decision.
- `com.fraudengine.common.kafka.Topics` — `transaction.received`, `fraud.evaluation.completed`, and `transaction.received.DLT`.
- `TransactionPublisher` — scheduled producer of `TransactionReceived`; sends with the transaction ID as Kafka key.
- `TransactionEventConsumer` — consumes `transaction.received` and delegates to `FraudEvaluationService`.
- `FraudEvaluationEventPublisher` — publishes completed evaluations keyed by transaction ID.
- `KafkaConsumerConfig` / `KafkaProducerConfig` — Avro consumer setup, retries/DLT, and completed-event producer settings.
- `DltConsumer` — reads DLT records as raw bytes and logs available failure headers.
- `FraudEvaluationService`, `FraudEvaluationRepository`, and `FraudEvaluationEntity` — persistence-backed duplicate check and evaluation storage.

## Existing Contracts & Business Rules

- Both Avro records use namespace `com.fraudengine.common.event`.
- `TransactionReceived` contains string fields `transactionId`, `externalRef`, `customerId`, `accountId`, `merchantId`, `merchantCategory`, `amount`, `currency`, and `countryCode`; `ipAddress` is nullable string with default `null`. `occurredAt` is a `long` with `timestamp-millis` logical type. `amount` is a decimal string, preserving decimal precision.
- `FraudEvaluationCompleted` contains string fields `evaluationId`, `transactionId`, `customerId`, and `decision`; integer `riskScore`; and `evaluatedAt` as a `long` with `timestamp-millis`. Its schema documentation lists `APPROVED`, `FLAGGED`, and `BLOCKED` as decisions; the Avro field itself is a string.
- `Transaction.from(event)` converts `amount` to `BigDecimal`, carries nullable `ipAddress` through, and uses the event `Instant`. The Pact consumer tests cover both present and null IP addresses.
- `TransactionPublisher` runs on `${transaction-service.publish-interval-ms:2000}`. It selects standard, suspicious, and high-risk profiles with respective probabilities 70%, 20%, and 10%. Generated amount ranges are 50–4,999; 15,000–49,999; and 75,000–99,999. It sends to `transaction.received` with `transactionId` as key.
- The consumer uses the configured consumer group, converts the event to a domain transaction, and calls `evaluate`. It catches `TransactionAlreadyProcessedException` and returns normally; other runtime failures propagate to the Kafka error handler. Customer IDs are masked in MDC logs.
- The evaluation service checks `existsByTransactionId` before running the engine. An existing ID throws `TransactionAlreadyProcessedException`; otherwise it evaluates, creates an evaluation ID, saves the result, publishes the completion event, records metrics, and returns the evaluation.
- `fraud_evaluations.transaction_id` is non-null and unique. The entity is marked Hibernate `@Immutable`; the repository exposes `existsByTransactionId` and `findByTransactionId`.
- `IdempotencyRule` independently checks the same repository and returns a triggered rule result with the configured weight for an existing ID. Its unit test confirms weight 60 and rule name `IDEMPOTENCY_CHECK`; the service-level duplicate check occurs before rule-engine evaluation.
- The consumer factory enables specific Avro records. Its error handler retries up to three times with exponential backoff (initial 1 s, multiplier 2, max interval 4 s), then routes to `<original-topic>.DLT` at the same partition. `IllegalArgumentException` is non-retryable. DLT publishing uses a byte-array serializer to preserve original payload bytes; the DLT consumer uses a byte-array deserializer and does not parse the payload.
- The completed-event producer configures `acks=all`, 3 retries, and Kafka producer idempotence. `FraudEvaluationEventPublisher` maps evaluation ID, transaction ID, customer ID, decision name, score, and evaluation time to the event, and sends it keyed by transaction ID. An asynchronous send failure is logged; it is not rethrown by the callback.

## Non-Negotiable Invariants

- The transaction and completion topics and DLT topic use the exact names defined in `Topics`.
- The Kafka key for each published event is its `transactionId`.
- Transaction ID is the persistence deduplication key: duplicate evaluation attempts are rejected before engine evaluation, and the database column is unique.
- Duplicate exceptions are acknowledged by normal consumer return; transient and illegal-argument failures are not swallowed by the consumer and are handled by Kafka error configuration.
- DLT handling accepts malformed payload bytes and absent headers without throwing; missing original-topic MDC value is recorded as `unknown`.
- `ipAddress` may be null; `amount` is represented as a string in the transaction event; timestamps use epoch-millisecond Avro logical types.

## Existing Test Coverage (Regression Anchors)

- `TransactionPublisherTest`: topic, key-to-transaction-ID mapping, populated fields, and profile-specific MCC/country/amount behavior.
- `TransactionEventConsumerTest`: delegation, duplicate exception swallowed, and runtime/illegal-argument exceptions propagated.
- `FraudEvaluationServiceTest`: new transaction persistence/publication/metrics and duplicate rejection before engine or publisher calls.
- `IdempotencyRuleTest`: new versus existing IDs and duplicate rule score/name.
- `FraudEvaluationRepositoryTest`: existing/unknown transaction ID lookups against PostgreSQL Testcontainers; disabled when Docker is unavailable.
- `TransactionReceivedContractTest` and `FraudEvaluationCompletedContractTest`: Pact message shapes, nullable IP handling, timestamp and amount conversion, decisions, and completion-event field roundtrip.
- `DltConsumerTest`: valid and corrupt payloads, missing headers, and UTF-8 header extraction.
- Provider Pact verification tests use a message target; broker verification tests run only when `PACT_BROKER_VERIFY=true`.
