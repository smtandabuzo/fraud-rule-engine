# Task 05: Transactional Outbox for Fraud Evaluation Events

## Status
- Phase: Implementation pending; no tests executed for Task 05.
- Branch: `spec/05-transactional-outbox` (based on Task 04 branch while PR #1 remains open).
- Scope: fraud-service evaluation persistence and publication of `FraudEvaluationCompleted`.
- Objective: Eliminate the database-commit / Kafka-publication loss window without changing the existing Avro event contract or REST behaviour.

## Baseline and constraints
- Preserve `docs/specs/BASELINE.md`, existing `00-*` specifications, accepted ADRs and generated Avro classes.
- Keep `fraud.evaluation.completed` and its authoritative `FraudEvaluationCompleted` Avro schema unchanged.
- Preserve evaluation idempotency by transaction ID, immutable fraud evaluations, existing rule execution and score semantics.
- Use JPA/Hibernate schema management; do not introduce Flyway.
- No unrelated ATM, ISO 8583, payment-context, dynamic-rule, gateway, frontend or infrastructure changes.
- Do not merge PR #1 without explicit user approval. Do not start, prune, recreate or modify the user's Podman resources autonomously.

## Implementation plan
1. **Inspect the actual write path.** Identify the transaction boundary around evaluation persistence, all producers of `FraudEvaluationCompleted`, and existing Kafka send/error handling. Capture the exact existing topic/key/payload semantics before changing them.
2. **Outbox persistence.** Add a durable outbox entity/table with event ID, aggregate/evaluation ID, topic, key, schema/event type, payload or serialization inputs, status, attempts, next-attempt time, created/updated/published timestamps and last error metadata. Define uniqueness for one logical completed event per evaluation. Avoid storing credentials or unnecessary customer-sensitive fields.
3. **Atomic write.** Persist the evaluation and outbox row in one database transaction. On rollback, neither should be committed. On commit, both must exist. Do not publish directly from the evaluation transaction.
4. **Publisher.** Introduce a bounded background publisher that claims eligible rows safely across concurrent instances (e.g. database row locking with skip-locked semantics or an equivalent tested claim mechanism), sends the unchanged Avro event to Kafka, and marks success only after broker acknowledgement. Handle uncertain acknowledgements as potentially duplicated delivery.
5. **Recovery and retries.** Persist retry metadata with bounded exponential backoff and jitter, provide recovery of stranded claims after process failure, and expose actionable failure/lag metrics. No infinite hot retry loops; no silent dropping of events.
6. **Idempotency.** Preserve producer idempotence where configured, use a stable event identity/key, and document at-least-once publication. Verify downstream deduplication where an in-repository consumer exists; do not claim exactly-once end-to-end.
7. **Configuration.** Add documented, bounded polling/batch/retry settings and safe startup behaviour. Preserve existing local Compose compatibility.

## Required tests
- Atomicity: successful evaluation creates exactly one outbox event; transaction rollback leaves neither committed.
- Duplicate transaction/evaluation attempts do not create duplicate logical outbox events.
- Kafka unavailable: evaluation/outbox commit survives and publication remains pending.
- Kafka recovery: pending event eventually publishes with the original topic/key/Avro contract.
- Broker acknowledgement and database status update: success only after acknowledged send; ambiguous failure may redeliver but must not lose an event.
- Concurrent publishers: a pending row is not simultaneously claimed by multiple workers.
- Restart/lease expiry: interrupted work becomes eligible for retry.
- Backoff/exhaustion behaviour and operational visibility are verified.
- Existing fraud-service tests, Maven `verify` and >=80% JaCoCo line gate continue to pass.

## Evidence and acceptance
- [ ] Existing persistence and publication path inspected and documented.
- [ ] Outbox table/entity and atomic evaluation write implemented.
- [ ] Kafka publisher, retry and recovery implemented.
- [ ] Existing Kafka topic, key and Avro contract preserved.
- [ ] Unit and PostgreSQL/Kafka integration tests executed with results recorded.
- [ ] Full Maven verify and coverage gate passed.
- [ ] No unverified exactly-once or production-ready claims.
- [ ] PR #1 remains unmerged pending explicit test confirmation and approval.

## Execution note
Task 05 is developed on a separate branch based on Task 04, so it can proceed without merging PR #1. Before opening a Task 05 PR against `main`, account for the Task 04 dependency to avoid an unintended combined diff.
