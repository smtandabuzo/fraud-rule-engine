# Spec 05 — Transactional Outbox Test Case Catalogue

**Scope:** Test cases currently implemented in the repository, plus explicitly identified gaps.  
**Related:** [Specification](05-transactional-outbox.md) · [CI evidence register](05-transactional-outbox-test-evidence.md)

**Conventions:** Each case has a stable TC-05 identifier. Preconditions and steps describe the actual automated test, not manual procedures. Results are marked PASS only when supported by an executed CI run. Synthetic identifiers and data are test fixtures, not production records.

## TC-05-001 — Committed evaluation creates one matching pending outbox event

- **Requirement:** Atomic business outcome and publication intent.
- **Automation:** `FraudServiceIntegrationTest.assess_committedEvaluationCreatesMatchingPendingOutboxRow`.
- **Preconditions:** Spring Boot test context, PostgreSQL and Redis Testcontainers; scheduled outbox worker disabled; valid test API key.
- **Input:** Authenticated `POST /api/v1/evaluations/assess` with synthetic transaction ID `itg-outbox-001`.
- **Steps:** Submit request; find evaluation by transaction ID; retrieve matching outbox rows; compare evaluation ID, transaction/customer IDs, decision, risk score and evaluation timestamp.
- **Expected:** HTTP 201; exactly one matching outbox row; `PENDING`, attempts 0, fields equal persisted evaluation.
- **Observed:** PASS — [CI #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865), integration suite 5 passed / 0 failed / 0 skipped.

## TC-05-002 — Duplicate assessment does not create another logical outbox event

- **Requirement:** Transaction idempotency and outbox uniqueness.
- **Automation:** `FraudServiceIntegrationTest.assess_duplicateTransactionId_returns409`.
- **Preconditions:** Same PostgreSQL integration context and valid test API key.
- **Input:** Two authenticated assessments using `itg-dup-001`.
- **Steps:** Submit first request; repeat same transaction ID; query matching outbox rows.
- **Expected:** Second response HTTP 409; exactly one outbox row.
- **Observed:** PASS — [CI #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865).

## TC-05-003 — Rolled-back transaction persists neither evaluation nor outbox

- **Requirement:** Transactional atomicity on rollback.
- **Automation:** `FraudServiceIntegrationTest.rolledBackEvaluationAndOutboxAreBothAbsent`.
- **Preconditions:** PostgreSQL Testcontainer; Spring `TransactionTemplate`; synthetic unique transaction/evaluation IDs.
- **Steps:** Start transaction; `saveAndFlush` evaluation; `saveAndFlush` matching outbox; set rollback-only; query both repositories after transaction.
- **Expected:** No evaluation or outbox record with the test transaction ID.
- **Observed:** PASS — [CI #125](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43399704895), integration suite 6 passed / 0 failed / 0 skipped.
- **Boundary:** Direct database transaction rollback; does not inject an exception into the production evaluation service.

## TC-05-004 — Kafka acknowledgement marks outbox event published

- **Requirement:** Status advances only after acknowledged send; event identity fidelity.
- **Automation:** `FraudEvaluationOutboxWorkerTest.acknowledgedEventIsMarkedPublished`.
- **Preconditions:** Mock outbox repository and KafkaTemplate; in-memory synthetic outbox entity; synchronous transaction callback stub.
- **Steps:** Repository returns due event; Kafka send future completes successfully; invoke worker.
- **Expected:** Row status `PUBLISHED`; Kafka send uses existing topic, transaction key and matching evaluation ID/transaction ID/risk score.
- **Observed:** PASS — [CI #123](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43395843786).
- **Boundary:** Mock Kafka acknowledgement, not real broker integration.

## TC-05-005 — Failed Kafka send retains pending row and schedules retry

- **Requirement:** No lost publication intent; bounded retry metadata.
- **Automation:** `FraudEvaluationOutboxWorkerTest.failedKafkaAcknowledgementRetainsPendingRowForRetry`.
- **Preconditions:** Mock KafkaTemplate returns exceptionally completed future.
- **Steps:** Invoke worker on synthetic due outbox row; inspect in-memory entity.
- **Expected:** `PENDING`; attempts 1; published timestamp null; next attempt later than current time.
- **Observed:** PASS — [CI #123](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43395843786).
- **Boundary:** Does not exercise a real broker outage or database commit of retry metadata.

## TC-05-006 — Simulated broker recovery publishes pending event

- **Requirement:** Retriable publication after transient failure.
- **Automation:** `FraudEvaluationOutboxWorkerTest.pendingEventPublishesAfterBrokerRecovers`.
- **Preconditions:** Mock Kafka send first fails, then succeeds; repository mock returns same row on next invocation.
- **Steps:** Run worker twice; inspect attempts/status; verify two sends.
- **Expected:** First attempt remains `PENDING` with attempts 1; second marks `PUBLISHED` and sets published timestamp.
- **Observed:** PASS — [CI #123](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43395843786).
- **Boundary:** Second repository claim is simulated; does not wait for real retry time or restart Kafka.

## TC-05-007 — Concurrent PostgreSQL claims skip locked row

- **Requirement:** Competing publishers cannot claim the same row while locked.
- **Automation:** `FraudServiceIntegrationTest.concurrentOutboxClaimsSkipRowsLockedByAnotherTransaction`.
- **Preconditions:** PostgreSQL Testcontainer; pending outbox row created through authenticated REST assessment; two executor threads and separate Spring transactions.
- **Steps:** First transaction claims due rows using `lockDue` and holds lock; second transaction invokes `lockDue` while first is open; release first transaction.
- **Expected:** First claim contains target transaction; second claim excludes it without waiting for first to release.
- **Observed:** PASS — [CI #126](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43400717920), integration suite 7 passed / 0 failed / 0 skipped.
- **Boundary:** Verifies repository locking, not two full publisher processes sending to Kafka.

## Unverified cases (do not mark PASS)

| ID | Scenario | Required evidence | Status |
| --- | --- | --- | --- |
| TC-05-008 | Real Kafka broker unavailable then restored | `FraudServiceIntegrationTest.pendingOutboxEventPublishesToRealKafkaAfterUnavailableBroker`: create committed REST evaluation/outbox; fail publication against unreachable bootstrap; verify persisted PENDING and attempts; start Kafka Testcontainer; advance retry eligibility; publish and consume matching Avro event; verify PUBLISHED | PASS — CI #138, integration suite 8 tests, 0 failed, 0 skipped |
| TC-05-009 | Kafka acknowledged but DB transaction rolled back | `FraudServiceIntegrationTest.acknowledgedKafkaEventIsReplayedWhenDatabaseCommitRollsBack`: publish against real Kafka inside outer transaction, roll back database status, republish pending row, consume and assert two copies with same evaluation ID | PASS — CI #145; no actual process restart or consumer deduplication |
| TC-05-010 | Backoff bounds, jitter and operational metrics | Deterministic retry tests and verified observability outputs | NOT VERIFIED |
| TC-05-011 | MS Conductor end-to-end flow | Reproducible local run and recorded evidence from user environment | NOT VERIFIED |

**TC-05-008 limitation:** This test models broker unavailability with an unreachable bootstrap address, then starts a real broker for recovery. It does not stop/restart the same broker or restart the application process. It uses a mock Schema Registry URL with a real Kafka broker. Verified in [CI #138](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43404742438); no same-broker or application-process restart was tested.

**TC-05-009 boundary:** This deliberately simulates the Kafka-acknowledged/DB-uncommitted window using transaction rollback, not a process crash. Two Kafka records are expected: the delivery guarantee is at-least-once, not exactly-once. A process-restart and downstream idempotency test remain future work.

## Execution summary

- [CI #145](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43405666657): all four jobs passed; fraud-service 256 tests (0 failures/errors, 1 skipped); integration suite 9 tests (0 failures/errors/skips). TC-05-009 passed with synthetic rollback and real Kafka; process restart and downstream deduplication remain open.

- [CI #138](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43404742438): four CI jobs passed; fraud-service 255 tests, 0 failures, 0 errors, 1 skipped; integration suite 8 tests, all passed.

- [CI #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865): four jobs passed; fraud-service 252 tests, 0 failures, 1 skipped.
- [CI #125](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43399704895): four jobs passed; fraud-service 253 tests, 0 failures, 1 skipped.
- [CI #126](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43400717920): four jobs passed; fraud-service 254 tests, 0 failures, 1 skipped.
- The skipped broker-verification test requires broker configuration; a green build does not prove Pact Broker verification.
- GitHub Actions Surefire/JaCoCo/Pact artifacts currently expire after 30 days. Preserve this version-controlled summary, but consult logs/XML artifacts for full per-test execution detail while available.

### Consumer replay idempotency — pending CI

`FraudServiceIntegrationTest.replayedTransactionReceivedCreatesOnlyOneEvaluationAndOneOutboxRow` invokes the actual `TransactionEventConsumer` twice with identical synthetic `TransactionReceived` payload and distinct offsets. PostgreSQL must contain exactly one evaluation and one outbox row. **PASS — [CI #152](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43407108391): 10 integration tests, 0 failures, 0 skips.** This covers the *incoming transaction.received* consumer, not a downstream consumer of `fraud.evaluation.completed`; the latter remains unverified.

- [CI #152](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43407108391): all four jobs passed; fraud-service 257 tests, 0 failures/errors, 1 skipped. Incoming consumer replay idempotency integration test passed (10 integration tests, 0 failures/errors/skips).

### Live Kafka listener duplicate-delivery test (CI pending)

`FraudServiceIntegrationTest.duplicateKafkaRecordsThroughLiveListenerPersistOnlyOneEvaluation` starts a real Kafka Testcontainer and a Spring `KafkaMessageListenerContainer`, publishes two identical `TransactionReceived` Avro records and asserts one persisted evaluation and one outbox row. **PASS — [CI #159](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43408419196): 11 integration tests, 0 failures/errors/skips.** This uses a dedicated listener container with the production listener method; it does not exercise the production `@KafkaListener` container factory or downstream `FraudEvaluationCompleted` consumer. It verifies duplicate messages, not broker redelivery of an unacknowledged offset.

- **CI #159 (verified):** [GitHub Actions run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43408419196) completed successfully across backend, PIT, frontend and Terraform jobs. Fraud-service: **258 tests, 0 failures, 0 errors, 1 skipped**. `FraudServiceIntegrationTest`: **11 tests, 0 failures, 0 errors, 0 skipped**. Live Kafka duplicate-message test passed. This does not prove application restart, uncommitted-offset redelivery or downstream completed-event deduplication.

### Uncommitted Kafka offset restart test (CI pending)

`FraudServiceIntegrationTest.uncommittedKafkaOffsetIsRedeliveredAfterListenerContainerRestart` publishes one real Avro `TransactionReceived` record, processes it through a manual-ack listener without acknowledging its offset, stops that container and starts a second consumer in the same group. It expects replay and verifies PostgreSQL retains exactly one evaluation and one outbox row. **PASS — [CI #166](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43409176135): 12 integration tests, 0 failures/errors/skips.** This restarts listener containers within the test JVM, **not** the entire application process; no downstream `FraudEvaluationCompleted` consumer is tested.

- **CI #166 verified:** [GitHub Actions run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43409176135) passed all four jobs (backend/coverage, PIT, frontend, Terraform). Fraud-service **259 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **12 tests, 0 failures, 0 errors, 0 skipped**. Uncommitted Kafka offset replay after listener-container restart passed against real Kafka and PostgreSQL. Full application-process restart and downstream `FraudEvaluationCompleted` consumer deduplication remain unverified.

### Outbox observability (historical implementation note; verified by CI #189 below)

Added Micrometer counters `fraud.outbox.published` (Kafka-acknowledged send attempts) and `fraud.outbox.failed` (deferred attempts), and a `fraud.outbox.pending` gauge backed by PostgreSQL pending-row count. No PII/high-cardinality metric labels. **CI verification pending; no dedicated metric assertion test yet.** Published counter is incremented after Kafka acknowledgement but before PostgreSQL transaction commit, so it may include a send whose status transaction later rolls back; it is not a count of committed `PUBLISHED` rows. Restart/process recovery is not newly tested by these metrics.

### Final Spec 05 acceptance tests — historical pre-CI note (superseded below)

Added focused unit assertions for outbox publication/failure counters, PostgreSQL-backed pending gauge, absence of high-cardinality metric tags, and bounded exponential retry intervals (including the 300-second cap). `FraudEvaluationOutboxWorkerTest` and `FraudEvaluationOutboxMetricsTest` updated. **Implemented, not yet CI-verified.** Prior CI #180 remains the last confirmed green baseline. Existing full-JVM restart and downstream completed-event deduplication limitations remain deferred; do not mark Spec 05 closed until these new tests pass and acceptance checklist is reconciled.

### Final Spec 05 CI verification — #189 (2026-11-13)

[CI #189](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43412889345) **PASS**: all four jobs (backend/tests/coverage, PIT, frontend, Terraform). Fraud-service **261 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **12 tests, 0 failures, 0 errors, 0 skipped**. Focused outbox metric counter/gauge/tag tests and bounded exponential retry/backoff assertions passed. Earlier notes saying CI or metrics assertions were pending are historical and superseded by this result. No full JVM restart or downstream completed-event deduplication test was added; no exactly-once or production-readiness claim. Core P0 scope verified, user acceptance and PR merge remain separate.

## TC-05-013 — Pending outbox recovery after abrupt application JVM termination (PLANNED)

- **Objective:** Close the explicitly deferred full-process restart verification gap without conflating it with TC-05-008 broker recovery or the same-JVM listener-container restart test.
- **Shared infrastructure:** Reuse the test-only child-JVM launcher, durable PostgreSQL container, forced-process termination and fresh-JVM restart approach being developed for Spec 06 TC-06-022. The failure-point adapter and assertions are **Spec 05-specific**; an HTTP response pause alone does not prove outbox publication recovery.
- **Steps:** Start a child service with outbox publishing intentionally disabled or safely paused; submit a real synthetic evaluation; verify committed evaluation and PENDING outbox row from an independent PostgreSQL connection; kill the entire child JVM; restart a fresh child JVM against the same database and a real Kafka broker with outbox publishing enabled; await a matching Avro `FraudEvaluationCompleted` event; verify event correlation/decision and durable `PUBLISHED` status; assert one evaluation and one outbox row.
- **Expected:** Committed business data survives abrupt process termination; pending publication is recovered; the event represents the original evaluation; no duplicate database business rows.
- **Limitations:** This does **not** prove exactly-once Kafka delivery, downstream consumer deduplication, or recovery of the Kafka-acknowledged/DB-status-uncommitted window. That second window needs a distinct controlled failure test.
- **Status:** **PLANNED / NOT IMPLEMENTED / NO CI EVIDENCE.** No production fault-injection endpoint. The Spec 06 child-JVM helper is currently under CI correction and is not yet a completed shared harness. Do not mark Spec 05 fully closed on this basis.

### TC-05-013 implementation checkpoint — full JVM restart (2026-11-14)

Added `OutboxJvmRestartRecoveryIntegrationTest` (commits `05880ca7059ab3e13cd7701829e84b5dbaff5ab3` and `66979f61aa03970a44f4b70d287e324b96e048c2`). It reuses the test-classpath-only `AuthorizationCrashTestServer` launcher and HTTP readiness marker, with independent PostgreSQL/Redis/Kafka Testcontainers. A real authenticated evaluation REST request commits one evaluation and PENDING outbox row with publisher disabled. The parent forcibly kills the entire child JVM, then starts a new JVM with Hibernate `validate` and outbox publisher enabled. The test consumes the authoritative `FraudEvaluationCompleted` Avro event from the real Kafka broker (decoding Confluent wire framing), compares transaction/evaluation IDs, decision and risk score against the committed outbox snapshot, waits for durable `PUBLISHED` status, and checks that no duplicate evaluation/outbox rows exist.

**Status: IMPLEMENTED / CI PENDING.** No successful CI result is claimed. This tests pending-row publication recovery, **not** Kafka-acknowledged-but-DB-commit-failed duplication, downstream consumer deduplication or exactly-once delivery. The shared test launcher remains test-only and no production crash endpoint is added.

### TC-05-013 verified outcome — CI #316 (2026-11-14)

**PASS — [CI #316](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43572035394), commit `b006f86f5332f91089919047541f4419d03fd53c`.** `OutboxJvmRestartRecoveryIntegrationTest`: 1 test, 0 failures/errors/skips; backend 307 tests, 0 failures, 0 errors, 1 skipped; coverage, frontend and Terraform passed. Full JVM death followed by new-JVM pending-outbox publication on real Kafka, authentic Avro field correlation, committed `PUBLISHED` state and no duplicate business rows are verified. Earlier PLANNED/CI PENDING text is historical and superseded. The Kafka-ack-before-DB-status-commit crash window, downstream consumer deduplication and exactly-once semantics remain **unverified**.

## TC-05-014 — Kafka acknowledgement followed by JVM death before PostgreSQL status commit

- **Objective:** Demonstrate the documented at-least-once duplication window when Kafka has accepted an authentic `FraudEvaluationCompleted` event but the outbox `PUBLISHED` transition remains uncommitted.
- **Test-only boundary:** `OutboxAckBeforeCommitPauseConfiguration` wraps the real outbox worker's transaction and pauses only after the worker's acknowledged-publication counter advances, before the transaction returns/commits. The parent kills the child JVM at that marker. No production fault injection is added.
- **Expected:** First Kafka event is durable, outbox row remains `PENDING` in PostgreSQL, restart republishes an event with the same evaluation ID and transaction key, `PUBLISHED` eventually commits, and evaluation/outbox table counts remain one each. Duplicate Kafka messages are **allowed and expected**; no exactly-once or downstream deduplication claim.
- **Implementation:** `OutboxAckBeforeCommitJvmCrashIntegrationTest` plus test-only transaction configuration; first pass committed on 2026-11-14.
- **Status:** **IMPLEMENTED / CI PENDING.** CI #321 exposed a child-server Java source newline compilation issue, corrected in `ab680b60`. No green CI evidence for TC-05-014 yet. Keep TC-05-013 CI #316 PASS independent.

### TC-05-014 CI failure history and acceptance gate (2026-11-14)

- CI #320 **PASS** covered only the initial fixture commit; it did not execute TC-05-014.
- CI #321, #322, #323, #324 and #325 **FAILED during Java test compilation**, before this test could run. Root cause: a literal `\\n` in the `SpringApplicationBuilder` constructor in `AuthorizationCrashTestServer.java` line 28. Attempted correction `ab680b60` was insufficient; `b65b7888` replaced the literal with a real newline.
- CI #326 was **in progress** at the time of this documentation update. Do not treat successful frontend/Terraform jobs as proof of backend acceptance.
- **Required evidence:** two authentic matching Kafka events (one before crash, one after restart), a committed PENDING row visible before the kill, one durable PUBLISHED row after recovery, and one evaluation/outbox database row. A test that times out, cannot start the child, or cannot observe the pre-commit marker is **not** a pass.
- **Current status:** **IMPLEMENTED / CI PENDING**. No exactly-once or downstream deduplication claim.

### TC-05-014 verified outcome — CI #328 (2026-11-14)

**PASS / CI VERIFIED.** [CI #328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924), exact commit `e0b9e3d5f7ca7c6cfe5ce07ae31fe46cde5d7c0b`: `OutboxAckBeforeCommitJvmCrashIntegrationTest` 1 test, 0 failures/errors/skips, 59.56 s; backend 308 tests, 0 failures/errors, 1 skipped; backend coverage, frontend and Terraform passed. The test observes Kafka acknowledgement before PostgreSQL outbox status commit, kills the JVM, restarts it, observes at least two correlated authentic Avro events, verifies durable `PUBLISHED` status and exactly one evaluation/outbox row. CI #326 and #327 also passed after the literal-newline fix. Prior CI-pending statements are superseded. **At-least-once Kafka publication verified; downstream deduplication and exactly-once processing remain unverified.**

## Closure and ownership reconciliation (2026-11-14)

**Spec 05 publisher acceptance:** TC-05-013 (pending row / JVM restart) and TC-05-014 (Kafka ack / DB commit crash) are **PASS / CI VERIFIED**. [CI #328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924) reports 308 backend tests, 0 failures/errors, 1 skipped. Earlier PLANNED, CI PENDING and failed-compilation entries remain historical audit records and are superseded by their later verified outcomes.

**Explicit boundary:** the outbox guarantees durable **at-least-once** publication and stable logical event identity, **not** deduplication of Kafka messages or downstream effects. `FraudEvaluationCompleted.evaluationId` identifies the logical event; the transaction key remains the Kafka key. Duplicate Kafka deliveries observed by TC-05-014 are expected.

**Downstream-owned follow-on acceptance scenarios (NOT Spec 05 test failures):** (a) first delivery applies one business effect and durably records processed evaluation ID; (b) replay of the same evaluation ID causes no additional effect; (c) consumer JVM restart and offset redelivery still produce one effect; (d) concurrent duplicate deliveries do not race into two effects; (e) a crash between business-effect persistence and Kafka offset acknowledgement replays safely; (f) external side effects have an explicit idempotency/recovery strategy. The future consumer-owning specification must name the service, storage/transaction boundary and actual automated test identifiers before marking these PASS.

**Disposition:** Spec 05 P0 publication tests technically complete; downstream consumer deduplication assigned to consumer owner. Deferred operational hardening remains documented. User acceptance and PR merge are **not** implied.

## Spec 05 operational hardening cases — implementation checkpoint (2026-11-14)

### TC-05-015 — Exhausted retry attempts move to durable terminal state

- **Requirement:** A bounded retry policy must not silently discard events or retry indefinitely. `DEAD_LETTER` records are retained for operator inspection and must not be selected by `lockDue`.
- **Implementation:** `FraudEvaluationOutboxEntity.markDeadLetter`, `FraudEvaluationOutboxWorker.maxAttempts` (default 20; `FRAUD_OUTBOX_MAX_ATTEMPTS`), `fraud.outbox.exhausted` counter and `fraud.outbox.dead.letter` gauge.
- **Automated test:** `FraudEvaluationOutboxWorkerTest.exhaustedAttemptsMoveRowToTerminalDeadLetterState` exercises two consecutive failed sends with threshold 2, checks attempts, `DEAD_LETTER` status, no published timestamp and exhaustion metric.
- **Status:** IMPLEMENTED / CI PENDING. Test is unit-level; a PostgreSQL integration test and operator-authorised replay procedure remain required before production deployment. Dead-letter status does **not** mean a separate Kafka DLQ topic is used.

### TC-05-016 — Publication counters respect database commit boundary

- **Requirement:** Distinguish Kafka broker acknowledgements from committed PostgreSQL publication status.
- **Implementation:** `fraud.outbox.acknowledged` increments after broker acknowledgement; `fraud.outbox.published` increments via Spring transaction `afterCommit` callback. The test-only TC-05-014 crash marker follows the acknowledgement counter.
- **Automated test:** `FraudEvaluationOutboxMetricsTest` checks distinct counters; existing TC-05-014 integration test protects pre-commit crash boundary.
- **Status:** IMPLEMENTED / CI PENDING. A focused rollback metric assertion should additionally verify no committed-publication increment after database rollback.

### TC-05-017 — Claim/lease isolation and bounded database lock duration

- **Requirement:** Do not hold a PostgreSQL row lock for the entire Kafka acknowledgement timeout while preserving safe concurrent claims and process-death recovery.
- **Status:** DESIGN/IMPLEMENTATION PENDING. Requires a persisted lease owner/expiry or equivalent fenced claim protocol, lease expiry recovery, concurrent publisher integration tests and production schema migration review. **Do not claim this is resolved by smaller batches or a lower Kafka timeout.**

### TC-05-018 — Production readiness and operator recovery

- **Requirement:** Reviewed deployment migration, schema validation, alerts for pending age/dead-letter count, operator-controlled replay, access control, load/soak and restart drills, and rollback procedures.
- **Status:** NOT VERIFIED. The independent SQL schema in `docs/sql/06-independent-test-schema.sql` is a test fixture, not a production migration.

### TC-05-017 implementation checkpoint — initial lease persistence (2026-11-14)

- Added nullable `claim_token` (UUID) and `lease_expires_at` (timestamp) to the outbox JPA entity, with `claim` and `clearClaim` transitions. Terminal and published transitions clear lease metadata. Claiming an active unexpired lease is rejected by the entity.
- Updated the repository due-row query to select expired `IN_FLIGHT` leases as well as due `PENDING` rows, and updated the independent PostgreSQL test schema fixture.
- Added `FraudEvaluationOutboxLeaseStateTest` covering initial claim, active-lease refusal, expired-lease replacement and terminal state cleanup.
- **STATUS: PARTIAL IMPLEMENTATION / CI PENDING.** The worker still uses the original transaction-held Kafka send and has **not** yet been changed to commit the claim before Kafka I/O or to perform token-fenced finalisation. The new columns alone do not reduce database lock duration. No lease concurrency, crash, or production migration acceptance is claimed.

### TC-05-017 worker implementation checkpoint — opt-in lease publisher (2026-11-14)

- Added `FraudEvaluationOutboxLeasePublisher`: claim transaction commits `IN_FLIGHT` and unique token; Kafka I/O occurs after claim commit; finalisation/failure uses a separate transaction with a pessimistic row lock and exact token comparison. Expired leases can be reclaimed via repository due query.
- Added mutually exclusive publisher conditions and `FRAUD_OUTBOX_LEASE_ENABLED=false` default. **Do not enable the new publisher yet**: the independent test schema has lease fields but a reviewed production migration has not been created.
- **Status: IMPLEMENTED PROTOTYPE / CI PENDING / NOT ACCEPTED.** No real concurrent publisher/lease-expiry/crash/soak acceptance tests have yet passed for the new worker. The old worker remains default. TC-05-013/014 currently target the old worker's transaction boundary and must be adapted or supplemented for the lease publisher.
- **Safety checks still required:** lease duration relative to batch size and ack timeout; claim token fencing under race; committed retry/dead-letter transitions; consumer-owned deduplication; pending-age monitoring; production migration and operational sign-off.

## Spec 05 scope freeze and CI reconciliation — 2026-11-14

**Latest CI:** [#380](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43639919494) PASS at `15788084a7963e8c9cb903699109233b772a00bd`; #375–#379 PASS. #374 FAILED at an earlier test revision; later green runs supersede it. Original full-JVM outbox scenarios TC-05-013/014 were verified by [#328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924). The new lease-publisher unit tests passing in CI do not prove real concurrent PostgreSQL claims or new-mode crash recovery.

| Case | Current disposition |
| --- | --- |
| TC-05-013 / TC-05-014 | PASS / CI VERIFIED for default outbox worker |
| TC-05-015 | Implementation and unit tests committed; PostgreSQL exhaustion and authorised replay validation DEFERRED |
| TC-05-016 | Separate ack/committed metrics implemented and regression CI green; focused rollback-specific integration proof DEFERRED |
| TC-05-017 | Opt-in lease prototype and unit tests committed, disabled by default; multi-instance PostgreSQL/Kafka/crash acceptance DEFERRED |
| TC-05-018 | Runbook, age metric and review-only migration proposal committed; operational approval/deployment/replay/load tests DEFERRED |

**Decision:** Freeze Spec 05 scope and continue Spec 06. Do not introduce more Spec 05 scenarios unless a CI regression compromises default P0 behaviour. Keep all deferred cases discoverable for a later hardening phase. No user-approved PR #3 merge.
## Merged Spec 05 core P0 closure — 2026-11-14

**Disposition: CLOSED for the scope merged in PR #2** (merge commit `4b1b0cd14abeeab53534cf844a9c067c20f9d2b2`, 2026-11-13). Existing core P0 catalogue entries are supported by the pre-merge CI #189 and final PR-head CI #193; prior 'unmerged' or 'pending acceptance' notes are historical, not current merge status. This closure does **not** mark deferred tests PASS.

**Branch-sensitive traceability:** TC-05-013 and TC-05-014 were later verified in CI #316/#328 on `spec/06-iso8583-authorization`, after PR #2 merged; they are additional branch evidence, not part of the merged commit. TC-05-015 (terminal retry), TC-05-016 (post-commit metrics), TC-05-017 (experimental lease publisher) and TC-05-018 (operational readiness) are deferred or partially verified **on that later branch**, not required for core P0 closure and not automatically incorporated into `main`.

**Ownership:** `FraudEvaluationCompleted` delivery is at-least-once. A consuming service—not the outbox publisher—owns deduplication and atomic idempotent effects. Do not create duplicate TC-05 tests in Specs 06+; test only new authorization/consumer boundaries under their owning specifications.
