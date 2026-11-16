# Spec 09 — Payment Lifecycle, Reversals and Recovery Verification Evidence

## First implementation slice — CI pending

- **Baseline:** Spec 08 PR #5 was explicitly approved and squash-merged to `main` commit `4da45373a9508def8dfb15b2c8d3c43c035c5996`.
- **Branch:** `spec/09-payment-lifecycle-recovery`.
- **Module:** `payment-integration-service` added to Maven reactor as domain scaffold. No Spring Boot runtime service, listener, DB entity, SQL migration, fraud adapter or reversal handler is implemented.
- **Implementation:** `SyntheticPaymentLifecycle` immutable record validates synthetic identity and separates authorization, dispense and reversal status; transition methods fail closed on illegal sequences and increment in-memory version.
- **Tests:** `SyntheticPaymentLifecycleTest` covers five methods catalogued as TC-09-001-A/D/N, TC-09-006-F and TC-09-004-U.
- **CI:** PENDING. No current-head PASS asserted.
- **Limits:** no transactional persistence, unique identity enforcement, durable idempotency, financial debit/reversal, authoritative fraud decision, crash/restart recovery, operator reconciliation, outbox or end-to-end processing. In-memory state is a design foundation only.


## CI #531 — initial model compilation failure (2026-11-15)

