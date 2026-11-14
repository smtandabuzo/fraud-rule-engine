# Spec 05 — Transactional Outbox Test Evidence Register

This register records **observed CI results**, not anticipated outcomes. Executable tests are the source of truth. GitHub Actions artifacts have 30-day retention; this version-controlled register preserves links and summary evidence after artifact expiry.

| Requirement / scenario | Executable test | CI evidence | Verified outcome |
| --- | --- | --- | --- |
| REST evaluation creates matching pending outbox row | `FraudServiceIntegrationTest.assess_committedEvaluationCreatesMatchingPendingOutboxRow` | [Run #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865) | PASS — suite 5 tests, 0 failed, 0 skipped |
| Duplicate transaction does not create second outbox row | `FraudServiceIntegrationTest.assess_duplicateTransactionId_returns409` | [Run #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865) | PASS — included in same suite |
| Rollback leaves neither evaluation nor outbox committed | `FraudServiceIntegrationTest.rolledBackEvaluationAndOutboxAreBothAbsent` | [Run #125](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43399704895) | PASS — suite 6 tests, 0 failed, 0 skipped |
| Worker publishes after Kafka acknowledgement | `FraudEvaluationOutboxWorkerTest` success scenario | [Run #123](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43395843786) | PASS — unit test; broker mocked |
| Kafka send failure retains pending row and schedules retry | `FraudEvaluationOutboxWorkerTest` failure scenario | [Run #123](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43395843786) | PASS — unit test; broker mocked |
| Simulated subsequent successful publication | `FraudEvaluationOutboxWorkerTest` recovery scenario | [Run #123](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43395843786) | PASS — unit test; broker mocked |
| Concurrent PostgreSQL row claims skip locked events | `FraudServiceIntegrationTest.concurrentOutboxClaimsSkipRowsLockedByAnotherTransaction` | [Run #126](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43400717920) | PASS — CI #126, integration suite 7 tests, 0 failed, 0 skipped |
| Real Kafka broker outage and recovery | `FraudServiceIntegrationTest.pendingOutboxEventPublishesToRealKafkaAfterUnavailableBroker` | Awaiting CI | PASS — [CI #138](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43404742438); 8 integration tests, 0 failures/skips; no same-broker restart |
| Kafka acknowledgement followed by PostgreSQL rollback and replay | `FraudServiceIntegrationTest.acknowledgedKafkaEventIsReplayedWhenDatabaseCommitRollsBack` | Awaiting CI | PASS — CI #145; real Kafka, synthetic rollback, no process restart |
| Local MS Conductor end-to-end verification | Not run by assistant | — | NOT VERIFIED |

## CI baseline and limitations

- [Run #126](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43400717920): all four CI jobs passed; fraud-service 254 tests, 0 failures, 0 errors, **1 skipped**; concurrency integration suite 7 tests, all passed.
- Detailed scenarios, preconditions, steps and expected outcomes: [Spec 05 test-case catalogue](05-transactional-outbox-test-cases.md).


- [Run #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865): all four CI jobs passed; fraud-service 252 tests, 0 failures, 0 errors, **1 skipped**. Previously Docker-skipped PostgreSQL suites ran: 5 + 11 + 3 tests, all passed.
- [Run #125](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43399704895): all four CI jobs passed; fraud-service 253 tests, 0 failures, 0 errors, **1 skipped**; rollback integration suite 6 tests, all passed.
- Remaining skip in fraud-service: `TransactionReceivedBrokerVerificationTest`, which requires configured Pact Broker verification. Do not interpret a green CI run as proof that broker verification ran.
- A PostgreSQL rollback test proves the database transaction's atomicity, but does not simulate every production service failure path.
- Worker unit tests simulate Kafka acknowledgement/failure; they do **not** prove real broker recovery or exactly-once delivery.
- GitHub Actions uploads `surefire-reports`, `jacoco-report`, and `pact-contracts` with 30-day artifact retention. Links to historical CI runs may outlive downloadable artifacts.

## Latest post-change verification

- [CI #145](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43405666657) **PASS**: all four CI jobs; fraud-service **256 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **9 tests, 0 failures, 0 errors, 0 skipped**. Kafka acknowledgement followed by PostgreSQL rollback produced at-least-once replay in a real Kafka broker; this was a simulated rollback, not an actual process crash.


- [CI #138](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43404742438) **PASS**: all four CI jobs; fraud-service **255 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **8 tests, 0 failures, 0 skipped**. TC-05-008 exercised an unreachable Kafka bootstrap followed by real Kafka Testcontainer publication and consumption. This does not test same-broker restart or application crash recovery.


- [CI #133](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43402330595) **PASS**: Build, Test & Coverage; PIT mutation testing; frontend; Terraform validation all succeeded. Fraud-service: **254 tests, 0 failures, 0 errors, 1 skipped**. `FraudServiceIntegrationTest`: **7 tests, 0 failures, 0 errors, 0 skipped**.
- This run followed the CI change removing steps that recorded production deployments without actual deployment. Pact Broker-dependent verification remains conditional on broker configuration; the passing run does **not** prove Pact Broker interaction or a production deployment.

## Follow-up evidence

When each new CI run completes, update the relevant row with run URL, test suite count, failures/errors/skips, and any material limitation. Keep this register alongside [Spec 05](05-transactional-outbox.md). Do not record deployment or production-readiness based solely on test success.

### Consumer idempotency follow-up (pending CI)

- `FraudServiceIntegrationTest.replayedTransactionReceivedCreatesOnlyOneEvaluationAndOneOutboxRow` exercises the actual incoming transaction listener method twice against PostgreSQL and checks one evaluation/outbox row. **PASS — [CI #152](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43407108391): 10 integration tests, 0 failures/errors/skips.** Does not demonstrate a downstream `fraud.evaluation.completed` consumer or real Kafka redelivery.

### CI #152 verification

- [CI #152](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43407108391): **PASS** for Build/Test/Coverage, PIT, frontend and Terraform. Fraud-service **257 tests, 0 failures, 0 errors, 1 skipped**. `FraudServiceIntegrationTest` **10 tests, 0 failures, 0 errors, 0 skipped**. Incoming `TransactionReceived` duplicate handling is verified against PostgreSQL via direct listener-method invocation, not a live Kafka listener redelivery.

### Live Kafka listener duplicate-delivery test (CI pending)

`FraudServiceIntegrationTest.duplicateKafkaRecordsThroughLiveListenerPersistOnlyOneEvaluation` starts a real Kafka Testcontainer and a Spring `KafkaMessageListenerContainer`, publishes two identical `TransactionReceived` Avro records and asserts one persisted evaluation and one outbox row. **PASS — [CI #159](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43408419196): 11 integration tests, 0 failures/errors/skips.** This uses a dedicated listener container with the production listener method; it does not exercise the production `@KafkaListener` container factory or downstream `FraudEvaluationCompleted` consumer. It verifies duplicate messages, not broker redelivery of an unacknowledged offset.

- **CI #159 (verified):** [GitHub Actions run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43408419196) completed successfully across backend, PIT, frontend and Terraform jobs. Fraud-service: **258 tests, 0 failures, 0 errors, 1 skipped**. `FraudServiceIntegrationTest`: **11 tests, 0 failures, 0 errors, 0 skipped**. Live Kafka duplicate-message test passed. This does not prove application restart, uncommitted-offset redelivery or downstream completed-event deduplication.

### Uncommitted Kafka offset restart test (CI pending)

`FraudServiceIntegrationTest.uncommittedKafkaOffsetIsRedeliveredAfterListenerContainerRestart` publishes one real Avro `TransactionReceived` record, processes it through a manual-ack listener without acknowledging its offset, stops that container and starts a second consumer in the same group. It expects replay and verifies PostgreSQL retains exactly one evaluation and one outbox row. **PASS — [CI #166](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43409176135): 12 integration tests, 0 failures/errors/skips.** This restarts listener containers within the test JVM, **not** the entire application process; no downstream `FraudEvaluationCompleted` consumer is tested.

- **CI #166 verified:** [GitHub Actions run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43409176135) passed all four jobs (backend/coverage, PIT, frontend, Terraform). Fraud-service **259 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **12 tests, 0 failures, 0 errors, 0 skipped**. Uncommitted Kafka offset replay after listener-container restart passed against real Kafka and PostgreSQL. Full application-process restart and downstream `FraudEvaluationCompleted` consumer deduplication remain unverified.

### Outbox observability (historical implementation note; verified by CI #189 below)

Added Micrometer counters `fraud.outbox.published` (Kafka-acknowledged send attempts) and `fraud.outbox.failed` (deferred attempts), and a `fraud.outbox.pending` gauge backed by PostgreSQL pending-row count. No PII/high-cardinality metric labels. **CI verification pending; no dedicated metric assertion test yet.** Published counter is incremented after Kafka acknowledgement but before PostgreSQL transaction commit, so it may include a send whose status transaction later rolls back; it is not a count of committed `PUBLISHED` rows. Restart/process recovery is not newly tested by these metrics.

### CI #180 — observability build verified

- [CI #180](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43411022807): **PASS**, all four jobs (backend/coverage, PIT, frontend, Terraform). Fraud-service **259 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **12 tests, 0 failures, 0 errors, 0 skipped**. Fix `60948ac` updated unit-test constructor calls after metrics injection. Metrics implementation is build-verified, but dedicated metric value and retry/backoff assertions are not yet recorded. No full JVM restart verification.

### Final Spec 05 acceptance tests — historical pre-CI note (superseded below)

Added focused unit assertions for outbox publication/failure counters, PostgreSQL-backed pending gauge, absence of high-cardinality metric tags, and bounded exponential retry intervals (including the 300-second cap). `FraudEvaluationOutboxWorkerTest` and `FraudEvaluationOutboxMetricsTest` updated. **Implemented, not yet CI-verified.** Prior CI #180 remains the last confirmed green baseline. Existing full-JVM restart and downstream completed-event deduplication limitations remain deferred; do not mark Spec 05 closed until these new tests pass and acceptance checklist is reconciled.

### Final Spec 05 CI verification — #189 (2026-11-13)

[CI #189](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43412889345) **PASS**: all four jobs (backend/tests/coverage, PIT, frontend, Terraform). Fraud-service **261 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **12 tests, 0 failures, 0 errors, 0 skipped**. Focused outbox metric counter/gauge/tag tests and bounded exponential retry/backoff assertions passed. Earlier notes saying CI or metrics assertions were pending are historical and superseded by this result. No full JVM restart or downstream completed-event deduplication test was added; no exactly-once or production-readiness claim. Core P0 scope verified, user acceptance and PR merge remain separate.

## TC-05-013 — Full JVM restart and pending outbox recovery: CI #316 PASS (2026-11-14)

- [CI #316](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43572035394): **SUCCESS** at exact commit `b006f86f5332f91089919047541f4419d03fd53c`. All three jobs passed: backend tests/coverage, frontend, and Terraform.
- `OutboxJvmRestartRecoveryIntegrationTest`: **1 test, 0 failures, 0 errors, 0 skipped** (39.67 s). Backend suite: **307 tests, 0 failures, 0 errors, 1 skipped**; JaCoCo check and Maven build SUCCESS.
- Test boundary: authenticated REST assessment creates a real committed evaluation and `PENDING` outbox row while publisher is disabled. The parent confirms PostgreSQL state, forcibly terminates the entire first child JVM, then starts a new JVM against retained PostgreSQL with outbox publishing enabled. It consumes the genuine `FraudEvaluationCompleted` Avro event from Testcontainers Kafka, verifies transaction/evaluation IDs, decision and risk score, awaits durable `PUBLISHED` status, and confirms one evaluation and one outbox row.
- **Disposition:** TC-05-013 **CI VERIFIED / PASS** for pending-row recovery after process restart. Historical statements that *no full JVM restart test exists* are superseded for this specific scenario. This is **not** proof of an in-flight Kafka-acknowledged/DB-status-uncommitted crash, exactly-once Kafka delivery, downstream consumer deduplication, terminal retry exhaustion/DLQ handling, or production readiness. No PIT job was added to the Spec 06 branch CI.

## TC-05-014 — CI compilation failure investigation (2026-11-14)

- [CI #320](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629575469) **PASS** on the first test-only transaction fixture commit `9b8e8e8c`; this run **does not include** the child JVM wiring or the TC-05-014 integration test and is **not** acceptance evidence for TC-05-014.
- [CI #321](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629592241), [#322](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629618767), [#323](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629630893), [#324](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629669168), [#325](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629689816) **FAILED at test compilation** in `AuthorizationCrashTestServer.java:28`: a literal `\\n` appeared in Java source between constructor arguments, producing `illegal character: '\\'`, `';' expected`, and `<identifier> expected`. No TC-05-014 integration assertions executed in these runs.
- Commit `ab680b60` attempted to correct the issue but did not remove the literal sequence. Commit `b65b7888f4724c8ead441d0b4c1437b64b21c50e` replaced it with a real newline and was inspected in source.
- [CI #326](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629999359), exact commit `b65b7888f4724c8ead441d0b4c1437b64b21c50e`: backend **IN PROGRESS at checkpoint**; frontend and Terraform passed. No TC-05-014 PASS claimed.
- **Acceptance gate:** child JVM starts, a real broker-acknowledged Avro event exists while outbox status is still PENDING in a separate JDBC transaction, process is killed, a new JVM republishes matching event identity, PostgreSQL status becomes PUBLISHED, and evaluation/outbox counts remain one each. Two Kafka records are permitted/expected; this is at-least-once, not exactly-once or downstream deduplication.

## TC-05-014 — Verified Kafka-acknowledged / DB-status-uncommitted JVM crash (2026-11-14)

- [CI #326](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43629999359) **PASS** on correction commit `b65b7888f4724c8ead441d0b4c1437b64b21c50e`; [CI #327](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630430307) **PASS** on documentation commit `7bc86b40`; [CI #328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924) **PASS** on documentation commit `e0b9e3d5f7ca7c6cfe5ce07ae31fe46cde5d7c0b`.
- **CI #328 authoritative test evidence:** `OutboxAckBeforeCommitJvmCrashIntegrationTest`: **1 test, 0 failures, 0 errors, 0 skipped**, 59.56 seconds. Backend aggregate **308 tests, 0 failures, 0 errors, 1 skipped**. `OutboxJvmRestartRecoveryIntegrationTest` also **1 passed**. Backend Maven build, JaCoCo coverage check, frontend and Terraform jobs all passed.
- **Controlled failure boundary:** A test-only `TransactionTemplate` intercepts the genuine outbox worker after a Kafka-acknowledged send, writes an observable marker before PostgreSQL transaction completion, and holds the transaction open. The parent independently observes `PENDING`, forcibly terminates the child JVM, and restarts a fresh JVM against the same PostgreSQL and Kafka containers. The test consumes at least two authentic matching Avro Kafka events and verifies eventual `PUBLISHED` status and exactly one evaluation and outbox row in PostgreSQL.
- **Disposition:** TC-05-014 **CI VERIFIED / PASS** for this bounded fault-injection scenario. Earlier CI-pending and compilation-failure notes are historical, superseded by #326–#328. **No exactly-once Kafka delivery, downstream consumer deduplication, or production readiness is claimed.** The test uses synthetic inputs and test-classpath-only fault injection.

## Spec 05 evidence boundary and downstream consumer ownership (2026-11-14)

[CI #328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924) is the verified reference for TC-05-013 and TC-05-014 (308 backend tests, 0 failures, 0 errors, 1 skipped). These tests establish recoverable **at-least-once publisher** behaviour, including duplicate Kafka delivery after the broker-acknowledged/DB-status-uncommitted crash window. They do **not** execute a downstream consumer's idempotent business effect.

**Ownership decision:** each `FraudEvaluationCompleted` consuming service must deduplicate by stable logical event identity (existing `evaluationId`) and enforce idempotent side effects. Consumer replay, restart, concurrent duplicates and crash-before-offset-commit tests belong to the **consumer-owning specification**. No new downstream test is claimed PASS here. Spec 05 core P0 publisher scope is technically verified and ready for user acceptance; deferred operational hardening and production readiness remain separate.

## TC-05-016 regression diagnosis — metric split and crash marker (2026-11-14)

- CI #340 ([run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43637246166)) and #342 ([run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43637272510)) **FAILED** in `OutboxAckBeforeCommitJvmCrashIntegrationTest.kafkaAcknowledgedEventIsRepublishedAfterJvmDeathBeforeDbCommit`: `awaitAckMarker` timed out after 60 seconds; backend aggregate 308 tests, 1 failure, 0 errors, 1 skipped. Frontend and Terraform jobs were not the cause.
- **Root cause in source:** the test fixture captured the new `fraud.outbox.acknowledged` count before the worker action but incorrectly compared the **old `fraud.outbox.published`** counter afterwards. The latter now increments only after DB commit; this crash fixture deliberately prevents commit. Consequently the marker was never written.
- **Correction:** commit `d8cad30173d6be0727cf366087bac5b233117e69` compares `fraud.outbox.acknowledged` both before and after the action. [CI #351](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43637988190) was queued at this checkpoint; **no pass claimed**.
- **Test invariant:** after Kafka acknowledgement and before PostgreSQL status commit, `acknowledged` advances but `published` must not; the child writes the marker, is forcibly killed, and the fresh child republishes the same logical event. Preserve the existing TC-05-014 acceptance assertions.

## Scope freeze evidence checkpoint — 2026-11-14

[CI #380](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43639919494) completed SUCCESS at `15788084a7963e8c9cb903699109233b772a00bd`; runs #375–#379 also SUCCESS. Historical #374 failure was followed by successful runs. This is branch CI evidence for current committed changes, **not** proof of multi-instance lease concurrency or full operational readiness. The original/default publisher's real JVM crash scenarios were separately verified in [CI #328](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43630454924).

**Scope decision:** Spec 05 default publisher core P0 accepted as technically verified for continuation. Lease mode remains disabled (`FRAUD_OUTBOX_LEASE_ENABLED=false`), experimental and unaccepted. TC-05-017 advanced lease tests and TC-05-018 production-readiness gates deferred; TC-05-015/016 remaining deeper database/rollback evidence deferred. Do not assert downstream deduplication or exactly-once delivery. Formal PR merge is separate.
## Authoritative merged-baseline evidence and closure — 2026-11-14

**PR #2 MERGED:** 2026-11-13, merge commit `4b1b0cd14abeeab53534cf844a9c067c20f9d2b2`. **Core P0 status: CLOSED on `main`**, limited to the merged transactional-outbox scope. Pre-merge CI #189 ([run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43412889345)) passed all four jobs, with 261 fraud-service tests (0 failures, 0 errors, 1 skipped), 12 integration tests (0 failures/errors/skips) and coverage; PR #2's description additionally records final-head CI #193 ([run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43418522804)) as passing. No exactly-once or production-ready claim.

**Additional evidence, not part of the PR #2 merge commit:** CI #316 (TC-05-013 pending-row full-JVM restart) and CI #328 (TC-05-014 Kafka-ack/DB-status crash) ran against subsequent `spec/06-iso8583-authorization` development. Later TC-05-015–018 prototype/hardening work and CI #380 likewise belong to that branch until separately merged. These later tests do not change the historical contents of `main`.

**Residual risks/ownership:** downstream consumers deduplicate by logical evaluation identity and couple deduplication to business effects; no consumer-side exactly-once assurance is claimed. Terminal retry/dead-letter operations, metric rollback verification, opt-in lease multi-instance recovery, production migration and operational readiness are explicitly deferred. Core P0 closure does not accept or deploy those features. Historical 'PR unmerged' notes above are superseded for present status.
