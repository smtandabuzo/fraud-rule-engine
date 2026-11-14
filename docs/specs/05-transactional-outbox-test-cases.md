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


## Merged Spec 05 core P0 closure — 2026-11-14

**Disposition: CLOSED for the scope merged in PR #2** (merge commit `4b1b0cd14abeeab53534cf844a9c067c20f9d2b2`, 2026-11-13). Existing core P0 catalogue entries are supported by the pre-merge CI #189 and final PR-head CI #193; prior 'unmerged' or 'pending acceptance' notes are historical, not current merge status. This closure does **not** mark deferred tests PASS.

**Branch-sensitive traceability:** TC-05-013 and TC-05-014 were later verified in CI #316/#328 on `spec/06-iso8583-authorization`, after PR #2 merged; they are additional branch evidence, not part of the merged commit. TC-05-015 (terminal retry), TC-05-016 (post-commit metrics), TC-05-017 (experimental lease publisher) and TC-05-018 (operational readiness) are deferred or partially verified **on that later branch**, not required for core P0 closure and not automatically incorporated into `main`.

**Ownership:** `FraudEvaluationCompleted` delivery is at-least-once. A consuming service—not the outbox publisher—owns deduplication and atomic idempotent effects. Do not create duplicate TC-05 tests in Specs 06+; test only new authorization/consumer boundaries under their owning specifications.
