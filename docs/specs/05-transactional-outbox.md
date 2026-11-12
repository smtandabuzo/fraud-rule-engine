# Task 05: Transactional Outbox for Fraud Evaluation Events

## Status
- Phase: In progress; synthetic transaction generator disabled by default. Outbox persistence exists; publication/recovery and Task 05 verification remain pending.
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

## Business-event authenticity and Cash Devices roadmap alignment
- This task must publish **real application-domain outcomes**, not dummy, timer-generated, hard-coded or placeholder production events. The existing `FraudEvaluationCompleted` event must originate from a successfully persisted fraud evaluation produced by the actual REST/Kafka ingestion and rule-evaluation path.
- Use the authoritative existing Avro schema, topic and key semantics. Preserve actual evaluation/transaction identifiers, decision, risk result, correlation and event timestamp as supported by the existing contract; do not invent new fields or modify the schema under this task.
- Synthetic inputs are acceptable in automated tests and the future ATM simulator, provided they pass through the genuine business processing path. Distinguish simulated business activity from fabricated publication.
- Test that each published event is traceable to a committed evaluation and accurately represents its business decision. Assert no event is published for a rolled-back evaluation, and no unrelated dummy event is emitted by the outbox publisher.
- Maintain a documented mapping between source transaction, persisted evaluation, outbox row and Kafka event for troubleshooting and auditability. Avoid exposing credentials, full card numbers or unnecessary personal data.
- **Job-role alignment:** This task provides reliable event delivery for a Java banking integration platform. Later specifications will model ISO 8583 authorization, ATM device protocols and cash-device lifecycle events. Do not introduce proprietary Postilion SDK claims or ATM protocols in Task 05.
- **Future event candidates (not implemented in Task 05):** payment authorization requested/responded, cash dispense requested/completed/failed, and transaction reversal requested. Define exact names/contracts when implementing their owning specifications, rather than treating these examples as existing schemas.

## Source inspection findings (2026-11-12)
- `transaction-service/TransactionPublisher` previously generated random transactions on a schedule; it is now opt-in using `TRANSACTION_DEMO_PUBLISHER_ENABLED=true` (default false). This is a demonstration fixture, not an operational payment source.
- The authenticated REST `POST /api/v1/evaluations/assess` and Kafka `TransactionEventConsumer` both delegate to the actual `FraudEvaluationService.evaluate` business processing path.
- `FraudEvaluationService.evaluate` is transactional and already saves an evaluation plus `FraudEvaluationOutboxEntity`; the outbox repository currently offers only basic JPA persistence and `existsByEvaluationId`.
- `FraudEvaluationEventPublisher` still implements direct asynchronous Kafka sending, but a durable claim/publish/ack/retry worker has not been verified. Do not claim full outbox delivery guarantees yet.
- Existing synthetic publisher tests exercise event field construction; no Task 05 CI or integration test result has yet been recorded.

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
- Business authenticity: committed evaluation -> outbox -> Kafka payload contains the same real transaction/evaluation identity and fraud outcome; no dummy production event publication; synthetic test inputs exercise the genuine processing path.
- Broker acknowledgement and database status update: success only after acknowledged send; ambiguous failure may redeliver but must not lose an event.
- Concurrent publishers: a pending row is not simultaneously claimed by multiple workers.
- Restart/lease expiry: interrupted work becomes eligible for retry.
- Backoff/exhaustion behaviour and operational visibility are verified.
- Existing fraud-service tests, Maven `verify` and >=80% JaCoCo line gate continue to pass.

## Evidence and acceptance
- [x] Existing persistence and publication path inspected and documented (source inspection; not runtime verification).
- [ ] Outbox table/entity and atomic evaluation write implemented.
- [ ] Kafka publisher, retry and recovery implemented.
- [ ] Existing Kafka topic, key and Avro contract preserved.
- [ ] Business-event authenticity verified: published event maps to a committed real evaluation, with no dummy production publisher and with decision/correlation fidelity.
- [ ] Unit and PostgreSQL/Kafka integration tests executed with results recorded.
- [ ] Full Maven verify and coverage gate passed.
- [ ] No unverified exactly-once or production-ready claims.
- [ ] PR #1 remains unmerged pending explicit test confirmation and approval.

## Execution note
Task 05 is developed on a separate branch based on Task 04, so it can proceed without merging PR #1. Before opening a Task 05 PR against `main`, account for the Task 04 dependency to avoid an unintended combined diff.


## Accelerated delivery boundary (2–3 days / 12–20 engineering hours)
- Prioritise a verified ATM-to-fraud-evaluation vertical slice across Specs 05–09, rather than claiming all future specifications complete.
- Spec 05 P0: synthetic scheduled transaction publisher disabled by default; genuine REST/Kafka evaluation paths; committed evaluation/outbox fidelity; bounded retry and at-least-once Kafka delivery. Do not bypass tests for atomicity and business-event fidelity.
- Time-box outbox hardening to 3–4 hours. If transaction-held Kafka acknowledgement creates unacceptable lock duration, use a narrow claim/lease improvement; document any remaining throughput limitation.
- Follow-on minimal scope: ISO 8583 authorization request/response, headless ATM withdrawal simulation, fraud decision integration, duplicate detection and one failure/reversal scenario. Do not implement proprietary Postilion SDK or NDC/Diebold protocols without access to actual contracts.
- Acceptance evidence: focused automated tests and CI, one successful withdrawal, one fraud decline, one failure/reversal, and reproducible demo instructions. Do not represent simulated payment authorization as real issuer authorization or fraud APPROVED as sufficient evidence of available funds.
- Defer advanced rule lifecycle, broad operational dashboards, full production-hardening suites and extended portfolio polish; retain their specifications as future work.
- No autonomous merge of PR #1 or any Spec 05 PR.
