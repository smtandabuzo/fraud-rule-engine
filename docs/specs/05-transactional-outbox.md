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

## Follow-up verification — TC-05-013 (2026-11-14)

[CI #316](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43572035394) **PASS**, commit `b006f86f5332f91089919047541f4419d03fd53c`: the full-process JVM restart test `OutboxJvmRestartRecoveryIntegrationTest` passed (1/1). The complete backend suite reported 307 tests, 0 failures, 0 errors, 1 skipped; coverage, frontend and Terraform passed. A real committed REST evaluation and PENDING outbox record survived forced JVM termination, then a fresh JVM published the matching Avro business event to Kafka and committed PUBLISHED status without duplicate database business rows. The earlier “no full JVM restart test” limitation is superseded **only for pending-row recovery**.

**Still deferred:** deterministic process death after Kafka acknowledgement but before database status commit; downstream consumer deduplication; exactly-once guarantees; terminal retry exhaustion/DLQ; long-held database locks during Kafka acknowledgement; publication counter's pre-commit increment; production operational/migration readiness. Core P0 plus TC-05-013 evidence is verified, but formal user acceptance and PR merge remain separate.

## TC-05-014 final crash-window verification — 2026-11-14

[CI #328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924) **PASS** at `e0b9e3d5f7ca7c6cfe5ce07ae31fe46cde5d7c0b`. The test-only `OutboxAckBeforeCommitJvmCrashIntegrationTest` passed (1/1; 59.56 s); backend suite 308 tests, 0 failures, 0 errors, 1 skipped; backend/coverage, frontend and Terraform succeeded. Together with TC-05-013, both the pending-row JVM restart and the Kafka-acknowledged-before-DB-status-commit JVM crash windows have CI evidence. The latter demonstrates **duplicate Kafka delivery with a stable evaluation identity**, not exactly-once semantics. Earlier deferral of this particular crash-window test is superseded.

**Remaining operational limits:** no downstream completed-event consumer deduplication verification, no terminal retry exhaustion/DLQ, database locks held during Kafka acknowledgement, pre-commit publication metric increments, and no full production operational/migration readiness assessment. Core P0 and both JVM crash scenarios are verified; final user acceptance and merge remain separate.

## Spec 05 closure reconciliation — producer/consumer responsibility (2026-11-14)

**Decision:** Spec 05 owns **durable, at-least-once publication** of authentic `FraudEvaluationCompleted` events. **The service consuming those events owns deduplication and idempotent business effects.** Duplicate Kafka deliveries are an expected and tested consequence of the acknowledged-send / uncommitted-database-status crash window (TC-05-014). No exactly-once end-to-end guarantee is implied.

| Responsibility | Owning boundary | Verification / disposition |
| --- | --- | --- |
| Atomically commit fraud evaluation and one logical outbox row | Fraud service / Spec 05 | Verified in existing atomicity/idempotency tests |
| Publish authentic Avro event with stable transaction key and evaluation ID | Fraud service / Spec 05 | Verified in integration tests and TC-05-013/014 |
| Recover PENDING rows after process death | Fraud service / Spec 05 | TC-05-013, CI #316 and #328 PASS |
| Retry when Kafka acknowledged but DB PUBLISHED commit was lost | Fraud service / Spec 05 | TC-05-014, CI #328 PASS; duplicate Kafka records expected |
| Prevent duplicate downstream state changes, external calls, notifications or ledger effects | **Each consuming service** | **Not implemented/verified in Spec 05.** Require a stable event identifier (evaluation ID for this contract), durable processed-event tracking or equivalent idempotent write, and atomic coupling of deduplication to the consumer's business effect |
| Verify replay, concurrency and restart behaviour of the consuming service | **Consumer-owning specification** | **Follow-on acceptance tests required**; not a Spec 05 publication blocker |
| Terminal retry exhaustion/DLQ, transaction-held locks, pre-commit metric semantics and production readiness | Fraud-service operational hardening | Deferred and documented; no production-ready claim |

**Consumer contract for future implementation:** use the existing `FraudEvaluationCompleted.evaluationId` as the logical event identity, not Kafka offset, partition or delivery timestamp; preserve the existing Avro schema. On redelivery, a consumer must avoid applying the same evaluation outcome twice, including after consumer process restart and concurrent delivery. Where consumer effects involve a database, record the processed identity and apply the effect atomically; where effects involve external systems, use a documented idempotency mechanism and failure recovery. Verify duplicate delivery using TC-05-014's at-least-once scenario as motivation, but write the tests in the **owning consumer specification**. Do not invent a consumer or imply one is implemented.

**Closure disposition:** Spec 05 **core P0 publication acceptance criteria are CI-verified and technically ready for user sign-off**, including both process crash windows. Consumer deduplication is an explicitly assigned downstream requirement, **not** an unfulfilled outbox guarantee. Operational hardening is deferred with stated limitations. Formal user acceptance and merging PR #3 remain separate; no automatic merge or production-readiness declaration.

## Operational hardening workstream — 2026-11-14 (IN PROGRESS)

The user requested completion of all previously deferred operational considerations. **Do not infer completion from implementation commits without CI and operational acceptance.**

1. **Terminal retry handling (TC-05-015):** configurable `fraud.outbox.max-attempts` (environment `FRAUD_OUTBOX_MAX_ATTEMPTS`, default 20), persisted terminal `DEAD_LETTER` status, retained `last_error`, `fraud.outbox.exhausted` counter and `fraud.outbox.dead.letter` gauge. This is a **database dead-letter state**, not a Kafka dead-letter topic. Pending rows remain eligible for bounded backoff until exhaustion. Implementation and unit test committed; CI pending. Replaying a terminal record requires a controlled, audited operator procedure; do not automatically requeue.
2. **Commit-aware metrics (TC-05-016):** `fraud.outbox.acknowledged` tracks broker-acknowledged send attempts, including attempts subsequently rolled back; `fraud.outbox.published` is now incremented only in a Spring `afterCommit` callback (or direct unit-test transaction stubs). The pre-commit crash fixture observes the acknowledged metric. CI pending; a real rollback metric assertion remains desirable.
3. **Database lock duration (TC-05-017):** **NOT IMPLEMENTED.** The current worker still holds `FOR UPDATE SKIP LOCKED` locks during Kafka acknowledgement. A correct replacement must persist a claim/lease in a short transaction, publish without holding row locks, then fence finalisation by owner/token; recover expired leases and test concurrent workers plus JVM crashes. Design and production schema review are required; a simple transaction split without claim fencing is unsafe.
4. **Production readiness (TC-05-018):** **NOT VERIFIED.** Complete a reviewed migration and rollback plan for existing data, Hibernate `validate` startup, deployment secret and network policy review, alert thresholds for PENDING age and DEAD_LETTER rows, controlled replay tooling with audit trail, Kafka failure/recovery drill, load/soak testing and operational sign-off. No production deployment or approval is claimed.

**Operator safety:** Never delete a dead-letter row to hide a failure. Investigate `last_error`, verify the destination broker/schema and whether an event may already have been delivered, and use an approved audited replay process preserving the original evaluation identity. Consumer deduplication remains consumer-owned. The independent Spec 06 schema file is a test fixture and must not be executed as an unreviewed production migration.

**Status:** Spec 05 P0 publisher acceptance remains CI-verified on #328; expanded operational-hardening acceptance remains **OPEN** until TC-05-015 through TC-05-018 are independently verified.

## Time-boxed Spec 05 disposition — 2026-11-14 (supersedes earlier hardening-open checkpoint)

**Decision:** Stop expanding Spec 05 and return to Spec 06 after stabilising the branch. The original/default outbox publisher has passed its core P0 recovery tests, including TC-05-013 and TC-05-014 on CI #328. Latest branch CI #380 ([run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43639919494), commit `15788084a7963e8c9cb903699109233b772a00bd`) **PASS** for the committed implementation and tests; #375–#379 also passed. These successes do **not** establish the new lease publisher's real multi-instance PostgreSQL/Kafka recovery guarantees.

**Default behaviour:** `FRAUD_OUTBOX_LEASE_ENABLED=false` preserves the previously verified legacy outbox worker. The opt-in `FraudEvaluationOutboxLeasePublisher` is an **experimental, unaccepted** implementation, not production-ready. Do not enable it in deployments without its separate acceptance suite and reviewed schema migration.

**Deferred by explicit scope decision:** TC-05-017 multi-instance claim/fencing and lease-expiry crash integration, database-clock alignment, stress/soak; TC-05-018 approved migration, operator-authorised replay tooling, rollout/rollback drills and operational sign-off. Unit-level lease tests and migration/runbook proposals remain as documented design evidence, not production acceptance. Consumer deduplication remains consumer-owned.

**Completion meaning:** Core P0 Spec 05 **technically verified and suitable to proceed to Spec 06**; expanded operational hardening **DEFERRED**, not passed. No exactly-once, production-readiness, or PR-merge claim. Prior historical paragraphs retain their original time-of-writing statuses and are superseded for current planning by this decision.
## Formal merged-baseline closure reconciliation — 2026-11-14 (authoritative current status)

**Status: CLOSED — accepted core P0 implementation on `main`; operational hardening explicitly excluded.** PR #2 was **merged** into `main` on 2026-11-13 at merge commit `4b1b0cd14abeeab53534cf844a9c067c20f9d2b2`. Historical paragraphs above saying PR #2 is unmerged, or that its merge is awaiting approval, describe an earlier checkpoint and are superseded by this section.

**Merged-scope evidence:** CI #189 (run 43412889345) verified the Spec 05 core P0 outbox tests and coverage before merge: atomic fraud evaluation/outbox persistence, authentic unchanged Avro publication, at-least-once broker-acknowledged retry, concurrency controls, rollback/recovery and metrics. PR #2 also records CI #193 (run 43418522804) as a passing final-head checkpoint. These are evidence for the merged core, **not** production-readiness certification.

**Post-merge evidence is separate:** TC-05-013 full-JVM pending-row recovery (CI #316) and TC-05-014 broker-acknowledged-before-status-commit JVM crash (CI #328) were developed and verified on the later `spec/06-iso8583-authorization` branch. They strengthen confidence but are **not represented as tests present in merge commit `4b1b0cd1`**. Likewise, TC-05-015–018 implementation/proposals on that branch are not part of the already-merged PR #2 baseline.

**Deferred follow-up (not closure blockers for the accepted P0 scope):** terminal dead-letter/authorised replay integration, committed-publication metric rollback proof, experimental opt-in lease publisher's multi-instance fencing/recovery and schema migration, and production operations/load/deployment approval. Lease mode remains disabled by default in the later branch and is not accepted for production. Each actual downstream `FraudEvaluationCompleted` consumer owns durable deduplication and idempotent business effects; Spec 05 provides **at-least-once**, not exactly-once, publication.

**Change-control rule:** preserve historical test records; carry later branch work forward through its own reviewed merge, without retroactively expanding PR #2. Spec 06 and later specifications must reuse the merged outbox and must not reimplement Spec 05 publication/recovery. Closure here applies to **core P0 only**; it does not close deferred operational-hardening acceptance or authorize deployment.
