# Task 05: Transactional Outbox for Fraud Evaluation Events

## Status
- Phase: **Core P0 scope verified / ready for user acceptance** (CI #189). Deferred operational hardening is documented below; PR #2 remains unmerged.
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

## Historical source inspection findings (2026-11-12; superseded by final verification below)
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
- [x] Outbox table/entity and atomic evaluation write implemented.
- [x] Kafka publisher, retry and recovery implemented.
- [x] Existing Kafka topic, key and Avro contract preserved.
- [x] Business-event authenticity verified: published event maps to a committed real evaluation, with no dummy production publisher and with decision/correlation fidelity.
- [x] Unit and PostgreSQL/Kafka integration tests executed with results recorded.
- [x] Full Maven verify and coverage gate passed.
- [x] No unverified exactly-once or production-ready claims.
- [x] PR #2 remains unmerged pending explicit user approval; no merge performed.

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

## Final verification and scope boundary — 2026-11-13

- [CI #189](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43412889345) **PASS**: backend build/tests/coverage, PIT mutation testing, frontend and Terraform. Fraud-service **261 tests, 0 failures, 0 errors, 1 skipped**; integration suite **12 tests, 0 failures, 0 errors, 0 skipped**.
- Focused tests verify Micrometer pending gauge, publication/failure counters, absence of high-cardinality metric tags, and exponential retry/backoff with a 300-second cap and jitter. Earlier CI evidence covers atomic rollback, real-Kafka recovery, ambiguous acknowledgement/rollback replay, concurrent SKIP LOCKED claims, duplicate transaction processing and Kafka offset redelivery. Consult the test evidence register for exact scenario boundaries.
- **Deferred/limited:** no full JVM restart test; no downstream completed-event consumer deduplication guarantee; no terminal retry exhaustion/dead-letter policy (pending records continue retrying at capped delay); worker holds database row locks while waiting for Kafka acknowledgement; publication counter increments before PostgreSQL transaction commit; persisted outbox reconstruction fields do not include every proposed serialized-payload metadata field. No exactly-once or production-ready claim.
- Core P0 scope is verified. User acceptance/closure and PR merge are separate decisions; PR #2 remains unmerged.


## Formal merged-baseline closure reconciliation — 2026-11-14 (authoritative current status)

**Status: CLOSED — accepted core P0 implementation on `main`; operational hardening explicitly excluded.** PR #2 was **merged** into `main` on 2026-11-13 at merge commit `4b1b0cd14abeeab53534cf844a9c067c20f9d2b2`. Historical paragraphs above saying PR #2 is unmerged, or that its merge is awaiting approval, describe an earlier checkpoint and are superseded by this section.

**Merged-scope evidence:** CI #189 (run 43412889345) verified the Spec 05 core P0 outbox tests and coverage before merge: atomic fraud evaluation/outbox persistence, authentic unchanged Avro publication, at-least-once broker-acknowledged retry, concurrency controls, rollback/recovery and metrics. PR #2 also records CI #193 (run 43418522804) as a passing final-head checkpoint. These are evidence for the merged core, **not** production-readiness certification.

**Post-merge evidence is separate:** TC-05-013 full-JVM pending-row recovery (CI #316) and TC-05-014 broker-acknowledged-before-status-commit JVM crash (CI #328) were developed and verified on the later `spec/06-iso8583-authorization` branch. They strengthen confidence but are **not represented as tests present in merge commit `4b1b0cd1`**. Likewise, TC-05-015–018 implementation/proposals on that branch are not part of the already-merged PR #2 baseline.

**Deferred follow-up (not closure blockers for the accepted P0 scope):** terminal dead-letter/authorised replay integration, committed-publication metric rollback proof, experimental opt-in lease publisher's multi-instance fencing/recovery and schema migration, and production operations/load/deployment approval. Lease mode remains disabled by default in the later branch and is not accepted for production. Each actual downstream `FraudEvaluationCompleted` consumer owns durable deduplication and idempotent business effects; Spec 05 provides **at-least-once**, not exactly-once, publication.

**Change-control rule:** preserve historical test records; carry later branch work forward through its own reviewed merge, without retroactively expanding PR #2. Spec 06 and later specifications must reuse the merged outbox and must not reimplement Spec 05 publication/recovery. Closure here applies to **core P0 only**; it does not close deferred operational-hardening acceptance or authorize deployment.