- [CI #531](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43725899957) **FAILURE** at initial head `c6af71c8b2fec02463bfe2e880f274a24166f181`.
- **Job outcomes:** Detect changed areas SUCCESS; Build, Test & Coverage FAILURE; Frontend Build & Tests SKIPPED; Terraform Format & Validate SKIPPED.
- **Precise failure:** `payment-integration-service/.../SyntheticPaymentLifecycleTest.java:53` used an invalid no-argument method reference `unknown::resolveReversal`; the record method requires a `Reversal` parameter. Maven compiler failed in `testCompile`, so no Spec 09 domain test result can be inferred.
- **Fix committed:** replaced the invalid reference with `() -> unknown.resolveReversal(Reversal.CONFIRMED)`, preserving the intended negative assertion that UNKNOWN cannot become CONFIRMED without a reconciliation transition.
- **Additional design-only artifact:** `docs/sql/09-payment-lifecycle-postgresql.sql` proposes PostgreSQL composite request identity, fingerprint, CHECK constraints, partial unresolved index, and compare-and-swap versioning. It has **not** been executed against PostgreSQL; no persistence tests or durability claims apply.
- **Verification:** fix and proposed schema require a new successful exact-SHA CI run and database integration tests before any LIFE-09-01 durable acceptance.


## PostgreSQL schema integration tests — awaiting CI

- Added `PaymentLifecycleSchemaIntegrationTest` with two Docker/Testcontainers PostgreSQL tests against the independently applied `docs/sql/09-payment-lifecycle-postgresql.sql`.
- Scope: database enforcement of identity uniqueness, transaction rollback, committed row retrieval from a newly opened connection, invalid dispense rejection and version-CAS stale update prevention.
- These verify **schema behavior only**, not an application repository, concurrent multi-instance orchestration, persisted fraud decision, durable reversal or recovery after application crash.
- **CI PENDING**, and any run with Docker-triggered assumptions/skips must be recorded as SKIPPED rather than PASS for these cases.


## JDBC lifecycle repository implementation — CI pending

- Added `JdbcPaymentLifecycleRepository` with PostgreSQL-backed insert-or-replay, identity/fingerprint conflict rejection, persisted status reads and state-machine-validated versioned compare-and-swap updates.
- Added four PostgreSQL/Testcontainers cases covering replay through a new repository instance, conflicting identity and fingerprint, stale writer rejection and illegal state jumps.
- **CI PENDING** at this writing; no assertion of execution or passing integration tests. Existing CI #531 failed for an earlier test compile error and does not verify this increment.
- **Limitations:** PostgreSQL transaction/uniqueness applies only to this repository and synthetic domain state; no live application wiring, authoritative fraud/issuer control, payment-owned outbox, persisted reversal-attempt ledger, multiple simultaneous external requests stress test, process termination/restart reconciliation or genuine financial effect.


## CI #549 — Spec 09 PostgreSQL/JDBC verification (2026-11-15)

- [CI #549](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43730672808) **SUCCESS** for exact tested commit `9c034f66ca6445b78b2a6c363c9a9732b7ad3e87`. Workflow triggered by branch push; `Detect changed areas`, `Build, Test & Coverage`, `Frontend Build & Tests`, and `Terraform Format & Validate` all **SUCCESS**.
- Read the completed `Build, Test & Coverage` job logs, not only the workflow summary. **Spec 09 `payment-integration-service`: 11 tests executed, 0 failures, 0 errors, 0 skipped**, including `JdbcPaymentLifecycleRepositoryIntegrationTest` **4/4**, `PaymentLifecycleSchemaIntegrationTest` **2/2**, and `SyntheticPaymentLifecycleTest` **5/5**.
- The CI environment had a working Docker socket; Testcontainers connected to Docker and the PostgreSQL-backed test suites actually executed. Module reactor build reported **SUCCESS**.
- Other module test summaries from the same build: `fraud-service` 320 tests (0 failures/errors, 1 skipped); `transaction-service` 80 tests (0 failures/errors, 1 skipped); `api-gateway` 20 tests (0 failures/errors/skips). The two skips are outside Spec 09.
- **Scoped verification:** Java model transitions, JDBC insert/replay and conflict rejection, PostgreSQL unique/constraint enforcement, transaction rollback, persisted read from new connection, version-CAS stale writer prevention and forged state jump rejection. These tests do not establish a real process crash/restart, multi-instance stress safety, production DDL rollout, legitimate fingerprint generation, payment/issuer balance posting, payment outbox, live fraud/ISO integration or a persisted reversal-attempt ledger.
- This entry is committed after the tested source SHA as a **documentation-only evidence delta**. The exact-source tests are covered by #549; documentation-only changes should not be mistaken for a second build of a later SHA. Spec 09 remains **OPEN / PARTIAL**, PR #6 remains unmerged.


## Canonical command and service increment — CI PENDING

- Added `SyntheticPaymentCommand` with validated synthetic ISO-profile inputs, length-delimited domain-separated UUID identity and SHA-256 request fingerprint. The computed fingerprint covers amount, processing code and currency, while the stable identity covers terminal, RRN, STAN and DE7.
- Added `SyntheticPaymentCommandService` with `submit`, persisted read, and authorization/dispense/reversal transitions. The JDBC repository enforces legal transitions and compares expected committed version; no network listener or real financial effect.
- Added three pure command unit tests and two PostgreSQL/Testcontainers service integration tests. These are **not yet verified** at a passing source SHA; subsequent CI evidence will record failures/skips/counts.
- **Limits:** authenticated/trusted command provenance, cross-process crash recovery, true contention/load testing, external fraud/issuer orchestration, DE90 reversal attempts, and payment-owned outbox all remain unimplemented.


## CI #560 — canonical synthetic command and service verification (2026-11-15)

- [CI #560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43732916497) **SUCCESS** at exact tested source SHA `a0fc3933646f80cb0033ea5a3bb0bcc06271c4fb`. All jobs passed: `Detect changed areas`, `Build, Test & Coverage`, `Frontend Build & Tests`, `Terraform Format & Validate`.
- Verified completed Java job logs: `payment-integration-service` **16 tests run, 0 failures, 0 errors, 0 skipped**. Per suite: `SyntheticPaymentLifecycleTest` 5/5; `PaymentLifecycleSchemaIntegrationTest` 2/2; `JdbcPaymentLifecycleRepositoryIntegrationTest` 4/4; `SyntheticPaymentCommandTest` 3/3; `SyntheticPaymentCommandServiceIntegrationTest` 2/2.
- The PostgreSQL/Testcontainers integration cases were executed (not skipped), including persisted replay across new service instances, conflict detection, stale-version checks and fail-closed UNKNOWN authorization.
- CI #560 also verifies the updated Java-path detection and documentation-only push ignore configuration. **This is source/CI verification, not a deployed service or actual payment integration.**
- Remaining unimplemented: running payment listener and authenticated trusted context; fraud/issuer orchestration; durability across actual JVM/process termination; persisted reversal-attempt/DE90 lifecycle; payment-specific outbox; recovery operator/metrics. **Spec 09 remains OPEN / PARTIAL; PR #6 remains unmerged.** This documentation-only evidence commit follows the tested SHA.


## LIFE-09-02 ATM-specific fraud gate + persisted state — CI PENDING

- Implemented `SyntheticAtmFraudGate` with trusted synthetic account/customer/country context; APPROVED means **continue to separate simulated issuer**, FLAGGED/BLOCKED means DECLINED, missing critical context/unavailable/exception/interruption means UNKNOWN. It never fabricates merchant ID or MCC.
- Implemented `SyntheticPaymentFraudAssessmentService`: records a PENDING payment before invoking the injected fraud-gate client; persists fraud declines or UNKNOWN before returning; fraud-approved payment remains PENDING. An identical replay returns stored payment without invoking fraud again.
- Added 5 policy unit tests and 3 PostgreSQL/Testcontainers integration tests for the mapped outcomes, missing critical context, persistence, safety and replay suppression.
- **CI PENDING**: these eight tests are not yet claimed as passed.
- **Critical boundaries:** no running Spec 06 ATM-specific API adapter or service authentication; no strict enforced timeout in the port (timeout supplied to client); no trusted provenance beyond caller-supplied synthetic fixture; no atomic cross-service processing, separate issuer authorization, funding/dispense, payment outbox, recovery operator or actual process restart.


## CI #564 — ATM fraud-gate and PostgreSQL persistence verified (2026-11-15)

- [CI #564](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43738942529) **SUCCESS**, exact tested source SHA `aea99e5fba7569c06f9339ca8ea408b243d69859`. `Detect changed areas` and `Build, Test & Coverage` succeeded; unrelated frontend and Terraform jobs were skipped as intended.
- Inspected Maven logs, not only workflow summary: `payment-integration-service` **24 tests executed, 0 failures, 0 errors, 0 skipped**.
- Newly verified: `SyntheticAtmFraudGateTest` **5/5** and `SyntheticPaymentFraudAssessmentServiceIntegrationTest` **3/3**. Previously verified suites also executed: `SyntheticPaymentCommandServiceIntegrationTest` 2/2, `JdbcPaymentLifecycleRepositoryIntegrationTest` 4/4, `SyntheticPaymentCommandTest` 3/3, `PaymentLifecycleSchemaIntegrationTest` 2/2 and `SyntheticPaymentLifecycleTest` 5/5.
- PostgreSQL/Testcontainers integration tests ran; the fraud gate persists DECLINED/UNKNOWN as tested, preserves PENDING for an APPROVED fraud decision awaiting separate issuer simulation, and does not re-assess identical replayed commands.
- **Scope boundary:** `SyntheticAtmFraudGate.Client` remains an injected test/client contract. No live authenticated channel-aware Spec 06 ATM endpoint or wall-clock timeout enforcement, no issuer approval, financial effect, reversal attempt ledger or crash/restart recovery. LIFE-09-02 remains **PARTIAL**; PR #6 remains draft/unmerged. This later documentation-only change does not itself rerun Java tests.


## Independent synthetic issuer + persisted authorization — CI PENDING

- New `SyntheticIssuerAuthorization` uses a versioned, trusted synthetic funds fixture with a deterministic threshold policy aligned to existing Spec 06 example response codes: 00/APPROVED if amount <= synthetic available funds, otherwise 51/DECLINED. No real funds verification.
- New `SyntheticPaymentAuthorizationOrchestrator` connects the existing injected fraud gate and separate synthetic issuer decision. It inserts payment PENDING first, only evaluates issuer after a newly created fraud-APPROVED assessment, and commits the terminal authorization outcome to PostgreSQL before returning it. Fraud decline/UNKNOWN never calls issuer; missing/broken funds fixture results in persisted UNKNOWN.
- Added 3 unit tests and 3 PostgreSQL/Testcontainers integration tests; **no CI PASS claimed until exact-source job logs checked**.
- Explicit limitations: no live Spec 06 v2 fraud endpoint, no actual issuer, persisted replay response code, authenticated client trust context, cross-service exactly-once atomicity, recovery attempt metadata, physical dispense, payment event outbox or process crash verification.


## CI #568 — independent synthetic issuer verification (2026-11-15)

- [CI #568](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43740539184) **SUCCESS** at exact source commit `79088429856097f92e28dcde6f76b710f1b15c50`: change-detection and `Build, Test & Coverage` passed; frontend and Terraform correctly skipped.
- Confirmed from completed Maven job logs: **30 payment-integration-service tests run, 0 failures, 0 errors, 0 skipped**. Newly added `SyntheticIssuerAuthorizationTest` **3/3** and `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` **3/3**, including actual PostgreSQL/Testcontainers execution.
- Prior suites reran: lifecycle 5/5, schema 2/2, JDBC repository 4/4, command 3/3, command-service PostgreSQL 2/2, ATM fraud gate 5/5, fraud-gate PostgreSQL 3/3.
- Verified scope: deterministic trusted *synthetic* funds decision independent of fraud; fraud decline/UNKNOWN never invokes issuer fixture; issuer result committed to PostgreSQL before the service returns 00 or 51; replay reuses stored state without reinvoking injected dependencies.
- **Remaining gaps:** issuer response code not durably stored, replay returns null code rather than reproducing exact response; fraud gate is injected, not a running authenticated ATM-specific Spec 06 endpoint; no real funds movement, crash/restart reconciliation, durable reversal-attempt record, payment outbox, hardware dispense, or TCP end-to-end test. LIFE-09-03/04/05 and Spec 09 remain PARTIAL. This evidence-only documentation commit follows the tested source SHA.


## Atomic issuer response persistence and replay — CI PENDING

- Extended the proposed `docs/sql/09-payment-lifecycle-postgresql.sql` schema with nullable `issuer_response_code` constrained to 00/51 and matching the associated final authorization. This is **design/test DDL, not a production migration**.
- `JdbcPaymentLifecycleRepository.saveIssuerDecision` now atomically updates issuer code, authorization status and version through one optimistic SQL UPDATE. The orchestrator returns only committed 00/51, and repeat requests load the stored code without rerunning fraud/issuer fixture calls.
- Added/updated PostgreSQL integration assertions for both approval (00) and issuer decline (51) replay; new cases verify that a fraud decline does **not** become issuer 51 and that a stale writer cannot replace the recorded issuer outcome.
- **CI PENDING.** The 30 verified tests from #568 were executed against the earlier no-response-column source and cannot establish the new tests or schema behavior.
- Still missing: persistent fraud-gate decision provenance, command processing lease/deadline, recovery procedure for pending/unknown, exact ISO wire response record, real authenticated versioned ATM fraud interface, financial posting and process crash verification.


## CI #573 — committed issuer response replay verified (2026-11-15)

- [CI #573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43742010361) **SUCCESS** at exact tested source commit `e0d4107de3f685775fe7e8c1afd4d705552ccd4b`. Java build passed; frontend/Terraform deliberately skipped on selective filter.
- Completed Maven logs: **32 `payment-integration-service` tests executed, 0 failures, 0 errors, 0 skips**, including `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` **5/5**, `PaymentLifecycleSchemaIntegrationTest` **2/2**, `JdbcPaymentLifecycleRepositoryIntegrationTest` **4/4**.
- Verified newly introduced issuer-response DDL and atomic JDBC update: 00/51 returned from committed PostgreSQL state on replay, fraud decline never mislabelled as issuer 51, stale issuer writer cannot replace recorded outcome. No client reassessment on identical replay.
- This source-level test verification **does not** prove ISO 8583 0210 wire response durability, process crash/restart, concurrent first requests, production schema rollout, fraud decision provenance, or financial effects. LIFE-09-04/05 remain **PARTIAL**.


## Concurrent payment command submissions — CI PENDING

- Two PostgreSQL/Testcontainers concurrency tests added: eight simultaneous identical requests across independent service instances, and two concurrent requests with identical external identity but conflicting amount.
- Expected: exactly one CREATED on identical requests (remaining seven REPLAYED), and exactly one conflict on different amounts, with committed winner unchanged.
- **These are new tests, not yet verified** by CI #573. They do not test simultaneous fraud/issuer processing, exact response replay when requests arrive before terminal authorization, crash/restart or actual money movement.


## CI #574 — concurrent PostgreSQL payment submissions verified (2026-11-15)

- [CI #574](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43743170010) **SUCCESS** at exact source SHA `fbfdd6c4b6afdde97270e71aa40df105275e5e93`: change detector and Java build/test/coverage passed; unrelated frontend/Terraform skipped.
- Inspected the completed Maven job logs: `payment-integration-service` **34 tests run, 0 failures, 0 errors, 0 skipped**. `SyntheticPaymentCommandServiceIntegrationTest` executed 4 tests, including the two new real PostgreSQL concurrency cases.
- Eight simultaneous identical requests resulted in precisely one CREATED and seven REPLAYED at the database boundary. Two simultaneous conflicting-amount requests resulted in one CREATED and one explicit conflict, retaining the winner's immutable amount.
- **Not verified by this test:** coordination of an in-progress first fraud/issuer request, terminal response convergence for a second caller, actual transaction process termination/restart, external client retry semantics, throughput under load or financial exactly-once effects. LIFE-09-05 remains PARTIAL.


## In-flight replay read-only coordination — CI PENDING

- Added `SyntheticPaymentReplayCoordinator` with bounded, interrupt-safe PostgreSQL polling of recorded authorization and issuer response (no reprocessing). Integrated as an opt-in wait strategy in `SyntheticPaymentAuthorizationOrchestrator`, preserving zero-wait behavior in existing constructor.
- Three new PostgreSQL/Testcontainers tests cover observing a distinct connection's committed 00, keeping PENDING/null after deadline, and orchestrator duplicate waiting for 00 without duplicate injected fraud/issuer calls.
- **CI PENDING:** no claim of execution or passing until exact-source logs are inspected.
- **Limits:** this is **not** crash recovery or a processing lease. Timeouts and interrupted readers remain unresolved; there is no retry ownership election, durable recovery metadata or persisted external side-effect receipt. No issuer or fraud production adapter.


## CI #578 rerun — in-flight bounded replay verified (2026-11-15)

- [CI #578](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43744684442), exact tested code SHA `28edc1eb93a5d1d1924694a6653830a0f14d8f94`. First attempt FAILED before payment module due to pre-existing fraud-service Kafka Testcontainers startup error `sh: /tmp/testcontainers_start.sh: Text file busy` (container exit 126); no Spec 09 test verdict could be inferred from that attempt.
- The explicitly requested **failed-jobs rerun SUCCEEDED** without application code changes. Detect changed areas and Java Build, Test & Coverage passed; unrelated frontend/Terraform skipped.
- Inspected completed retry Java job `132912088410` Maven logs: `payment-integration-service` **37 tests executed, 0 failures, 0 errors, 0 skipped**. `SyntheticPaymentReplayCoordinatorIntegrationTest` **3/3**, real PostgreSQL/Testcontainers execution.
- Verified the new bounded read-only in-flight replay behavior: committed issuer 00 becomes visible across connections, unchanged PENDING/null is returned at a deadline when original hasn't completed, duplicate orchestrator replays the original stored code without re-invoking fraud/issuer ports.
- **Limits:** Not an application JVM restart, process-death recovery lease, exactly-once payment side effect, production network replay or live fraud/issuer call. LIFE-09-05 and LIFE-09-09 remain PARTIAL; PR #6 remains draft/unmerged. This is an evidence-only commit after tested source SHA.


## Durable recovery work-lease initial slice — CI PENDING

- Added test/review PostgreSQL `payment_recovery_work` table with payment FK, phase, status, lease token/expiration, attempt counter, `next_check_at`, evidence reference and non-sensitive error category.
- `JdbcPaymentRecoveryRepository` supports idempotent authorization work registration for PENDING/UNKNOWN only, atomic lease claim using DB clock, `FOR UPDATE OF w SKIP LOCKED`, and token+expiry-gated transition to manual REVIEW. Claims do not invoke fraud, issuer, reversal, cash or any other payment effect.
- Four PostgreSQL/Testcontainers integration tests added: competing claims, expired lease fencing and attempt increment, committed issuer outcome cannot be reopened, and UNKNOWN remains unresolved while marked for review. **CI PENDING; prior verified baseline 37 tests in #578**.
- **Known gaps:** registration currently separate from initial payment INSERT; recovery scan/backfill needed for crash gap. Stale-token fencing protects only `flagForReview`, not all payment status updates. No cross-service status lookup, durable provenance validation, disposition retry schedule, actual JVM termination/restart, authenticated operator path, dispense/reversal recovery or deployed migration.


## CI #580 — payment recovery lease/fencing tests verified (2026-11-15)

- [CI #580](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43753738161) **SUCCESS**, exact tested code SHA `250508a0fd2a372c1bc7a52574d8899d51914a49`. Change detection and Build, Test & Coverage completed successfully; unrelated frontend and Terraform jobs were selectively skipped.
- Verified from completed Maven logs, not inferred from the workflow badge: `payment-integration-service` **41 tests executed, 0 failures, 0 errors, 0 skipped**.
- `JdbcPaymentRecoveryRepositoryIntegrationTest`: **4 tests run, 0 failures/errors/skips**, on real PostgreSQL/Testcontainers; specifically covers competing workers, expired-lease replacement and old-token fencing, protection of a completed issuer response, and UNKNOWN payment review without reauthorization.
- The remaining 37 payment module tests also executed. CI #580 establishes the reviewed **inspection-only recovery lease** behavior, not implementation of actual process crash/restart, payment insertion plus recovery registration in one transaction, orphan recovery work discovery, global lifecycle-write fencing or end-to-end authoritative downstream reconciliation.
- LIFE-09-09 remains **PARTIAL**; PR #6 remains **open, draft and unmerged**. This documentation-only entry follows the tested SHA.


## LIFE-09-09 recovery registration transaction atomicity — CI PENDING

- `JdbcPaymentLifecycleRepository.createOrReplay` now inserts a payment and its AUTHORIZATION/READY `payment_recovery_work` record **on the same JDBC connection and before a single commit**. Failure to create the recovery record rolls back the payment INSERT; an identical request can retry once dependencies are restored.
- Replays continue to return the existing payment without creating or overwriting recovery work. Existing recovery tests were revised to expect prior automatic registration.
- Two new PostgreSQL/Testcontainers tests exercise commit of both rows, idempotent replay, and rollback when the recovery table is unavailable, then successful retry after schema restoration.
- **CI PENDING**. Last verified checkpoint remains CI #580: 41 tests on the prior source SHA. Expect 43 tests if all execute after this increment.
- **Gaps:** old/orphaned payments created before deployment or outside repository path still need a safe backfill; recovery claims still fence only review disposition, not regular payment writers; no actual process termination/restart, authoritative status reconciliation, dispense/reversal recovery or deployed migration.


## CI #583 — atomic recovery registration verified (2026-11-15)

- [CI #583](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43755765485) **SUCCESS**, exact tested code commit `6eba30579749f5d36fe532ac14657a2b0a7bae66`. Detect changed areas and Build, Test & Coverage succeeded; frontend and Terraform were intentionally skipped by selective CI.
- Completed Maven logs: `payment-integration-service` **43 tests executed, 0 failures, 0 errors, 0 skips**. `JdbcPaymentLifecycleRepositoryIntegrationTest` **6/6** (including two new atomicity cases); `JdbcPaymentRecoveryRepositoryIntegrationTest` **4/4**.
- Verified one JDBC transaction commits both new PENDING payment and AUTHORIZATION/READY recovery row, and a failed recovery insert rolls back payment creation, allowing identical retry after schema restoration. Existing lease/review behavior still passes.
- **Limitations:** this does not prove production schema rollout, handling pre-existing orphan payments, crash/restart of an actual JVM, global lease fencing for regular payment writers or authoritative reconciliation. LIFE-09-09 remains **PARTIAL**. This documentation-only entry follows the tested code SHA.


## LIFE-09-09 legacy orphan backfill — CI PENDING

- Added bounded, idempotent recovery registration for historical PENDING/UNKNOWN payments lacking `payment_recovery_work`, requiring no issuer response and an age gate based on the database's clock.
- Uses `FOR UPDATE OF p SKIP LOCKED`, a batch cap and `ON CONFLICT DO NOTHING` so competing scanners cannot double register work. Does not overwrite LEASED/REVIEW records, invoke fraud or issuer, or modify payment lifecycle status.
- Added three real PostgreSQL/Testcontainers tests covering age selection and repeat scans, finalized issuer exclusion and REVIEW preservation, and two concurrent scanners competing for one missing recovery row.
- **CI PENDING**. Earlier #583 had 43 verified payment tests; expected count with this increment is 46.
- **Not yet solved:** status eligibility semantics for DISPENSE/REVERSAL phases, cross-service outcome lookup, old schema migrations, runtime scheduling/security, process crash/restart and full lifecycle writer fencing. Existing payments with final authorization but unknown dispense/reversal are not in scope of this authorization-only backfill.


## CI #585 — historical orphan authorization recovery registration verified (2026-11-15)

- [CI #585](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43757152477) **SUCCESS** for exact code SHA `ff08ac701fc171a06fa47e28a5a8d5de3ba8cd86`. Change detection and Build, Test & Coverage succeeded; unrelated frontend/Terraform jobs were correctly skipped.
- Verified the completed Maven job logs: `payment-integration-service` **46 tests executed, 0 failures, 0 errors, 0 skips**. `JdbcPaymentRecoveryRepositoryIntegrationTest`: **7/7**, including all three new PostgreSQL/Testcontainers orphan-backfill tests.
- Verified age-gated and idempotent registration of historical PENDING records missing recovery work, exclusion of completed issuer responses and preservation of existing review rows, and concurrency-safe registration across competing scanners.
- **Only recovery inspection work is registered.** No authorization/financial effects, automatic UNKNOWN resolution, operational scheduling, genuine JVM crash/restart, global lifecycle writer fencing, or dispense/reversal recovery is established by this CI run. LIFE-09-09 remains **PARTIAL**; PR #6 remains draft/unmerged. This evidence entry follows the tested source commit.


## LIFE-09-09 — recovery lease-fenced uncertainty write (CI PENDING)

- Added `JdbcPaymentLifecycleRepository.markAuthorizationUnknownWithRecoveryLease`, an inspection-only **PENDING -> UNKNOWN** update. The method locks the recovery-work row, verifies the active AUTHORIZATION claim by token and PostgreSQL wall-clock expiry, then uses version CAS and a second lease predicate to update only an unresolved payment, all on one JDBC connection/transaction.
- Added two PostgreSQL/Testcontainers integration tests (TC-09-009-FENCE-WRITE and TC-09-009-FENCE-ISSUER): stale lease after reclamation cannot update; current lease may mark UNKNOWN once; committed synthetic issuer 00 is immutable through this recovery method.
- **CI PENDING.** The earlier CI #585 verification (46 tests) does not verify these new changes. Expected 48 payment-module tests if all run.
- **Scope limitation:** only the new recovery-owned uncertainty mutation is token-fenced. Ordinary `saveTransition` / `saveIssuerDecision` are not globally ownership-fenced, and no automated authoritative reconciliation, genuine JVM kill/restart, dispense/reversal recovery, downstream external effects, or production migration is implemented. LIFE-09-09 remains PARTIAL.


## CI #587 — scoped stale-worker authorization-uncertainty fencing verified (2026-11-16)

- [CI #587](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43822130047) **SUCCESS** against exact source SHA `14d6f1fefbf7fe84962be808f9ecedd1d4975abb`. Detect changed areas and Java Build, Test & Coverage succeeded; frontend/Terraform selectively skipped.
- Inspected completed Java job `133147583400`: `payment-integration-service` **48 tests run, 0 failures, 0 errors, 0 skipped**; `JdbcPaymentLifecycleRepositoryIntegrationTest` **8/8**. The two new TC-09-009-FENCE-WRITE / TC-09-009-FENCE-ISSUER PostgreSQL tests were executed with the module.
- Verified behavior is **narrow**: leased recovery inspector may mark unresolved PENDING authorization UNKNOWN through token, phase, expiry and version CAS; stale/replaced token fails; committed issuer 00 cannot be overwritten through that method. This does **not** globally fence ordinary `saveTransition` or `saveIssuerDecision` live paths, nor prove external effect idempotency, process crash/restart, source-of-truth reconciliation or dispense/reversal recovery.
- LIFE-09-09 remains **PARTIAL**. This evidence-only commit follows the tested source SHA.


## LIFE-09-09 issuer/recovery ordering regression (CI PENDING)

- Two additional PostgreSQL/Testcontainers tests exercise the distinct **issuer-first** (committed 51 is immutable) and **recovery-first** (UNKNOWN CAS wins, stale issuer 00 rejected) orderings. They operate on committed rows from independent JDBC repositories; no mocks replace the database coordination.
- **CI PENDING** for source commit `e05cd8054122150547047e44f4b7f48bb56539e6`. Expected payment module total 50 tests; CI #587's 48 passing tests cover the earlier code only.
- **Correctness caveat:** The tests prove protection against stale database writes, NOT that a late external issuer response has been authoritatively reconciled. The synchronous live processing path has no durable ownership lease. A recovery worker can mark PENDING UNKNOWN while an issuer fixture computation remains active, leading to a durable UNKNOWN and rejected late decision. A live-processing ownership protocol (including takeover policy) and external status evidence must precede global transition fencing. No production-ready solution is claimed.


## CI #588 — synthetic issuer vs recovery ordering verified (2026-11-16)

- [CI #588](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43823964804) **SUCCESS**, exact source SHA `e05cd8054122150547047e44f4b7f48bb56539e6`. Change detection and Java Build/Test/Coverage passed; selective Terraform/frontend jobs skipped.
- Verified from Java job `133153313930`: `payment-integration-service` **50 tests executed, 0 failures, 0 errors, 0 skips**; `JdbcPaymentLifecycleRepositoryIntegrationTest` **10/10**. Both new issuer-first and recovery-first PostgreSQL cases passed.
- The tests verify immutable final issuer 51 against a late recovery write, and the stale issuer 00 rejection after recovery commits UNKNOWN. They do **not** prove coordination with an active external issuer operation or safe automated takeover. Genuine simultaneous lock-contention tests, processing ownership protocol, source-of-truth reconciliation, process-death restart, and dispense/reversal recovery remain OPEN. LIFE-09-09 remains **PARTIAL**.


## LIFE-09-09 initial original-processing ownership reservation (CI PENDING)

- New review/test DDL columns `processing_token`, `processing_until` on `payment_recovery_work` with paired-null constraint. `JdbcPaymentRecoveryRepository.reserveOriginalProcessing` acquires a one-time exclusive, bounded reservation for original PENDING/version-0 payment, never steals expired reservations. A matching token can release it; separate recovery `claimNext` excludes unexpired original processing.
- Recovery `markAuthorizationUnknownWithRecoveryLease` now checks no active original processing both while locking work row and at the fenced update. Expired processing reservation permits inspection only, not external replay.
- Two PostgreSQL/Testcontainers tests: TC-09-009-PROCESSING-ACTIVE and TC-09-009-PROCESSING-EXPIRED. **CI PENDING** against code commit `f37a65bd11ac06b9ba7d3cd2d07e920c93c9ec12`; expected payment suite **52**, previous 50 from successful #588.
- **Unresolved:** existing orchestrator does not yet acquire/release original processing claim, so live fraud/issuer calls are NOT protected end-to-end. Regular `saveIssuerDecision` is not processing-token fenced; external effects cannot be retried on expiry. Claim release policy after indeterminate external status, true process kill/restart and source reconciliation remain design gates. No deployment migration or full LIFE-09-09 acceptance.


### One-time reservation correction, post-increment review (CI PENDING)

- The processing reservation originally cleared its token on release, inadvertently allowing a new original-processing claim. Added persistent `processing_started` flag and atomic claim predicate to prevent this. The flag remains TRUE after token release or expiry. Regression assertion added to TC-09-009-PROCESSING-ACTIVE.
- Corrected source commit `ece7213059dd9835193faa2c582a311d26fc2496`; this amendment supersedes the earlier `f37a65bd` source for evidence purposes. **Do not mark CI verified until Maven logs for the corrected SHA show 52 tests executed.**


## CI #593 — durable single-use original-processing reservation verified (2026-11-16)

- [CI #593](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43825923063) **SUCCESS** on exact corrected source SHA `ece7213059dd9835193faa2c582a311d26fc2496`. Detect changed areas and Java Build, Test & Coverage passed; unrelated Terraform/frontend jobs skipped.
- Inspected Java job `133159787730`: **52 payment-module tests, 0 failures, 0 errors, 0 skipped**, including all **9** PostgreSQL/Testcontainers `JdbcPaymentRecoveryRepositoryIntegrationTest` tests. Processing reservation exclusivity, active owner recovery exclusion, release without reacquisition, and expiry permitting inspection but not a new original claim are verified.
- The persistent `processing_started` fix is part of this tested source; previous code/test SHA `f37a65bd` is superseded. No newly claimed verification of live orchestrator integration, token-fenced issuer persistence, actual external issuer idempotency, genuine process-death restart, production migrations, or dispense/reversal recovery. LIFE-09-09 remains **PARTIAL**.


## LIFE-09-09 — opt-in processing-token-fenced issuer stage (CI PENDING)

- Added `saveIssuerDecisionWithProcessingClaim` to the JDBC lifecycle repository and command service. It locks the active original AUTHORIZATION processing reservation, validates token/expiry/READY status, performs issuer-response + lifecycle version CAS, and clears the token atomically in the same PostgreSQL transaction. The persistent `processing_started` marker remains TRUE. Legacy `saveIssuerDecision` SQL now rejects issuer completion after this reservation is ever started.
- Added opt-in `SyntheticPaymentAuthorizationOrchestrator` constructor with recovery repository and processing lease. After fraud CONTINUE, it acquires one-time processing ownership before resolving the synthetic funds fixture, then saves the issuer result through the fenced method. Identical replay remains read-only. No automatic retry on missing/failed fixture: leave original PENDING for inspection after lease expiry.
- Added three PostgreSQL/Testcontainers tests TC-09-009-OWNED-REPLAY / OWNED-BYPASS / OWNED-EXPIRED. **CI PENDING** against corrected test commit `cb08b8e6fcadc583f0e0395851671dbd1a811ac6`; expected **55 payment integration module tests**, previous confirmed 52 from #593. Do not infer a pass from workflow creation alone.
- **Explicit gaps:** fraud assessment occurs before the ownership reservation; default existing orchestrator constructor is not enrolled; other lifecycle writers are not globally fenced. The injected issuer fixture is not an authoritative external issuer API. No network-effect idempotency contract, JVM kill/restart proof, reconciliation operator, dispense/reversal recovery or production schema migration. LIFE-09-09 **PARTIAL**.


### Generic authorization writer bypass protection (CI PENDING)

- Follow-up review identified an unfenced `saveTransition` path that could transition authorization after processing_started=TRUE, without using `saveIssuerDecisionWithProcessingClaim`. SQL now rejects authorization-status changes via this generic path after reservation was ever started, while preserving separate dispense/reversal transitions.
- Added PostgreSQL integration case TC-09-009-OWNED-TRANSITION asserting denial of generic approval while reservation active and generic decline after release. Updated test source commit `d839104741b313e61a65cc091ca7e609414fd92c`, expected payment module **56** tests. **CI PENDING**. The previous expected 55 count does not include this bypass regression.
- This is bounded authorization-writer fencing for explicitly enrolled payments only, not comprehensive processing ownership across fraud, external issuer, dispensing or reversal.


## CI #600 — token-fenced synthetic issuer processing verified (2026-11-16)

- [CI #600](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43828083005) **SUCCESS** at exact code/test SHA `d839104741b313e61a65cc091ca7e609414fd92c`. Detect changed areas and Build, Test & Coverage passed; unrelated Terraform/frontend jobs skipped.
- Inspected completed Java job `133166629756`: `payment-integration-service` **56 tests, 0 failures, 0 errors, 0 skips**. `JdbcPaymentLifecycleRepositoryIntegrationTest` **11/11** and `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` **8/8** include the four new test methods.
- Demonstrated opt-in reservation before synthetic funds resolution, token/lease-gated issuer 00 persistence and replay, refusal of legacy issuer and generic authorization writer bypass on enrolled payments, and expired claim refusal with inspection-only fallback.
- **Remaining boundaries:** the injected fraud assessment still runs before ownership acquisition, default orchestrator construction stays unenrolled, other lifecycle phases are not covered, and external issuer authority, true JVM termination/restart, production schema migrations, dispense/reversal recovery and reconciliation remain unimplemented. LIFE-09-09 **PARTIAL**. This is an evidence-only documentation update following the verified source SHA.


## LIFE-09-09 — owned synthetic fraud-through-issuer stage (CI PENDING)

- Added `SyntheticPaymentFraudAssessmentService.submitAndAssessOwned`: create PENDING + recovery work atomically; replay never reacquires nor reassesses; original created request obtains single-use processing reservation before invoking injected fraud port. A CONTINUE outcome retains the identical claim for issuer; BLOCKED/UNAVAILABLE commits DECLINED/UNKNOWN using the new token-fenced fraud persistence method.
- `JdbcPaymentLifecycleRepository.saveFraudOutcomeWithProcessingClaim` locks the work row, checks active token/phase/READY/DB-time expiry, version-CAS writes terminal fraud authorization state, and clears token in one JDBC transaction without resetting `processing_started`. Stale owner cannot override recorded issuer result or safely retry any external operation.
- Updated the opt-in `SyntheticPaymentAuthorizationOrchestrator` to use the owned fraud submission and carry its processing claim through issuer commit; legacy constructors retain non-enrolled behaviour. Added 3 PostgreSQL integration tests TC-09-009-OWNED-FRAUD-A/T/E. **CI PENDING** for exact test commit `137b88ee08018f36c4f232c6607d7fa4ea1ec500`; expected 59 payment-module tests, previous verified baseline CI #600 56.
- **Boundaries:** the integrated path is opt-in and uses injected synthetic fraud/issuer fixtures. Claim expiry leaves a conservative unresolved state, but does not prove authoritative downstream outcome reconciliation, full processing completion under crash, actual separate-JVM termination/restart, default entrypoint ownership, dispense/reversal recovery or production migration. LIFE-09-09 remains PARTIAL.


## CI #605 — original processing ownership spanning synthetic fraud and issuer stages verified (2026-11-16)

- [CI #605](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43830132072) **SUCCESS** on exact tested source SHA `137b88ee08018f36c4f232c6607d7fa4ea1ec500`. Change detection and Java Build, Test & Coverage succeeded; unrelated frontend/Terraform jobs skipped by selective CI.
- Inspected completed Java job `133173400363`: `payment-integration-service` **59 tests run, 0 failures, 0 errors, 0 skipped**; `SyntheticPaymentFraudAssessmentServiceIntegrationTest` **6/6**, `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` **8/8**. New TC-09-009-OWNED-FRAUD-A/T/E executed against PostgreSQL/Testcontainers.
- Verified opt-in one-time processing reservation occurs after durable PENDING creation and before injected fraud call; replay does not re-assess; fraud DECLINED/UNKNOWN persists only through original token/lease-gated CAS, expired worker cannot commit and later recovery remains inspection-only. Fraud CONTINUE retains the processing claim for the separate synthetic issuer stage.
- **Not established:** default entrypoint enforcement, authenticated/live downstream services, authoritative status/provenance reconciliation, actual JVM termination/restart of owned processing, processing ownership for dispense/reversal, deployed schema migration or external effects exactly-once. LIFE-09-09 remains **PARTIAL**; these documentation-only changes follow the tested SHA.


## LIFE-09-09 — genuine JVM termination and separate JVM inspection restart (CI PENDING)

- Added `PaymentOwnedAuthorizationCrashProbeMain` test-only Java entrypoint and `PaymentOwnedAuthorizationJvmRestartIntegrationTest` using the real `ProcessBuilder` and `destroyForcibly` forced-termination pattern already used in Spec 06. Child A durably creates synthetic PENDING payment + recovery work, takes one-time original processing ownership and blocks in the synthetic fraud client. Parent observes the marker and checks PENDING/version 0/no issuer response and recovery-claim exclusion before forcibly terminating child A. After processing lease expiry, child B (a new JVM) observes unchanged persisted PENDING, cannot re-acquire original authorization ownership, does not re-invoke fraud, claims recovery **inspection only**, and records REVIEW.
- Expected one additional PostgreSQL/Testcontainers payment integration test, from **59 (CI #605 verified)** to **60**. Exact test source SHA `b9449e2ffa53ac680771caa02d480f7035357214`; **CI PENDING** until completed job/Maven logs confirm it ran and succeeded.
- This is an actual child-JVM process termination and restart at the **pre-fraud-outcome** boundary, not an exception simulation; it does not duplicate the Spec 06 after-DB-commit/pre-HTTP-response kill scenario. It does **not** demonstrate an actual external fraud/issuer call, downstream authoritative evidence, exactly-once financial effects, production operational restart behaviour, schema deployment or dispense/reversal recovery. LIFE-09-09 still PARTIAL.


## CI #607 — genuine child-JVM death and inspection-only restart verified (2026-11-16)

- [CI #607](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43832194235) **SUCCESS**, exact code/test SHA `b9449e2ffa53ac680771caa02d480f7035357214`. Java job `133180148771` executed `payment-integration-service` **60 tests, 0 failures, 0 errors, 0 skips**; `PaymentOwnedAuthorizationJvmRestartIntegrationTest` **1/1 PASS** (4.379 s). Frontend/Terraform selectively skipped.
- This test uses a real force-terminated child JVM after a durable original processing reservation and before synthetic fraud outcome, followed by a **different JVM** against the same PostgreSQL. The restarted process confirms PENDING/no issuer response is unchanged, never reacquires or replays original fraud work, and only marks recovery inspection REVIEW once the processing lease expires. The evidence is distinct from Spec 06's already tested crash after commit/before HTTP response.
- **Scope limits:** no live network issuer/fraud calls, authoritative downstream evidence, duplicate effect reconciliation, production rollout or real process restart during dispense/reversal. LIFE-09-09 remains **PARTIAL**. These documentation-only edits follow the tested source SHA.


## LIFE-09-09 — inspection-only reconciliation evidence ledger (CI PENDING)

- Proposed/test-only PostgreSQL `payment_reconciliation_evidence` is append-once per payment+AUTHORIZATION phase. Evidence fields are source system, source reference, matching canonical request fingerprint, hex evidence digest, and observed APPROVED/DECLINED/UNKNOWN candidate. No card, account or raw issuer message fields are persisted.
- `JdbcPaymentRecoveryRepository.recordAuthorizationEvidence` requires a live AUTHORIZATION recovery lease and no current original-processing reservation, locks the work row for fencing, checks actual payment PENDING/UNKNOWN and no committed issuer response, and validates correlation against stored request fingerprint. Returns RECORDED or IDENTICAL_REPLAY; wrong fingerprint, changed evidence or stale lease fail closed. `findAuthorizationEvidence` is a read-only lookup. No lifecycle update occurs.
- Three PostgreSQL/Testcontainers tests added: TC-09-009-EVIDENCE-REPLAY, -CONFLICT, -LEASE. **CI PENDING** at source/test SHA `c66d1871d647a77f0cdfa5558ef8546a0c0b6963`, expected **63 payment-module tests**, baseline CI #607 **60 verified**.
- **Trust boundary:** the repository accepts caller-supplied source identity and digest. Neither is independently authenticated by this method, so it MUST NOT be described as authoritative issuer evidence or used to commit 00/51. A future authenticated status adapter, verifiable provenance, freshness and contradiction handling, operator review and reconciliation outcome state machine remain prerequisites. No external retry, financial effects, migration or dispense/reversal recovery. LIFE-09-09 PARTIAL.


## CI #609 — lease-fenced inspection evidence ledger verified (2026-11-16)

- [CI #609](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43834224969) **SUCCESS** against exact source/test SHA `c66d1871d647a77f0cdfa5558ef8546a0c0b6963`. Inspected Java job `133186950660`: **63 payment-module tests, 0 failures, 0 errors, 0 skipped**; `JdbcPaymentRecoveryRepositoryIntegrationTest` **12/12**. Unrelated frontend/Terraform skipped by selective execution.
- TC-09-009-EVIDENCE-REPLAY / -CONFLICT / -LEASE are **CI-VERIFIED** for immutable inspection candidate persistence, exact replay, canonical fingerprint correlation, conflict denial, stale inspection lease fencing and unchanged PENDING/UNKNOWN payment state.
- The evidence source identifier and digest remain **caller-supplied and unauthenticated**; this test does not verify issuer authority, provenance signature, freshness, contradictory-source adjudication, reconciliation-to-lifecycle transition, real issuer idempotency or dispense/reversal. No automatic payment approval is permitted; LIFE-09-09 remains **PARTIAL**. This evidence-only documentation commit follows the tested source SHA.


## LIFE-09-09 — signed synthetic inspection source boundary (CI PENDING)

- Added `VerifiedAuthorizationEvidenceGateway`, an **opt-in synthetic** validation boundary for evidence candidate writes. It requires a current allowlisted (sourceSystem,keyId) from a caller-supplied secret resolver, canonical domain-separated length-prefixed envelope HMAC-SHA256, correct signed payment ID and immutable command fingerprint, and observation timestamp between now minus five minutes and now plus 30 seconds. No key is stored in payment database or logged; test keys are synthetic fixtures only.
- Accepted observations pass to the pre-existing JDBC evidence repository's active recovery lease/fingerprint check; the gateway itself cannot change authorization/issuer codes or reissue requests.
- Four PostgreSQL/Testcontainers tests added: TC-09-009-SIGNED-A/T/F/L; **CI PENDING** for exact source SHA `19d41f81518e8e306a3f9074537e597623a1e4c0`. Expected **67** payment tests versus CI #609 verified **63**.
- **Non-production limitations / bypass:** The repository still exposes the original `recordAuthorizationEvidence` directly, so HMAC validation is not universally enforced. The injected secret-key resolver is not connected to IAM/Secrets Manager, and there is no authenticated network adapter or external financial source-of-truth. HMAC proves possession of a configured key, not correctness of outcome; claims about issuer authority, financial status resolution, cross-source arbitration, anti-replay nonce/key rotation, signing-event timestamps or security approval are NOT supported. LIFE-09-09 remains PARTIAL; evidence remains inspection-only.


## Architecture decision — ISO 8583 messaging versus signed reconciliation evidence (2026-11-16)

- **Financial messaging:** ISO 8583 remains the payment authorization/request-response interchange format for the synthetic ATM domain and any future appropriately integrated network adapters. Network-specific MTI, DE3, DE4, DE7, DE11 (STAN), DE37 (RRN), DE39 (issuer response), and applicable DE90 (original-data elements) remain relevant for correlation. Relevant acquirer, issuer, channel, transaction window and routing context must also be validated according to the actual integration contract; STAN or RRN alone is not globally unique.
- **Internal persistence:** The payment lifecycle and recovery inspection ledger are internal domain/data models. A UUID/request fingerprint provides internal identity and integrity correlation only; it cannot alone prove that a response belongs to the original network financial transaction.
- **Evidence signing:** `VerifiedAuthorizationEvidenceGateway.canonicalBytes` uses a versioned, domain-separated, length-prefixed binary envelope solely to authenticate the integrity of an internal synthetic evidence observation with HMAC-SHA256. It is **not** an ISO 8583 message or a substitute for network ISO 8583 MAC controls (such as DE64/DE128 where applicable). Raw ISO messages, PAN/cardholder data, and payment credentials are intentionally excluded from this evidence envelope.
- **Source of truth:** A cryptographically valid signature proves possession of the configured signing key—not that the observed issuer outcome is authoritative, final, or correctly network-correlated. Before any future lifecycle mutation, implement and test an authenticated downstream adapter, protocol-specific cross-system correlation, evidence provenance and freshness, key custody/rotation, contradictions and human-reviewed exceptions. Keep inspection-only enforcement in the current slice.
- **Scope and verification:** Java method documentation clarified in comment-only code commit `6a20fa8554b5338b3458fb50e590985329c92f82`. This does not change protocol logic. The four new signed-evidence tests in CI #611 must be verified separately; the last confirmed payment-suite baseline was CI #609 (63/63). This is an architecture explanation, **not evidence of ISO 8583 network integration**.


## CI #612 — signed synthetic evidence boundary verified (2026-11-16)

- [CI #612](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43837641434) **SUCCESS** on exact source SHA `6a20fa8554b5338b3458fb50e590985329c92f82`. Java job `133198326334`: **67 payment-module tests, 0 failures, 0 errors, 0 skips**; `VerifiedAuthorizationEvidenceGatewayIntegrationTest` **4/4** (8.283 seconds). Unrelated Terraform and frontend jobs were selectively skipped.
- TC-09-009-SIGNED-A/T/F/L are **CI-VERIFIED** for synthetic HMAC-SHA256 signed observation validation with injected allowlisted key resolver, timestamp freshness, payment/request correlation, and active recovery lease fencing. No test commits a payment authorization based on observed evidence.
- This run includes the comment-only ISO 8583/internal signed envelope clarification at the tested SHA; ISO financial interchange messages and network MACs are distinct from the custom internal evidence-signing envelope.
- **Limits:** `recordAuthorizationEvidence` still exposes a direct caller-supplied (unverified) repository path; key resolver is not integrated with authenticated issuer transport or production key custody; signed evidence authenticity is not authoritative financial finality. Network ISO 8583 correlation, cross-source contradiction policy, controlled lifecycle resolution and dispense/reversal remain open. LIFE-09-09 stays PARTIAL. CI #611 was cancelled; CI #612 is the applicable PASS.


## LIFE-09-09 — remove public unverified evidence-write API (CI PENDING)

- Changed `JdbcPaymentRecoveryRepository.recordAuthorizationEvidence` from public to package-private, retaining it as an internal primitive used by `VerifiedAuthorizationEvidenceGateway` and package-local repository tests. External Java packages now have no public method to record caller-provided, unsigned evidence through this repository. No payment lifecycle mutation or issuer retry added.
- Added `VerifiedAuthorizationEvidenceGatewayIntegrationTest.tc09009UnverifiedEvidencePersistenceIsNotPublicApi` asserting the raw write method is not public/protected and the verified gateway remains public. **CI PENDING**, source/test SHA `3260e0ac0956d893f01f559d555725ce8395dfb4`, expected **68** payment-module tests, compared with CI #612's verified **67**.
- **Trust caveat:** Java package visibility is an API-design boundary only. Same-package code, runtime reflection with sufficient permissions, and direct SQL access remain capable of bypass. The system is not integrated with authenticated issuer infrastructure, key custody, enforceable DB privileges, multiple-source verification, operator adjudication or actual authoritative reconciliation. Avoid claiming global signature-enforcement. LIFE-09-09 PARTIAL.


## LIFE-09-09 — PostgreSQL append-only evidence writer separation (CI PENDING)

- Added review/test-only `docs/sql/09-payment-reconciliation-evidence-privileges.sql`, requiring separately provisioned `payment_recovery_reader` and `payment_evidence_writer` roles; revokes PUBLIC evidence-table privileges, grants SELECT to reader and SELECT+INSERT to writer, and grants neither UPDATE nor DELETE. Requires separate owner/migration role and no role ownership/inheritance bypass for runtime logins.
- Added `PaymentReconciliationEvidencePrivilegesIntegrationTest.tc09009ReaderCannotForgeEvidenceAndWriterCannotMutateRecordedEvidence` to verify reader INSERT fails, writer INSERT succeeds, writer UPDATE/DELETE fail, and the inserted observation is unchanged. This intentionally demonstrates the remaining risk: possession of writer DB privileges can insert bogus evidence without verifying its signature. A real authenticated adapter must solely own writer credentials; SQL ACLs cannot establish financial source-of-truth or prevent privileged database operators from modifying records.
- The Java raw evidence write primitive remains package-private (prior pending test) and gateway signature validation remains opt-in; no deployment wiring, source IAM, key custody, PostgreSQL grants migration, or authoritative lifecycle reconciliation is completed. Source/test commit `c98f71aab0300df9792941c0e04634fa839ebf1e`. Expected **69 payment tests** (67 in verified CI #612 + 1 API boundary + 1 ACL case). **CI PENDING**. LIFE-09-09 PARTIAL.


## CI #615 — evidence public API and PostgreSQL ACL tests verified (2026-11-16)

- [CI #615](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43840827845) **SUCCESS** at exact tested code/test commit `c98f71aab0300df9792941c0e04634fa839ebf1e`. Completed Java job `133208990863`: `payment-integration-service` **69 tests, 0 failures, 0 errors, 0 skips**; `VerifiedAuthorizationEvidenceGatewayIntegrationTest` **5/5** (8.017 s); `PaymentReconciliationEvidencePrivilegesIntegrationTest` **1/1** (2.020 s). Frontend/Terraform were selectively skipped.
- TC-09-009-SIGNED-API **CI-VERIFIED**: the raw JDBC evidence-write method is package-private, and the signed observation gateway is the publicly exposed Java verification interface. TC-09-009-EVIDENCE-ACL **CI-VERIFIED**: in a PostgreSQL Testcontainers role harness, inspection reader cannot INSERT, evidence writer can INSERT but cannot UPDATE/DELETE. Existing observation remains intact.
- **Scope**: the ACL script is review/test-only, requiring separately provisioned non-runtime database role ownership, credential and network isolation, and audited deployment; it is not a production migration. A privileged SQL writer can still insert unauthenticated values, and same-package code can still call the raw method. HMAC validates synthetic-source key possession, not authoritative ISO 8583 network outcome. No actual issuer reconciliation or reversal/dispense recovery has been established. LIFE-09-09 **PARTIAL**. Documentation-only changes after verified SHA.


## LIFE-09-09 — ISO 8583 original transaction correlation verifier (CI PENDING)

- New `SyntheticIso8583CorrelationVerifier` reads the persisted synthetic payment identity and compares DE11/DE37/DE7 plus terminal ID, amount, currency, processing code and request fingerprint. It also requires strict equality between an observation's routing tuple and an **independently supplied expected** (synthetic acquirer, forwarder, source node, original MTI=0100) routing context.
- Four PostgreSQL/Testcontainers tests TC-09-009-ISO-MATCH / -ROUTE / -IDENTITY / -MISSING validate exact match, mismatched routing, changed immutable ISO attributes, and absent payment. **CI PENDING** for code/test SHA `e8afba187d8aeb28ae088e3d3c90795ed7db29cc`; expected **73** payment tests vs CI #615 verified **69**.
- **Critical scope limitations:** This module verifies only a synthetic persisted subset. Acquirer/forwarder/source-node context has **not been persisted** to the payment schema and must be supplied from separately trusted configuration, not the same untrusted observation. The new verifier is **not connected to the signed-evidence gateway**: a signed observation currently does not bind the full ISO identity/routing tuple; no gateway-to-correlation atomicity is claimed. No ISO wire parser, DE90/year-window context, network issuer authentication/MAC, authoritative source-of-truth inquiry or lifecycle reconciliation/dispense/reversal effects have been implemented. LIFE-09-09 stays PARTIAL.


## CI #617 — synthetic ISO 8583 original transaction correlation verified (2026-11-16)

- [CI #617](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43843062231) **SUCCESS** for tested source/test commit `e8afba187d8aeb28ae088e3d3c90795ed7db29cc`. Java job `133216575998`: `payment-integration-service` **73 tests, 0 failures, 0 errors, 0 skipped**; `SyntheticIso8583CorrelationVerifierIntegrationTest` **4/4** (8.195 s). Frontend and Terraform skipped by selective workflow.
- TC-09-009-ISO-MATCH/-ROUTE/-IDENTITY/-MISSING are **CI-VERIFIED** for exact original payment DE11 STAN, DE37 RRN, DE7, terminal, amount, currency, processing code, fingerprint, and independently supplied synthetic routing-context checks. The verifier reads PostgreSQL and never changes authorization, sends issuer calls, or dispenses/reverses.
- **Open boundaries**: synthetic acquiring/forwarding/source node attributes are not yet persisted with the original payment, and trusted routing is separately supplied rather than independently proven. The verifier is not integrated into the signed evidence gateway and does not establish signed full-tuple provenance, ISO network MAC, issuer authority, DE90/year-window disambiguation or authoritative reconciliation. LIFE-09-09 remains **PARTIAL**. Documentation-only commits follow the exact CI-tested SHA.


## LIFE-09-09 — once-only persisted original routing context (CI PENDING)

- Added review-only `payment_original_routing` to `docs/sql/09-payment-lifecycle-postgresql.sql`; one routing row per payment UUID with synthetic acquiring institution, forwarding institution, source node and original MTI=0100. No production migration applied.
- `JdbcOriginalPaymentRoutingRepository.captureBeforeProcessing` acquires the payment recovery work-row lock and only inserts a trusted acquisition-supplied route while original PENDING/version-zero processing has **never started**. Identical pre-processing replay accepted; conflicting registration and any post-processing backfill denied, including after the original claim is released. `SyntheticIso8583CorrelationVerifier.requirePersistedCorrelated` requires a stored snapshot and fails closed otherwise; read-only.
- Added 5 PostgreSQL/Testcontainers integration tests TC-09-009-ROUTE-SNAPSHOT / -CONFLICT / -MISSING / -FROZEN / -NOBACKFILL at source/test commit `50faaaddd4337d71bc99fa337e2114b3682db815`. **CI PENDING**, expected **78 payment-module tests** (CI #617 verified 73).
- **Outstanding limitations:** Original payment creation/processing is not yet forced to capture routing, so existing paths may lack the snapshot and are not thereby proof of trusted network route. Route supplied by the acquisition caller is not authenticated here, and table-owner/direct SQL updates are not cryptographically prevented. Signed `VerifiedAuthorizationEvidenceGateway` does not yet bind the full ISO transaction/route tuple and does not call `requirePersistedCorrelated`. No real ISO 8583 network MAC, DE90/year context, issuer authority, outcome reconciliation, dispense/reversal or production rollout. LIFE-09-09 PARTIAL.


## CI #623 — original routing snapshot persistence verified (2026-11-16)

- [CI #623](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43846298827) **SUCCESS** at exact tested code/test commit `50faaaddd4337d71bc99fa337e2114b3682db815`. Completed Java job `133227465537`: **78 payment-integration-service tests, 0 failures, 0 errors, 0 skipped**; `JdbcOriginalPaymentRoutingRepositoryIntegrationTest` **5/5** (11.30 s). Frontend and Terraform were selectively skipped.
- TC-09-009-ROUTE-SNAPSHOT / -CONFLICT / -MISSING / -FROZEN / -NOBACKFILL **CI-VERIFIED**. Repository permits one original route snapshot while payment remains PENDING/version 0 with original processing never started, accepts identical pre-processing replay, rejects conflicting overwrite and any post-processing capture/backfill; read-only verifier rejects a missing or mismatched persisted route.
- **Open limitations:** Original processing can still begin without mandatory route capture, so a stored snapshot is not guaranteed for every payment. An upstream caller supplies the original route and its authenticity is not checked by this repository. No enforced signed-evidence binding for full ISO 8583 original identity/routing, no live network MAC/issuer status inquiry, no financial lifecycle reconciliation or dispense/reversal recovery; DDL is review/test-only, not a production migration. LIFE-09-09 remains **PARTIAL**. This evidence-only document update follows the tested source SHA.


## LIFE-09-09 — opt-in mandatory routing at owned original authorization boundary (CI PENDING)

- New strict `SyntheticPaymentAuthorizationOrchestrator.authorizeWithRoute` requires a non-null acquisition-supplied trusted routing context and `JdbcOriginalPaymentRoutingRepository` in an owned-processing configuration. Underlying `submitAndAssessOwnedWithRoute` captures the original route before reserving original processing and before invoking the synthetic fraud client; a replay must match previously stored route or fails closed. Never invent routing during recovery and never repeat fraud/issuer fixture on replay.
- Added four PostgreSQL/Testcontainers tests TC-09-009-ROUTED-ENTRY-OK/-CONFLICT/-MISSING/-LEGACY at source/test SHA `354203867550f561a94012152ce14fd91f9f2b5c`, **CI PENDING**; expected **82 payment-module tests** vs CI #623's verified 78.
- **Limitations:** The legacy `authorize` entrypoint and owned `submitAndAssessOwned` method still accept transactions without routing. Strict integration is opt-in, not universal. The acquisition caller's route still needs independent authentication and approved production key/role custody; a remote verifier is not present. Signed evidence does not bind or validate the complete original ISO transaction/route, no external issuer truth/reconciliation or dispense/reversal recovery. LIFE-09-09 PARTIAL.


## CI #626 — opt-in route-aware owned authorization entrypoint verified (2026-11-16)

- [CI #626](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43849557263) **SUCCESS** on exact source/test SHA `354203867550f561a94012152ce14fd91f9f2b5c`. Java job `133238547887`: `payment-integration-service` **82 tests, 0 failures, 0 errors, 0 skipped**; `SyntheticOwnedRoutingAuthorizationIntegrationTest` **4/4** (8.465s). Frontend/Terraform selectively skipped.
- TC-09-009-ROUTED-ENTRY-OK/-CONFLICT/-MISSING/-LEGACY **CI-VERIFIED**: the new opt-in owned authorization entrypoint captures acquisition-supplied original routing before original processing reservation and synthetic fraud/issuer, replays identical original without duplicate effects, and rejects conflicting/missing routes or attempts to backfill after original processing started.
- **Scope:** Legacy `authorize` and `submitAndAssessOwned` remain available without mandatory routing capture. Acquisition-side routing source is not independently authenticated, and signed reconciliation evidence is not yet bound to original ISO transaction/routing context. No production issuer authority, financial reconciliation, dispense/reversal recovery or deployed migration is demonstrated. LIFE-09-09 remains **PARTIAL**. Documentation-only changes follow tested SHA.


## LIFE-09-09 — signed V2 original transaction + persisted route correlation (CI PENDING)

- Opt-in `VerifiedAuthorizationEvidenceGateway` constructor now requires `SyntheticIso8583CorrelationVerifier`; `verifyAndRecordCorrelated` verifies HMAC-SHA256 over a **V2 domain-separated envelope** binding original persisted synthetic ISO identity (terminal ID, DE11 STAN, DE37 RRN, original DE7, amount, currency, processing code, request fingerprint), acquiring/forwarding institution, source node, MTI=0100 and source evidence fields before requiring `requirePersistedCorrelated` match, then writing through the existing lease-fenced immutable ledger. A V2-configured gateway refuses the legacy V1 `verifyAndRecord` method. The existing V1 fixture constructor remains intentionally separate.
- Four PostgreSQL integration tests TC-09-009-SIGNED-ISO-V2-OK/-MISMATCH/-TAMPER/-MISSING at source/test SHA `bdce430da6eadd7ad1c28fdfa1fc95f56f7b0f9c`; **CI PENDING**, expected **86 payment-module tests** vs CI #626 verified 82.
- **Security/engineering caveats:** Original route captured by trusted acquisition caller remains unauthenticated by a real network adapter; legacy V1 and legacy authorization entrypoints remain available outside V2 gateway. Separate correlation read and evidence insert are not an atomic snapshot against privileged SQL modification; durable evidence row does not persist signed complete ISO tuple or signing key/observation timestamp, so long-term audit/re-verification requires contract/storage design. No network ISO parsing or MAC, DE90/year-window disambiguation, independent issuer inquiry/provenance, authoritative payment outcome reconciliation, dispense/reversal recovery or production migration. LIFE-09-09 **PARTIAL**.


## CI #628 — signed original ISO 8583 synthetic identity V2 verified (2026-11-16)

- [CI #628](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43851958058) **SUCCESS** at exact source/test commit `bdce430da6eadd7ad1c28fdfa1fc95f56f7b0f9c`. Completed Java job `133246725701`: **86 payment-integration-service tests, 0 failures, 0 errors, 0 skips**; `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest` **4/4** (7.898s). Frontend/Terraform selectively skipped.
- TC-09-009-SIGNED-ISO-V2-OK/-MISMATCH/-TAMPER/-MISSING **CI-VERIFIED**. The opt-in V2 gateway HMAC-binds synthetic original DE11/DE37/DE7, terminal, amount/currency/processing code, original routing tuple, request fingerprint, source/digest/outcome/timestamp and matches persisted original identity/routing prior to a lease-fenced immutable evidence write. A validly signed but wrong acquirer/RRN is rejected, altered signed original fields and cross-payment presentation are rejected, missing original route and V1 gateway bypass against a V2-configured gateway fail closed. Ledger write still does not change authorization state.
- **Outstanding:** the legacy V1 fixture API remains available; upstream acquisition and issuer provenance are not authenticated by a real network adapter; complete V2 signing material and original tuple are not persisted for forensic re-verification; two-step correlation read + evidence insertion are not one atomic database snapshot; no real network ISO parsing/MAC/DE90-year context, production grants/migrations, authoritative reconciliation, dispense/reversal effects. LIFE-09-09 **PARTIAL**. Documentation-only updates follow exact tested SHA.


## LIFE-09-09 — atomic V2 original correlation and evidence write (CI PENDING)

- Refactored JDBC evidence insert/exact replay into shared `insertEvidenceOnConnection`. New package-internal `recordCorrelatedAuthorizationEvidence` opens a single transaction, fences active recovery work under `FOR UPDATE OF w,p`, checks original synthetic ISO identifier/amount/fingerprint against locked payment row, locks and rechecks separately captured routing row, and inserts or compares immutable evidence **before committing**. Gateway V2 now uses this path after HMAC verification; does not run a separate correlation read or issuer/financial operation.
- Added TC-09-009-V2-ATOMIC-LEASE and TC-09-009-V2-ATOMIC-ROUTE to `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest`. The lease case proves expired claim rejection and fresh claim success. The route case checks rejection of a privileged SQL route mutation **committed before** V2 correlation; it does not yet demonstrate simultaneous writer blocking under held locks. Exact code/test SHA `a0e22d28b08f00d1b87ec7d6619c1709d08c567b`; **CI PENDING**, expected **88 tests** from verified CI #628 baseline **86**.
- **Scope limitations:** work/payment/route row locks address concurrent ordinary DB updates on this path, not privileged bypass by data owners, role-sharing, trigger side effects, or source authenticity. Trusted acquisition and issuer provenance, durable signed V2 evidence material, real ISO network MAC/DE90 and authoritative reconciliation, dispense/reversal, production migration and full entrypoint cutover remain open. LIFE-09-09 PARTIAL.


## CI #632 failure investigation / corrective mapping (2026-11-16; CI PENDING)

- [CI #632](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43855393035), Java job `133258406595`, finished **FAILURE** on source/test SHA `a0e22d28b08f00d1b87ec7d6619c1709d08c567b`. Maven executed **88 payment integration tests: 2 assertion failures, 0 errors, 0 skipped**; the existing V2 negative cases `tc09009V2ValidSignatureForWrongAcquirerOrRrnFailsCorrelation` and `tc09009V2MissingOriginalRouteAndUnsignedLegacyPathFailClosed` expected `UntrustedObservationException` but received `ConflictingReconciliationEvidenceException` from the new atomic JDBC method. It rejected bad evidence but changed the gateway's error mapping.
- **Fix `7ad0131c174a12a5232029f7d49eab07686a4ecc`** restores the V2 gateway contract by translating only the JDBC correlation conflict to `UntrustedObservationException`. Stale-worker lease exceptions remain distinct; no test expectations changed, no acceptance of mismatched evidence was added. Atomic SQL transaction and row locks remain intact.
- Re-verification **PENDING** with expected **88/88** payment tests. Last **verified passing** baseline remains CI #628 at **86/86**. LIFE-09-09 PARTIAL; no claim of complete concurrent-writer blocking test or issuer-authoritative financial reconciliation.


## CI #633 failure / one remaining negative-test expectation corrected (2026-11-16)

- [CI #633](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43858071007) at code/test SHA `7ad0131c174a12a5232029f7d49eab07686a4ecc` **FAILURE** in Java job `133267485929`: **88 tests, 1 failure, 0 errors, 0 skipped**. The gateway's previous V2 mapping fix restored the existing two tests; `tc09009AtomicV2RejectsPreviouslyChangedRoute` still asserted an internal JDBC exception despite the expected public `UntrustedObservationException` being thrown. No evidence was accepted on this path.
- Test-only fix `22bdbee369cae53a8ee5f4b3247eb782ac0200c6` adjusts that specific exception assertion. The test continues to require missing persisted evidence, unchanged PENDING authorization and null issuer response. Atomic SQL locking and source verification code unchanged.
- **CI PENDING** for 88/88 re-verification. Last verified passing baseline remains CI #628 86/86. No concurrent-held-row lock blocking test is yet proven, and no external issuer financial authority or dispense/reversal is implemented. LIFE-09-09 PARTIAL.


## CI #634 — atomic V2 correlation/evidence gateway PASS (2026-11-16)

- [CI #634](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43860001058) **SUCCESS** for exact tested source/test SHA `22bdbee369cae53a8ee5f4b3247eb782ac0200c6`. Java job `133274081296`: **88 payment integration tests, 0 failures, 0 errors, 0 skipped**; `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest` **6/6** (12.90s). Frontend/Terraform skipped by selective CI.
- TC-09-009-V2-ATOMIC-LEASE and TC-09-009-V2-ATOMIC-ROUTE are **CI-VERIFIED**. The V2 gateway enters the new one-transaction JDBC path checking active claim, locking original payment/work and original routing, and recording/replaying evidence only if signed original transaction details correlate. Expired claims are rejected; a routing change committed before verification is rejected; mismatches are mapped to the public `UntrustedObservationException` contract. No issuer code or authorization update occurs from reconciliation evidence.
- CI #632 failed 2 tests due to mismatch of public/private exception expectations; CI #633 failed 1 remaining assertion. Their targeted fixes were tested and are green in CI #634. Neither the CI #632/633 runs nor the documentation-only commits after the exact tested SHA are independently test passes.
- **Remaining risk:** test does not yet force a concurrent second SQL session to block on held route/payment locks. Legacy V1 path, durable complete V2 signed-envelope audit retention, authenticated external issuer source, DE90/year context, production DB grants/migrations, authoritative payment reconciliation and dispense/reversal remain outstanding. LIFE-09-09 **PARTIAL**.


## LIFE-09-09 — real concurrent writer lock regression (CI PENDING)

- Added `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009AtomicV2BlocksConcurrentRoutingAndPaymentUpdates` using two PostgreSQL JDBC sessions and a disposable test-only trigger. V2 evidence writer obtains work/payment/route locks and pauses during INSERT behind a controlled advisory lock. A second connection tries to change `payment_original_routing.acquiring_institution` and `payment_lifecycle.amount_minor`; each must time out with SQLSTATE `55P03`, proving active conflicting writers cannot alter locked originals before the evidence commit. After unlocking, the signed evidence insert must commit; original route/amount, PENDING authorization, and null issuer response remain intact.
- PostgreSQL `pg_stat_activity` observes the trigger blocked on advisory lock before attempted conflicting UPDATE; cleanup releases the advisory lock even on test failure. This is a concurrency regression in Testcontainers, not a production transaction-throughput benchmark or source authentication validation.
- Code/test SHA `f1598d8b799a411d1ee89dfe0d3f8227fa2315d8`, **CI PENDING**; expected **89** payment-integration-service tests (CI #634 verified **88**). V1 compatibility, external issuer truth, durable signed V2 forensic records, DE90/year, production migration, dispense/reversal and source authentication remain open. LIFE-09-09 PARTIAL.


## CI #635 PostgreSQL trigger syntax failure corrected (2026-11-16; CI PENDING)

- [CI #635](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43865275130), Java job `133292205007`, **FAILURE** on source/test SHA `f1598d8b799a411d1ee89dfe0d3f8227fa2315d8`: **89 payment integration tests; 0 failures, 1 error, 0 skips**. `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009AtomicV2BlocksConcurrentRoutingAndPaymentUpdates` errored during disposable test trigger creation, before testing concurrency. PostgreSQL rejected bare `$` PL/pgSQL function delimiters at line 245 (SQLSTATE syntax error), unrelated to production row-lock logic.
- Test-only fix SHA `f931c40eca616e5a5f318fb789d958c7e8cbc2b5`: replace bare `$` with a PostgreSQL single-quoted PL/pgSQL body without embedded apostrophes. No production code or test safety assertions modified. **CI re-verification PENDING**. Last CI-confirmed payment green: CI #634, **88/88**. Concurrency blocking proof remains unverified until the new test passes.


## CI #636 — two-session atomic V2 row-lock contention verified (2026-11-16)

- [CI #636](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43867031804) **SUCCESS** at exact code/test commit `f931c40eca616e5a5f318fb789d958c7e8cbc2b5`. Java job `133298220412`: `payment-integration-service` **89 tests, 0 failures, 0 errors, 0 skipped**; `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest` **7/7** (15.77s). Frontend and Terraform jobs selectively skipped.
- TC-09-009-V2-ATOMIC-CONCURRENT **CI-VERIFIED**: an authenticated synthetic V2 evidence writer obtains original payment/route locks then waits behind a test-only trigger/advisory lock; a second JDBC session attempting conflicting original acquirer and payment amount updates receives PostgreSQL `55P03` lock timeout, and after the trigger is released the evidence transaction commits with persisted original route and amount unchanged, PENDING authorization and no issuer DE39. Uses real two-session PostgreSQL locking and explicit rendezvous, not timing alone.
- CI #635 **FAILED** on test fixture PL/pgSQL trigger syntax; test-only SHA `f931c40eca616e5a5f318fb789d958c7e8cbc2b5` fixed function-body quoting and CI #636 exercised and passed the previously unexecuted concurrency assertions. All previous V2 signature/correlation/lease tests remain passing.
- **Scope limits:** no network-authenticated issuer authority, production PostgreSQL role/DDL rollout, full signed V2 audit material retention, DE90/year disambiguation or automated payment-state reconciliation/dispense/reversal. The test does not establish protection against DB superusers or long-running/large-scale contention. LIFE-09-09 remains **PARTIAL**. Documentation-only commits follow tested SHA.


## LIFE-09-09 — durable V2 signed evidence forensic record (CI PENDING)

- New `payment_signed_evidence_v2` review-only audit table records source/key ID, observation timestamp, exact domain-separated canonical V2 synthetic ISO identity/evidence payload and HMAC-SHA256 signature with PK/FK to existing evidence. No raw network ISO message or PAN/PIN/cardholder data, and no secrets persisted.
- `JdbcPaymentRecoveryRepository.recordCorrelatedAuthorizationEvidence` writes original/recovery-lease-fenced evidence and the new signed V2 audit in one PostgreSQL transaction. Exact replay requires both existing evidence and exact prior audit material; it will not create a V2 audit for pre-existing legacy V1 evidence and rolls back conflicting re-signed material. `VerifiedAuthorizationEvidenceGateway.verifyRetainedCorrelatedAudit` verifies HMAC later using resolved source/key ID, intentionally not reapplying short-lived ingest freshness windows.
- Added 3 tests TC-09-009-V2-AUDIT-REVERIFY/-TAMPER/-LEGACY to `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest`. Code/test SHA `c16de264455a66a918416c663924932ae167595f`, **CI PENDING**, expected **92 payment-integration-service tests** against CI #636 **89/89 verified**.
- **Limitations:** Historical re-verification checks signature over stored canonical bytes; it does not yet decode/interpret them independently or prove they still correspond to present DB state. Key versions must be retained securely, and source authority/production grants/key rotation/tamper-evident off-database anchors are still open. Privileged SQL writers can modify the table; additional cryptographic signatures from compromised keys could evade detection. Neither record resolves authorization or establishes external issuer financial authority. LIFE-09-09 PARTIAL.


## CI #640 compiler errors — V2 evidence audit scope corrected (2026-11-16)

- [CI #640](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43870399626) Java build job `133312253837` **FAILED at compile**, exact source/test SHA `c16de264455a66a918416c663924932ae167595f`. No 92-test Maven suite executed. `JdbcPaymentRecoveryRepository` accidentally used undefined V2 `audit` in the legacy V1 evidence method; `VerifiedAuthorizationEvidenceGateway.verifyRetainedCorrelatedAudit` mistakenly called `paymentId()` on a UUID.
- Commits `9b3b929444d2e2aad8952e8018bd97c00983468d` and `a6f9916c1863ffa293a642164411219f24b87be5` restore V1 evidence-only persistence, insert/compare the V2 signed audit inside **the same V2 locked JDBC transaction** as evidence, and pass UUID directly for historical audit lookup. No fixture assertions weakened. CI PENDING. Last green CI #636 89/89; no V2 audit tests yet verified.
- Security scope remains synthetic V2 key possession and retained HMAC bytes, not trusted real issuer financial authority or production key custody/privileges. LIFE-09-09 PARTIAL.


## LIFE-09-09 — retained V2 semantic consistency (2026-11-16; CI PENDING)

- `JdbcPaymentRecoveryRepository.matchesRetainedCorrelatedFields` uses a single inspection-only SQL SELECT to compare decoded envelope fields with recorded source reference, digest, outcome, fingerprint, payment identity/amount and captured original route. Does not update lifecycle or authorize financial effects.
- `VerifiedAuthorizationEvidenceGateway.verifyRetainedCorrelatedAudit` first authenticates the HMAC then strictly decodes exactly 23 canonical length-prefixed UTF-8 fields, verifies V2 domain/source/key/observation time, checks duplicate fingerprint and consults the persisted-state comparator. Invalid or divergent material returns false.
- Added two PostgreSQL tests: `TC-09-009-V2-STATE-EVIDENCE` (evidence reference and route divergence) and `TC-09-009-V2-STATE-PAYMENT` (amount divergence), commits `f6dc49a`, `86e8dd4`, `bf2b7a2`. Expected suite **94** payment tests from previous target 92; actual verification **PENDING**. Earlier CI #642 reported complete by user but exact job conclusion/test counts have not been independently retrieved through connected GitHub tools; do not infer pass.
- Limits: one-statement snapshot cannot prove historical DB state; independently supplied signing keys, external network issuer authority, off-database audit anchoring and privileged-writer hardening remain absent. This is an integrity review signal, not automated reconciliation or authorization. PR #6 remains draft/unmerged and LIFE-09-09 PARTIAL.


## Resume verification — 2026-11-16, malformed retained evidence (CI PENDING)

- PR #6 remains OPEN/DRAFT/UNMERGED. Branch head was `328ff2e` at resume; the GitHub connector returned no workflow runs or commit status checks for that branch SHA. **94-test acceptance was not independently confirmed**.
- Review found a fail-closed hardening opportunity: corrupted persisted V2 audit material could throw during audit-record construction outside the gateway's historical verification guard. Commit `fa374b4` converts invalid stored-audit validation to false while retaining SQL exception propagation for infrastructure failures.
- Added PostgreSQL fixture `TC-09-009-V2-AUDIT-MALFORMED`, commit `5b135ff`, which rewrites the canonical payload within DB byte-length constraints and checks historical verification returns false, payment stays PENDING and issuer response remains null. **Expected total: 95 payment tests; CI PENDING.** This does not prove production DB role isolation, authoritative issuer outcomes or financial processing.


## LIFE-09-09 — signed V2 timestamp storage precision (2026-11-16; CI PENDING)

- Historical audit metadata verification compares exact `Instant` timestamp signed in the canonical V2 envelope against PostgreSQL `TIMESTAMPTZ`, which persists microseconds. A nanosecond input not divisible by 1,000 would otherwise lose precision across storage and fail later exact checks.
- Commit `05c3e06` rejects sub-microsecond timestamp inputs at construction of `SignedCorrelatedObservation`, without silent rounding. Commit `969ad6c` adds `TC-09-009-V2-TIMESTAMP-PRECISION` with a nanosecond-negative and microsecond-positive case, no Docker required.
- Expected **96 payment integration tests**, **CI PENDING**; latest branch run unavailable through connected GitHub Actions lookup. Keep PR #6 draft/unmerged. This is timestamp data-integrity hardening, not issuer authentication, payment recovery or financial reconciliation.


## CI #652 user completion and validly re-signed divergence regression (2026-11-16; CI PENDING)

- User reported **CI #652 complete**; GitHub connector returned no workflow runs or combined status for pre-change PR #6 branch head `cb23a80`. Therefore successful conclusion and 96-test counts are **not independently established**. Do not mark CI #652 PASS without exact run/job evidence.
- Added PostgreSQL case `TC-09-009-V2-AUDIT-RESIGNED-AMOUNT` at test commit `bc48e53`. Test records authentic V2 evidence, replaces the audit row via a privileged test-only SQL writer with a **cryptographically validly re-signed** synthetic original amount differing from persisted original payment, confirms HMAC matches, and requires `verifyRetainedCorrelatedAudit` to return false without payment/issuer lifecycle mutation.
- Expected **97 payment-module tests** after this change; CI result **PENDING**. This demonstrates a fail-closed persisted-state consistency control under a synthetic signing key, not detection of an attacker who also controls all trusted database snapshots or external issuer authority. PR #6 remains draft/unmerged.


## LIFE-09-09 — re-signed incompatible domain negative test (2026-11-16; CI PENDING)

- Pre-change PR #6 branch head `f5790f3` still returned no accessible workflow run or commit status via the GitHub connector. Latest 97-test suite **not independently verified**.
- Added `TC-09-009-V2-AUDIT-RESIGNED-DOMAIN` at source/test SHA `d310f6c`: signed original synthetic V2 evidence is committed; a privileged disposable-PostgreSQL test fixture replaces only the equal-length V2 domain prefix with V3, re-computes the correct HMAC under the synthetic test key, verifies that HMAC independently, then requires historical inspection to reject the unsupported domain and leave payment PENDING / issuer response NULL. No financial effects.
- Expected **98 payment tests**, **CI PENDING**. This proves version-domain consistency under the synthetic signing contract; it does not provide issuer truth or protect against a compromised DB plus signing key altering all other trusted records.
