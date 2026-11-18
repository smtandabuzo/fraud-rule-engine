# Documentation Index — Fraud Rule Engine

> **20 November assessor pack:** [Consolidated submission index](submission/2026-11-20/README.md) — requirements, CI/operator evidence, ATM UI screenshots, security boundaries and short demo. Proposed integration [PR #29](https://github.com/smtandabuzo/fraud-rule-engine/pull/29); final submission SHA pending review.

**Audience:** Technical assessor, reviewer, maintainer and engineer. **Submission entry point:** Software Engineer III **Fraud Rule Engine Service** (categorized transaction events, rule evaluation, persistence, retrieval API). ATM fraud detection is an **extension of the selected Fraud Rule Engine Service**, applying its mandatory fraud rules to synthetic ISO 8583 ATM transactions. **Source of truth:** committed code and CI logs; descriptions of planned infrastructure are not evidence of a deployed production system.

## Assessment reading path

| Document | Purpose | Evidence boundary |
| --- | --- | --- |
| [Project README — assessment-first](../README.md) | Core fraud-engine brief, Docker build/run/test entry point, integrated ATM fraud extension | Local/core acceptance and fresh GitHub-runner bootstrap passed; production readiness not certified |
| [Software Engineer III submission and production hardening](SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md) | Fixed brief; Cash Devices role alignment; verified Docker/CI/core assessment and productionization plan | Two independent clean CI bootstrap runs passed, with earlier first-request HTTP 503 disclosed |
| [ATM Fraud Detection Extension — assessor walkthrough](ATM-FRAUD-DETECTION-ASSESSOR-GUIDE.md) | ATM-V1 rules and policy semantics, live configuration, approval governance, secure identity limits and exact evidence map | Backend rules/CI and earlier synthetic ISO paths verified; UI/SSO/effective change-to-new-ISO acceptance open |
| [ATM startup, test and log guide](release/2026-11-17-start-test-and-log-guide.md) | Exact local Compose/host-JVM startup, credential adoption, ISO verification, trace matching, JSON log fields and troubleshooting | Real fraud-service approval locally operator-verified; BLOCKED/unavailable and reversal cases still open |
| [Spec 09 test catalogue](specs/09-payment-lifecycle-test-cases.md) | TC-09-001–015 accepted/pending scenarios, evidence boundaries | CI vs operator evidence explicitly distinguished |
| [Spec 09 evidence register](specs/09-payment-lifecycle-test-evidence.md) | CI tested SHAs, live RRN SYN000000904, matched fraud UUID and cleanup | Dedicated script CI result not yet inspected |
| [Local credential guide](release/2026-11-17-local-atm-credentials.md) | Stable SYSTEM identity, protected local store, no implicit key rotation, one-shot launcher | Local use only; no production secrets vault |
| [Original README archive (17 Nov 2026)](archive/README-pre-ATM-focus-2026-11-17.md) | Complete pre-ATM-focused README preserved verbatim for historical reference | Includes historical implementation states, not current Spec 09 status |
| [ADR-006 — Hybrid hosting decision](ADR-006-hybrid-low-cost-hosting.md) | Selected Option C, rejected alternatives, cost/security/availability trade-offs and future implementation gates | Decision recorded; infrastructure not deployed |
| [System design](DESIGN.md) | Design rationale, components, event schemas and engineering decisions | Consult code and tests for implemented behaviour |
| [Spec 05 — Transactional Outbox](specs/05-transactional-outbox.md) | Requirements, implementation boundaries and acceptance criteria | Some original checklist items predate recent implementation; use evidence register for current verification |
| [Spec 05 — Test Cases](specs/05-transactional-outbox-test-cases.md) | Stable TC-05 IDs, inputs, preconditions, steps, assertions and test boundaries | Eight cases verified in CI, including real Kafka publication/recovery; remaining gaps identified |
| [Spec 05 — Test Evidence](specs/05-transactional-outbox-test-evidence.md) | CI run links, outcomes, skip counts and known limitations | Durable summary; full XML/log artifacts have limited retention |
| [GitHub CI workflow](../.github/workflows/ci.yml) | Build, coverage, mutation tests, frontend and Terraform validation | Green CI does not imply production deployment |

## Executable evidence

- [FraudServiceIntegrationTest](../fraud-service/src/test/java/com/fraudengine/FraudServiceIntegrationTest.java): authenticated REST assessment, matching persisted outbox, duplicate prevention, PostgreSQL rollback and concurrent `SKIP LOCKED` claims.
- [FraudEvaluationOutboxWorkerTest](../fraud-service/src/test/java/com/fraudengine/kafka/producer/FraudEvaluationOutboxWorkerTest.java): Kafka acknowledgement, send failure, retry and simulated recovery with mocked Kafka.
- [CI #124](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43398000865): PostgreSQL integration suites executed; fraud-service 252 tests, 1 skipped.
- [CI #125](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43399704895): rollback test passed; fraud-service 253 tests, 1 skipped.
- [CI #126](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43400717920): concurrent locking test passed; fraud-service 254 tests, 1 skipped.

## Pact Broker deployment semantics

CI may publish Pact contracts, verify providers and run `can-i-deploy` when configured. It **does not record production deployments**. Deployment records must be created only by a workflow that actually deploys the corresponding application version. The CI change removing false production-deployment records is committed but awaits post-change CI verification.

## Known verification gaps

1. A real Kafka Testcontainer recovery test **passed CI #138**. Application-process restart and same-broker restart/replay remain unverified. A real Kafka rollback-and-replay test **passed CI #145**; process restart and downstream deduplication remain unverified.
2. The Kafka worker unit tests use mocked broker acknowledgements.
3. Local MS Conductor end-to-end verification has not been executed by the assistant.
4. Pact Broker verification can be skipped when the broker is not configured. Inspect the individual CI steps rather than inferring it ran from the overall green status.
5. No production deployment, exactly-once end-to-end guarantee, or production readiness is established by the tests listed here.

## Maintenance rule

For each engineering change: update the owning specification when behaviour changes; add/update executable tests; update the test-case catalogue; record **observed** CI evidence in the evidence register; and update this index when documents are added, moved or materially change scope. Never record a test as passed before reviewing execution logs. Do not include sensitive customer/payment data in examples or evidence.

### Consumer idempotency verification in progress

An integration test now exercises repeated `TransactionReceived` listener invocations against real PostgreSQL to check that only one evaluation and outbox record are persisted. **CI #152 passed (10 integration tests, 0 failures/skips).** This is not evidence of deduplication by a downstream `FraudEvaluationCompleted` consumer.

- [CI #152](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43407108391) passed all four jobs; incoming transaction consumer duplicate-handling integration test verified. Live Kafka listener redelivery and downstream `FraudEvaluationCompleted` deduplication remain unverified.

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
