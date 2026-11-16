# Spec 09 — Payment Lifecycle, Reversals and Recovery Test Catalogue

**Status:** first domain-only slice implemented; CI pending. No durable persistence or actual financial side effects are implemented. Stable test IDs map to requirements from `09-payment-lifecycle-reversals-recovery.md`.

| ID | Requirement | Executable test | Expected result | Status |
| --- | --- | --- | --- | --- |
| TC-09-001-A | LIFE-09-01 | `SyntheticPaymentLifecycleTest.tc09001ApprovedAuthorizationAllowsExactlyOneSuccessfulSimulatedDispense` | Immutable legal authorization/dispense transitions increment version, retain original record, disallow repeat dispense and reversal after success. | CI PENDING |
| TC-09-001-D | LIFE-09-01/04 | `SyntheticPaymentLifecycleTest.tc09001DeclinedOrUnknownAuthorizationCannotDispense` | Declined/unknown cannot enter dispensing or initiate reversal. | CI PENDING |
| TC-09-006-F | LIFE-09-06/07 | `SyntheticPaymentLifecycleTest.tc09006FailedDispenseCanBeginOneReversalAndKeepsUnknownUnresolved` | Failed dispense permits one reversal; UNKNOWN stays unresolved, duplicate reversal transitions blocked; CONFIRMED is a **state label only**. | CI PENDING |
| TC-09-004-U | LIFE-09-04/09 | `SyntheticPaymentLifecycleTest.tc09004UnknownAuthorizationCannotBeImplicitlyPromotedToApproved` | UNKNOWN cannot implicitly become APPROVED; explicit decline is possible pending trustworthy reconciliation policy. | CI PENDING |
| TC-09-001-N | LIFE-09-01 | `SyntheticPaymentLifecycleTest.tc09001RejectsInvalidIdentityAndIllegalTransitions` | Invalid profile, amount, timestamp and impossible transitions rejected. | CI PENDING |

## Not yet implemented — not passing

- LIFE-09-01 durable inbound command recording, database uniqueness, locking and optimistic concurrency **not implemented**. The in-memory `version` is a transition counter, **not** database concurrency protection.
- LIFE-09-02 authenticated real fraud assessment; LIFE-09-03 deterministic synthetic issuer boundary; LIFE-09-04 durable confirmation; LIFE-09-05 durable idempotent replay/conflict detection.
- LIFE-09-06/07 original-DE90 validation, persisted reversal and concurrency/deduplication; LIFE-09-08 payment-owned transactional outbox; LIFE-09-09 durable recovery and reconciliation.
- LIFE-09-10/11 deadlines, security, operational metrics; PostgreSQL integration, end-to-end TCP against running services, Locust baseline.
- Spec 06 `TC-07-007` remains OPEN/PARTIAL by approved deferral. Spec 08 protocol stubs are **not** evidence of running Spec 09 processing.

**Design constraint:** This first slice deliberately has no external I/O or financial effects. Never interpret statuses `APPROVED` or `CONFIRMED` as actual funds authorization or reversal. Update evidence only after CI checks exact commits.


## TC-09-001-DB — Real PostgreSQL schema constraints and version CAS (CI pending)

| Test ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-001-DB-1 | LIFE-09-01/05 | `PaymentLifecycleSchemaIntegrationTest.tc09001SqlUniquenessRollbackAndRestartDurability` | Independently apply design DDL to ephemeral PostgreSQL; verify rollback removes uncommitted entry, composite request identity rejects duplicate, and committed row survives connection restart. **Does not restart the application/process.** |
| TC-09-001-DB-2 | LIFE-09-01/04 | `PaymentLifecycleSchemaIntegrationTest.tc09001OptimisticVersionPreventsStaleTransitionAndStateConstraintsHold` | Invalid dispense without approved authorization rejected by database CHECK; first versioned update succeeds and stale update affects zero rows. |

Tests require Docker/Testcontainers; JUnit skips when Docker is unavailable. A successful CI job alone is insufficient if integration tests are skipped. **No JDBC repository, service-level transaction, fingerprint computation, durable replay or payment outbox has been implemented.**


## TC-09-005-JDBC — repository persistence and conflict detection (CI pending)

| Test ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-005-JDBC-R | LIFE-09-01/04/05 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09005CreateReplaysStoredOutcomeAcrossRepositoryInstances` | Pending payment inserted, approved status committed, fresh JDBC repository replays recorded outcome for same internal ID + complete canonical fingerprint. |
| TC-09-005-JDBC-C | LIFE-09-05 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09005ConflictingIdentityOrFingerprintNeverOverridesExistingPayment` | Conflicting fingerprint or different internal ID against same external identity rejected without overwriting recorded payment. |
| TC-09-001-JDBC-CAS | LIFE-09-01 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09001StaleVersionCannotOverwriteCommittedTransition` | Stale snapshot update changes zero rows and leaves committed decision unchanged. |
| TC-09-001-JDBC-TRANSITION | LIFE-09-01 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09001ForgedStateJumpIsRejectedBeforeDatabaseWrite` | Caller-constructed authorization-to-dispensed shortcut rejected before JDBC write. |

**Implementation boundary:** `JdbcPaymentLifecycleRepository` is a reusable library class receiving a supplied JDBC DataSource. Its create/replay operation uses a PostgreSQL uniqueness constraint with `ON CONFLICT DO NOTHING`, checks the request fingerprint, and returns a persisted snapshot. Its state update performs a single legal transition with optimistic-version compare-and-swap. There is **no Spring service runtime, account posting, fraud call, reversal ledger, durable outgoing event, settlement or actual restart recovery**. Request fingerprint computation, strict canonicalization, retention and external transaction correlation require additional engineering. Tests are Docker-dependent; record actual execution/skips after CI.


## Verification checkpoint — CI #549

[CI #549](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43730672808) **SUCCESS** at source SHA `9c034f66ca6445b78b2a6c363c9a9732b7ad3e87`. The Maven job log proves all **11 Spec 09 tests executed (zero failures, errors or skips)**: 5 lifecycle unit, 2 PostgreSQL schema and 4 JDBC repository integration tests. Thus TC-09-001-A/D/N, TC-09-006-F, TC-09-004-U, TC-09-001-DB-1/2, TC-09-005-JDBC-R/C, TC-09-001-JDBC-CAS/TRANSITION are **CI-VERIFIED within their individual documented scopes**. The earlier `CI PENDING` labels are historical preverification snapshots, superseded by this checkpoint.

**Outstanding:** service wiring, trusted canonical fingerprint generation and retention, concurrent integration beyond stale writer check, financial/issuer and reversal effects, authentic running Spec 06 integration (TC-07-007), payment-owned outbox and process-crash recovery tests. None are considered PASS.


## TC-09-005-COMMAND — canonical command identity and service boundary (CI PENDING)

| ID | Requirement | Executable method | Expected |
| --- | --- | --- | --- |
| TC-09-005-KEY | LIFE-09-05 | `SyntheticPaymentCommandTest.tc09005CanonicalIdentityAndRequestFingerprintAreDeterministic` | Stable domain-separated UUID derived from synthetic external identity and stable length-delimited SHA-256 request fingerprint. |
| TC-09-005-CONFLICT | LIFE-09-05 | `SyntheticPaymentCommandTest.tc09005ChangedAmountKeepsExternalIdentityButChangesFingerprint` | Amount mutation preserves original replay identity but changes content fingerprint; STAN mutation creates a different identity. |
| TC-09-001-VALIDATE | LIFE-09-01 | `SyntheticPaymentCommandTest.tc09001InvalidCommandRejectedBeforePersistence` | Invalid amount, profile and terminal rejected before database access. |
| TC-09-005-SERVICE | LIFE-09-04/05 | `SyntheticPaymentCommandServiceIntegrationTest.tc09005CommandReplayAcrossServiceInstancesPreservesRecordedOutcome` | Persist command and approval, retrieve same state from fresh service instance, reject conflicting amount. |
| TC-09-004-SERVICE | LIFE-09-01/04/09 | `SyntheticPaymentCommandServiceIntegrationTest.tc09001ServiceEnforcesVersionAndNoDispenseForUnknown` | Version mismatch rejected; UNKNOWN blocks dispense and cannot silently become APPROVED. |

**Boundary:** `SyntheticPaymentCommand` defines an application-owned deterministic identity and fingerprint from explicitly supplied, validated synthetic fields. It is not authentication, proof of trusted terminal/account context, message signing, or a bank-quality idempotency scheme. `SyntheticPaymentCommandService` delegates to the JDBC repository (individual SQL transactions); there is no atomic fraud call/financial posting/reversal outbox, running listener, transport security, operator reconciliation or process crash test. Test execution is not claimed before exact-sha CI logs.


## Verification checkpoint — CI #560

[CI #560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43732916497) **SUCCESS** at exact source SHA `a0fc3933646f80cb0033ea5a3bb0bcc06271c4fb`. All **16 Spec 09 tests executed** with zero failures, zero errors and zero skips (11 previously verified domain/schema/JDBC tests + 3 new command identity/validation tests + 2 PostgreSQL-backed command-service tests). `TC-09-005-KEY`, `TC-09-005-CONFLICT`, `TC-09-001-VALIDATE`, `TC-09-005-SERVICE`, `TC-09-004-SERVICE` are now **CI-VERIFIED for their documented synthetic-only scope**. Prior `CI PENDING` labels are historical snapshots and superseded by this checkpoint.

**Not covered:** authenticated trust provenance, external fraud/issuer integration, actual funds/cash operations, persisted reversal-attempt and recovery scheduling, true JVM crash/restart and multi-instance load tests.


## TC-09-002 — ATM-specific fraud-gate policy and persistence (CI PENDING)

| Test ID | Requirement | Executable method | Expected outcome |
| --- | --- | --- | --- |
| TC-09-002-GATE-A | LIFE-09-02/03 | `SyntheticAtmFraudGateTest.tc09002ApprovedFraudOnlyPermitsSeparateIssuerDecision` | Fraud APPROVED maps to a continuation marker, never issuer/funds approval. |
| TC-09-002-GATE-D | LIFE-09-02 | `SyntheticAtmFraudGateTest.tc09002FlaggedAndBlockedBothDeclineWithoutIssuerApproval` | FLAGGED/BLOCKED both decline. |
| TC-09-002-GATE-U | LIFE-09-02/04 | `SyntheticAtmFraudGateTest.tc09002UnavailableNullAndExceptionsRemainUnknown` | Unavailable, missing outcome and exceptions map UNKNOWN. |
| TC-09-002-GATE-V | LIFE-09-02/10 | `SyntheticAtmFraudGateTest.tc09002MissingTrustedContextAndInvalidDeadlineFailClosed` | Reject missing trusted context, invalid deadline, and skip client invocation. |
| TC-09-002-GATE-I | LIFE-09-02 | `SyntheticAtmFraudGateTest.tc09002InterruptedAssessmentDoesNotTurnIntoApproval` | Interruption returns UNKNOWN and preserves interrupt flag. |
| TC-09-002-DB-A | LIFE-09-02/04/05 | `SyntheticPaymentFraudAssessmentServiceIntegrationTest.tc09002FraudApprovalLeavesDurableIssuerAuthorizationPendingAndReplayDoesNotReassess` | Store PENDING before fraud gate, approved fraud does not approve payment, same-key replay does not reinvoke client. |
| TC-09-002-DB-D | LIFE-09-02/04 | `SyntheticPaymentFraudAssessmentServiceIntegrationTest.tc09002FraudBlockedDeclinesAndUnknownIsPersistedWithoutDispense` | Persist declined or UNKNOWN and block dispensing for all three unsafe verdicts. |
| TC-09-002-DB-C | LIFE-09-02/04 | `SyntheticPaymentFraudAssessmentServiceIntegrationTest.tc09002MissingTrustedContextNeverCallsFraudClientAndPersistsUnknown` | Missing context persists UNKNOWN and never calls fraud client. |

**Limitations:** `SyntheticAtmFraudGate.Client` is a typed **future channel-aware ATM assessment interface**, not an implementation of the proposed Spec 06 v2 HTTP service. The legacy merchant API requires merchant/MCC fields and cannot be reused without fabricating context. The supplied timeout parameter is validated but **not an enforced wall-clock deadline**; an eventual network implementation must enforce connect/request/response and overall deadline. Fraud APPROVED leaves payment PENDING and replay does not reassess; without durable fraud assessment evidence and reconciliation, this can require operator intervention. No issuer-simulator call, real account lookup, funds movement, reversal or end-to-end TCP integration. CI PENDING.


## CI verification checkpoint — #564

[CI #564](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43738942529) **SUCCESS**, exact tested source SHA `aea99e5fba7569c06f9339ca8ea408b243d69859`. All **24 payment-integration-service tests executed, 0 failures/errors/skips**. The eight LIFE-09-02 tests TC-09-002-GATE-A/D/U/V/I and TC-09-002-DB-A/D/C are **CI-VERIFIED within the synthetic injected-client scope**, including three real PostgreSQL-backed integration tests. Earlier `CI PENDING` labels in those sections describe pre-verification state and are superseded here.

The test results do **not** evidence a running versioned ATM fraud assessment API, enforced timeout, authenticated trusted-context provenance, real issuer authorization, funds movement, process termination/restart or recovery scheduling. Overall LIFE-09-02 and Spec 09 stay PARTIAL.


## TC-09-003 — independent synthetic issuer simulation (CI PENDING)

| ID | Requirement | Executable method | Expected |
| --- | --- | --- | --- |
| TC-09-003-FUNDS-A | LIFE-09-03 | `SyntheticIssuerAuthorizationTest.tc09003SufficientSyntheticFundsApprovesOnlyIssuerDecision` | Funds fixture >= payment amount returns synthetic 00/APPROVED. |
| TC-09-003-FUNDS-D | LIFE-09-03 | `SyntheticIssuerAuthorizationTest.tc09003InsufficientSyntheticFundsDeclinesIndependentlyOfFraud` | Insufficient synthetic funds returns 51/DECLINED. |
| TC-09-003-FUNDS-V | LIFE-09-03/10 | `SyntheticIssuerAuthorizationTest.tc09003MissingOrInvalidTrustedFundsNeverApprove` | Reject missing/negative/unversioned fixtures. |
| TC-09-003-DB-A | LIFE-09-03/04/05 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09003IssuerApprovalPersistedBeforeReturningAndReplayDoesNotReinvoke` | Fraud approval plus sufficient funds commits issuer APPROVED before returning 00; replay loads committed state and repeats no injected work. |
| TC-09-003-DB-D | LIFE-09-03/04 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09003InsufficientFundsDeclinesWithDistinctIssuerCodeAndNoDispense` | Fraud approves but insufficient synthetic funds commits issuer decline, 51, blocks dispense. |
| TC-09-003-DB-U | LIFE-09-02/03/04 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09003FraudDeclineOrMissingFixtureNeverInvokesUntrustedIssuer` | Fraud decline/UNKNOWN skips issuer; missing fixture commits UNKNOWN, without issuer code. |

**Boundaries and open correctness risks:** The orchestrator uses injected synthetic fraud and funds fixtures, **not** real issuer communication. The response code is **not persisted** as part of the replay record, so an identical replay returns the stored authorization state with a null response code rather than asserting exact wire-response equivalence. PENDING on replay may indicate in-flight processing or an interrupted request; the service does not reprocess it. Fraud APPROVED evidence, funding fixture version, decision provenance and recovery scheduling are not persisted. No balance debit or dispensing. The application must not claim LIFE-09-04/05 complete until response persistence and recovery are designed. **CI PENDING.**


## CI verification checkpoint — #568

[CI #568](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43740539184), exact source SHA `79088429856097f92e28dcde6f76b710f1b15c50`, **SUCCESS**. Maven logs show **30 Spec 09 tests executed, 0 failures, 0 errors, 0 skipped**, including `SyntheticIssuerAuthorizationTest` 3/3 and PostgreSQL-backed `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` 3/3. TC-09-003-FUNDS-A/D/V and TC-09-003-DB-A/D/U are now **CI-VERIFIED for their expressly synthetic-only scopes**. Earlier `CI PENDING` labels in their introduction are historical, superseded by this checkpoint.

**Not complete:** persisting response code for byte-equivalent/deterministic replay, durable provenance, unresolved-in-flight recovery, real channel-aware Spec 06 ATM API, genuine issuer authorization, account posting and physical ATM dispense.


## TC-09-005-RESPONSE — committed issuer response replay (CI PENDING)

| Test ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-005-REPLAY-00 | LIFE-09-04/05 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09003IssuerApprovalPersistedBeforeReturningAndReplayDoesNotReinvoke` | 00 persisted atomically with APPROVED/version, fresh replay returns same 00 without fraud/issuer invocation. |
| TC-09-005-REPLAY-51 | LIFE-09-04/05 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09003InsufficientFundsDeclinesWithDistinctIssuerCodeAndNoDispense` | 51 persisted atomically with issuer DECLINED, replay returns same 51 without fraud/issuer invocation. |
| TC-09-005-REPLAY-FRAUD | LIFE-09-02/05 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09005FraudDeclineNeverMasqueradesAsIssuer51OnReplay` | Fraud decline remains DECLINED but has no synthetic issuer code; replay never invents 51. |
| TC-09-005-REPLAY-CAS | LIFE-09-01/04/05 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09005StaleIssuerDecisionCannotOverwriteCommittedResponse` | Stale conflicting issuer decision cannot alter committed response or authorization. |

**Design notes:** `issuer_response_code` is nullable and constrained to issuer-specific 00/51 consistent with APPROVED/DECLINED. `JdbcPaymentLifecycleRepository.saveIssuerDecision` performs one SQL UPDATE of the issuer response, state and version using optimistic compare-and-swap; `findRecordedAuthorization` exposes the committed result for response replay. The DDL remains demonstration-only, not a deployed migration. **Open:** fraud decline provenance, crash/recovery of prior PENDING outcomes, incoming ISO message/response correlation and transport response bytes, audit history, authenticated issuer/fraud trust context, retention and concurrent multi-instance stress. CI PENDING for this increment; the previous 30-test CI #568 does not verify this change.


## CI verification checkpoint — #573

[CI #573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43742010361) **SUCCESS** at exact tested SHA `e0d4107de3f685775fe7e8c1afd4d705552ccd4b`. All **32 Spec 09 module tests executed, 0 failures/errors/skips**. The updated PostgreSQL issuer-replay cases TC-09-005-REPLAY-00/51 and new TC-09-005-REPLAY-FRAUD/CAS are **CI-VERIFIED within their synthetic-only scope**. Earlier CI PENDING wording is historical and superseded by this checkpoint.

Not yet proven: simultaneous same-key submission, crash recovery of PENDING/UNKNOWN state, issuer response wire bytes, live versioned ATM fraud service and actual financial processing.


## TC-09-005-CONCURRENT — simultaneous submissions (CI PENDING)

| Test ID | Requirement | Executable method | Expected |
| --- | --- | --- | --- |
| TC-09-005-CONCURRENT-SAME | LIFE-09-05 | `SyntheticPaymentCommandServiceIntegrationTest.tc09005ConcurrentIdenticalSubmissionsHaveOneCreatorAndSevenReplays` | Eight simultaneous commands via independent service instances result in exactly one CREATED and seven REPLAYED responses; same persisted identity. |
| TC-09-005-CONCURRENT-CONFLICT | LIFE-09-05 | `SyntheticPaymentCommandServiceIntegrationTest.tc09005ConcurrentConflictingSubmissionsDoNotReplaceWinner` | Two simultaneous commands with same external identity but conflicting amount result in one CREATED and one explicit conflict, without changing the winner's amount. |

These integration tests run against real Testcontainers PostgreSQL and target uniqueness/transaction behavior only. They do **not** establish simultaneous end-to-end fraud/issuer execution safety, pending-state replay convergence, high-volume throughput, process-crash recovery or financial idempotency. **CI PENDING** for these two tests.


## CI verification checkpoint — #574

[CI #574](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43743170010) **SUCCESS** at `fbfdd6c4b6afdde97270e71aa40df105275e5e93`: all **34 payment-integration-service tests executed with 0 failures, 0 errors and 0 skips**. TC-09-005-CONCURRENT-SAME and TC-09-005-CONCURRENT-CONFLICT now **CI-VERIFIED** for concurrent PostgreSQL first-insert behavior. In-flight fraud/issuer coordination and interrupted-request recovery remain unimplemented.


## TC-09-005-INFLIGHT — bounded in-progress request replay (CI PENDING)

| ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-005-INFLIGHT-COMMIT | LIFE-09-05 | `SyntheticPaymentReplayCoordinatorIntegrationTest.tc09005ReplayWaitObservesOriginalCommittedIssuerResponseWithoutReprocessing` | Polling from an independent JDBC service instance observes committed 00 after original payment transitions. |
| TC-09-005-INFLIGHT-DEADLINE | LIFE-09-05/10 | `SyntheticPaymentReplayCoordinatorIntegrationTest.tc09005ReplayWaitDeadlineKeepsUnresolvedPendingWithoutInventingApproval` | Bounded wait leaves PENDING with null issuer response if no final result is committed. |
| TC-09-005-INFLIGHT-ORCHESTRATOR | LIFE-09-04/05 | `SyntheticPaymentReplayCoordinatorIntegrationTest.tc09005OrchestratorReplayWaitReturnsOriginalIssuer00WithoutSecondCalls` | Duplicate orchestration waits for original committed code and does not call fraud/issuer fixture a second time. |

**Scope:** Read-only database polling, opt-in bounded wait (0–5 seconds, poll 0–1 seconds). Existing three-argument orchestrator constructor retains immediate replay behavior; the five-argument constructor opts in. No distributed processing lease, ownership transfer, durable retry schedule, actual crash recovery, financial idempotency or high-load proof. The timeout returns unresolved PENDING, never approval. CI PENDING; #574 does not verify the new code.


## CI verification checkpoint — #578 failed-jobs rerun

[CI #578](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43744684442) failed in unrelated `fraud-service` Kafka Testcontainers startup on its first attempt; rerun of the failed job **SUCCESS** on exact source SHA `28edc1eb93a5d1d1924694a6653830a0f14d8f94`. Java logs show **37 payment module tests run, 0 failures/errors/skips**. TC-09-005-INFLIGHT-COMMIT, TC-09-005-INFLIGHT-DEADLINE and TC-09-005-INFLIGHT-ORCHESTRATOR are now **CI-VERIFIED** within bounded read-only database polling scope. Earlier CI PENDING claims are superseded by this checkpoint.

No processing lease, external effect proof, actual process crash/restart, operator reconciliation or end-to-end ATM test has been verified.


## TC-09-009 — recovery inspection lease and fenced review (CI PENDING)

| ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-009-CLAIM | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009CompetingWorkersCannotClaimOneUnexpiredLeaseTwice` | Two independent PostgreSQL workers competing for one row: exactly one current lease; registration idempotent. |
| TC-09-009-FENCE | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009ExpiredLeaseCanBeReclaimedButStaleTokenIsFenced` | Expired lease replaced by distinct token/attempt count; stale worker cannot mark work REVIEW; current lease can. |
| TC-09-009-COMMITTED | LIFE-09-04/09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009CompletedAuthorizationCannotBeClaimedOrReopened` | A committed issuer 00 cannot be claimed or marked unresolved by an existing lease; prior response intact. |
| TC-09-009-UNKNOWN | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009RecoveryNeverReauthorizesAnUnknownPayment` | Recovery inspection of UNKNOWN does not reauthorize/dispense; claim only flags for manual/source review. |

**Scope:** Durable PostgreSQL recovery work queue, database-time lease, `SKIP LOCKED` claims and stale-token fencing for the **review disposition only**. No external operation or automated retry is triggered by recovery claims. The row is separately registered after payment creation, so a crash between payment INSERT and registration leaves it unregistered until a future backfill/reconciliation scan. No lease-aware guard exists yet on the legacy payment transition methods, so the token is **not** global fencing of all payment writers. The workload is AUTHORIZATION-only, not dispense/reversal. Tests are CI PENDING.


## Verification checkpoint — CI #580

[CI #580](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43753738161) **SUCCESS** at exact code SHA `250508a0fd2a372c1bc7a52574d8899d51914a49`. Maven logs confirm **41 payment-integration-service tests executed, 0 failures, 0 errors, 0 skipped**, including all 4 `JdbcPaymentRecoveryRepositoryIntegrationTest` PostgreSQL tests. TC-09-009-CLAIM, TC-09-009-FENCE, TC-09-009-COMMITTED and TC-09-009-UNKNOWN are now **CI-VERIFIED for recovery-lease inspection and review-only fencing**; earlier `CI PENDING` labels are historical and superseded by this entry. Real JVM process termination, atomic insert/registration, legacy-writer fencing and authoritative outcome reconciliation are **not yet verified**.


## TC-09-009-ATOMIC — payment/recovery registration in one transaction (CI PENDING)

| ID | Requirement | Test | Expected |
| --- | --- | --- | --- |
| TC-09-009-ATOMIC-COMMIT | LIFE-09-01/09 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009CreationCommitsPaymentAndRecoveryWorkTogether` | A newly committed PENDING payment has its own READY authorization recovery row; repeated submission/registration does not overwrite work. |
| TC-09-009-ATOMIC-ROLLBACK | LIFE-09-01/09 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009FailedRecoveryRegistrationRollsBackNewPaymentCreation` | Missing recovery table causes the entire payment create transaction to roll back; after restoring schema identical command can create both records. |

Existing 4 `JdbcPaymentRecoveryRepositoryIntegrationTest` cases have been updated to assert recovery work already exists on payment creation, rather than registering it again. This is **application repository transaction atomicity only**, not evidence of actual JVM process kill/restart, recovery for legacy orphan payments, or payment lifecycle writer fencing. New tests and updated regression tests are **CI PENDING**.


## CI verification checkpoint — #583

[CI #583](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43755765485) **SUCCESS** on source SHA `6eba30579749f5d36fe532ac14657a2b0a7bae66`: **43 payment-integration-service tests executed, 0 failures/errors/skips**. TC-09-009-ATOMIC-COMMIT and TC-09-009-ATOMIC-ROLLBACK are now **CI-VERIFIED**, along with 4 existing lease tests after automatic registration changes. Previous `CI PENDING` is superseded. Legacy orphan backfill, full payment writer fencing, genuine JVM crash/restart and authoritative outcome reconciliation remain OPEN.


## TC-09-009-ORPHAN — historical orphaned-payment recovery registration (CI PENDING)

| Test ID | Requirement | Executable test | Expected result |
| --- | --- | --- | --- |
| TC-09-009-ORPHAN-AGE | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009BackfillFindsOnlyOldOrphanedPendingPaymentsAndIsIdempotent` | Old PENDING payment with missing recovery row is registered once after a configurable age; fresh record is not selected; work is claimable for inspection. |
| TC-09-009-ORPHAN-SAFE | LIFE-09-09/04 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009BackfillExcludesCompletedIssuerAndPreservesExistingReview` | Existing REVIEW rows unchanged, finalized 00 issuer payment not registered. |
| TC-09-009-ORPHAN-RACE | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009ConcurrentBackfillScannersCannotDoubleRegisterOrphan` | Two concurrent scanners cannot create duplicate recovery work for the same payment. |

New `JdbcPaymentRecoveryRepository.registerOrphanedAuthorizations(Duration minimumAge, int maxBatch)` performs bounded (1–500) PostgreSQL candidate selection under `FOR UPDATE OF p SKIP LOCKED` with ON CONFLICT DO NOTHING. It selects only existing PENDING/UNKNOWN authorization records with no issuer code and no recovery row. A lease permits only inspection, never repeating a downstream effect. **CI PENDING**; prior #583 verified only 43 tests, not these 3. No automated scheduling, operator authorization, live source reconciliation or actual process crash test has been implemented.


## Verification checkpoint — CI #585

[CI #585](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43757152477) **SUCCESS** at exact code SHA `ff08ac701fc171a06fa47e28a5a8d5de3ba8cd86`: **46 payment-integration-service tests executed, 0 failures, 0 errors, 0 skips**. `JdbcPaymentRecoveryRepositoryIntegrationTest` executed **7/7**, including TC-09-009-ORPHAN-AGE, TC-09-009-ORPHAN-SAFE and TC-09-009-ORPHAN-RACE. These three cases are now **CI-VERIFIED within the bounded, inspection-only PostgreSQL backfill scope**. Earlier `CI PENDING` markings are superseded here. JVM crash/restart, authoritative reconciliation, full writer fencing and dispense/reversal recovery remain OPEN.


## TC-09-009-FENCED-WRITE — recovery-owned uncertainty CAS (CI PENDING)

| Test ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-009-FENCE-WRITE | LIFE-09-09 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009RecoveryLeaseFencesUnknownWriteAfterReclaim` | Expired/replaced token cannot change PENDING; current authorization lease alone may record UNKNOWN once; stale version is rejected. |
| TC-09-009-FENCE-ISSUER | LIFE-09-04/09 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009RecoveryLeaseCannotOverwriteCommittedIssuerOutcome` | Even a previously valid authorization recovery token cannot overwrite committed 00/APPROVED. |

Implementation: `markAuthorizationUnknownWithRecoveryLease` locks the matching recovery row with `FOR UPDATE`, checks its token, phase, status and database-clock expiry; then updates only PENDING/no-issuer-code to UNKNOWN with version CAS in the **same JDBC transaction**, checking lease validity again. No approval, issuer replay, external call, dispense or reversal is permitted. The ordinary `saveTransition` and `saveIssuerDecision` APIs remain separate **unfenced live-processing paths**. This slice does **not** establish global lifecycle-writer fencing or reconciliation authority. Expected payment-module count: **48** if both new tests execute. **CI PENDING.**


## CI verification checkpoint — #587 (2026-11-16)

[CI #587](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43822130047) **SUCCESS** against exact source commit `14d6f1fefbf7fe84962be808f9ecedd1d4975abb`. Confirmed from completed Java job `133147583400` Maven logs: **48 payment-integration-service tests, 0 failures, 0 errors, 0 skips**; `JdbcPaymentLifecycleRepositoryIntegrationTest` **8/8**. TC-09-009-FENCE-WRITE and TC-09-009-FENCE-ISSUER are now **CI-VERIFIED** within the lease-fenced PENDING→UNKNOWN recovery-write scope. Unrelated Terraform/frontend jobs were correctly skipped. Existing ordinary writers remain unfenced; actual crash/restart, authoritative outcome reconciliation and dispense/reversal recovery are still OPEN. The earlier CI PENDING entry is historical and superseded by this checkpoint.


## TC-09-009-ISSUER-RACE — issuer completion versus recovery uncertainty (CI PENDING)

| Test ID | Requirement | Executable method | Expected |
| --- | --- | --- | --- |
| TC-09-009-ISSUER-FIRST | LIFE-09-04/09 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009IssuerCompletesBeforeRecoveryUnknownCannotBeRewritten` | Committed synthetic issuer 51/version 1 wins; recovery claim cannot write UNKNOWN or change issuer evidence. |
| TC-09-009-RECOVERY-FIRST | LIFE-09-09 | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009RecoveryUnknownWinsThenLateIssuerCannotApprove` | Recovery-owned UNKNOWN/version 1 wins; stale pending/version 0 issuer cannot write 00; UNKNOWN may be flagged REVIEW without changing lifecycle/issuer response. |

These **ordered-race PostgreSQL regression cases** verify two competing commit outcomes using independent JDBC repositories. They do **not** simulate simultaneous lock contention, prove a durable live-processing owner, or make an external issuer call safe to retry. In particular, recovery could win while the original external call is still in flight: recording UNKNOWN is conservative but not a proof of the eventual external outcome. **Ownership design gate remains OPEN** before adding broad fencing to ordinary issuer/lifecycle writers. Previous verified baseline CI #587: 48 payment tests. New expected count: **50**; CI PENDING.


## CI verification checkpoint — #588 (2026-11-16)

[CI #588](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43823964804) **SUCCESS** at exact source commit `e05cd8054122150547047e44f4b7f48bb56539e6`. Completed Java job `133153313930` Maven logs show **50 payment-integration-service tests, 0 failures, 0 errors, 0 skips**; `JdbcPaymentLifecycleRepositoryIntegrationTest` **10/10**. TC-09-009-ISSUER-FIRST and TC-09-009-RECOVERY-FIRST are **CI-VERIFIED** for ordered synthetic issuer-vs-recovery commits on PostgreSQL. Earlier CI PENDING language is superseded. This is not a simultaneous in-flight external issuer coordination test. Active processing ownership, genuine process restart, authoritative reconciliation and dispense/reversal recovery remain OPEN.


## TC-09-009-PROCESSING-OWNER — original processing reservation versus recovery (CI PENDING)

| ID | Requirement | PostgreSQL test | Expected |
| --- | --- | --- | --- |
| TC-09-009-PROCESSING-ACTIVE | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009ActiveProcessingReservationDefersRecoveryInspection` | Original owner reservation is exclusive; active reservation blocks recovery claim; token holder can release and recovery may then inspect. |
| TC-09-009-PROCESSING-EXPIRED | LIFE-09-09 | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009ExpiredProcessingReservationPermitsInspectionButNotProcessingTakeover` | Expiry permits inspection but **never a second automatic processing reservation** or external replay; reviewer records UNKNOWN evidence without changing lifecycle status. |

Proposed test DDL adds `processing_token`/`processing_until` to the existing recovery-work row. `reserveOriginalProcessing` is restricted to initial PENDING/version 0 records, requires READY recovery work, and never reassigns even expired token. `claimNext` excludes a current processing reservation; recovery-owned UNKNOWN mutation now rechecks processing expiry under row lock. This is a **foundation-only processing reservation**, not yet wired into the synchronous orchestrator's fraud/issuer execution or global issuer writers. No automatic retry of any external effect. Expected suite **52** tests if CI executes both. **CI PENDING.**


### TC-09-009-PROCESSING one-time reservation correction (CI PENDING)

A first implementation permitted re-reservation after explicit release because clearing `processing_token` restored the original WHERE condition. Corrected proposed DDL with durable `processing_started` (default FALSE) and made initial claim set it TRUE atomically. Release clears only token/expiry, **never the started marker**. TC-09-009-PROCESSING-ACTIVE now asserts a second claim after release is denied. Latest corrected source SHA `ece7213059dd9835193faa2c582a311d26fc2496`; do not use an earlier CI #591 verdict as proof of this correction. Expected payment tests remain **52**. CI PENDING.


## CI verification checkpoint — #593 (2026-11-16)

[CI #593](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43825923063) **SUCCESS** for exact corrected code/test commit `ece7213059dd9835193faa2c582a311d26fc2496`. Completed Java job `133159787730` Maven logs show **52 payment-integration-service tests, 0 failures, 0 errors, 0 skips**; `JdbcPaymentRecoveryRepositoryIntegrationTest` **9/9**. TC-09-009-PROCESSING-ACTIVE and TC-09-009-PROCESSING-EXPIRED are **CI-VERIFIED**, including regression protection preventing reservation reacquisition after release via `processing_started`. Unrelated frontend/Terraform jobs were selectively skipped. Historical CI PENDING entries are superseded for this tested scope. The original fraud/issuer orchestrator is not yet wired to acquire the processing claim; the live issuer-write token guard and true distributed takeover/reconciliation remain OPEN.


## TC-09-009-OWNED-ISSUER — processing token-fenced synthetic issuer (CI PENDING)

| ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-009-OWNED-REPLAY | LIFE-09-04/05/09 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09009OwnedIssuerCommitIsAtomicAndIdenticalReplayDoesNotReprocess` | Opt-in orchestrator reserves one-time processing ownership before synthetic issuer fixture; issuer 00/version commits atomically with clearing token; replay reads 00 without repeating work. |
| TC-09-009-OWNED-BYPASS | LIFE-09-09 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09009UnfencedLegacyIssuerWriterCannotBypassProcessingReservation` | Existing unowned issuer writer cannot complete a payment once processing_started=TRUE; active token path may complete once; duplicate command rejected. |
| TC-09-009-OWNED-EXPIRED | LIFE-09-09 | `SyntheticPaymentAuthorizationOrchestratorIntegrationTest.tc09009ExpiredOriginalProcessingCannotCommitIssuerApproval` | Slow synthetic fixture outlives reservation; token-fenced issuer write fails; durable PENDING/no response persists; no second original processing reservation; recovery inspection eligible. |

This is an **opt-in issuer-stage** integration path. Legacy constructor behavior remains unchanged for non-enrolled synthetic payments, but the legacy issuer repository SQL refuses writes for any payment marked `processing_started`. The new issuer commit checks a current processing token and PostgreSQL-clock expiry under recovery row lock, then CAS-updates payment status, issuer code and version and clears the token in the **same transaction** while retaining `processing_started=TRUE`. Recovery cannot automatically reissue an issuer request. On failed/absent funds fixture, the opt-in path remains PENDING for later inspection rather than silently producing approval. **Fraud-stage ownership is not yet enforced** because its injected assessment precedes this reservation. No real issuer calls, downstream exactly-once effect, genuine JVM restart or authoritative reconciliation. Baseline CI #593: 52 tests; expected **55** with this increment. **CI PENDING** for corrected source/test commit `cb08b8e6fcadc583f0e0395851671dbd1a811ac6`.


### TC-09-009-OWNED-TRANSITION — generic authorization bypass guard (CI PENDING)

| ID | Executable test | Expected |
| --- | --- | --- |
| TC-09-009-OWNED-TRANSITION | `JdbcPaymentLifecycleRepositoryIntegrationTest.tc09009GenericTransitionCannotBypassStartedProcessingOwnership` | Once processing_started is TRUE, unfenced generic PENDING→APPROVED/DECLINED transitions fail, including after token release; unchanged payment/issuer record. |

The generic `saveTransition` SQL now conditionally rejects authorization-status changes after processing ownership has ever started. It does **not** block dispense or reversal transitions solely because processing_started is TRUE. Along with the issuer-specific legacy-write gate, this prevents those two unfenced authorization-write bypasses for enrolled payments. Expected payment module suite **56 tests**, corrected code/test SHA `d839104741b313e61a65cc091ca7e609414fd92c`. Earlier 55-test expectation is superseded; CI PENDING for the updated SHA. Full fraud-stage ownership, legacy constructor enrollment and all downstream effects remain outstanding.


## CI verification checkpoint — #600 (2026-11-16)

[CI #600](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43828083005) **SUCCESS** for exact source/test commit `d839104741b313e61a65cc091ca7e609414fd92c`. Completed Java job `133166629756` Maven logs show **56 payment-integration-service tests executed, 0 failures, 0 errors, 0 skipped**; `JdbcPaymentLifecycleRepositoryIntegrationTest` **11/11** and `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` **8/8**. TC-09-009-OWNED-REPLAY, OWNED-BYPASS, OWNED-EXPIRED and OWNED-TRANSITION are now **CI-VERIFIED** within their explicitly opt-in synthetic issuer-stage fencing scope. The historical CI PENDING labels for those cases are superseded. This does **not** establish fraud-stage ownership, default orchestrator enrollment, universal lifecycle fencing, authoritative issuer reconciliation, genuine JVM kill/restart recovery or production migration.


## TC-09-009-OWNED-FRAUD — processing ownership before synthetic fraud assessment (CI PENDING)

| Test ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-009-OWNED-FRAUD-A | LIFE-09-02/09 | `SyntheticPaymentFraudAssessmentServiceIntegrationTest.tc09009OwnedFraudStartsBeforeClientAndReplayNeverReassesses` | Original worker commits payment+work, reserves processing **before** calling injected fraud client; recovery and second original owner denied; replay is read-only; CONTINUE retains claim for issuer. |
| TC-09-009-OWNED-FRAUD-T | LIFE-09-02/09 | `SyntheticPaymentFraudAssessmentServiceIntegrationTest.tc09009OwnedFraudTerminalResultsReleaseOnlyTheirOwnClaim` | Fraud BLOCKED/UNAVAILABLE commits DECLINED/UNKNOWN with token+expiry CAS, clears its token, retains single-use marker, and persists no issuer 00/51. |
| TC-09-009-OWNED-FRAUD-E | LIFE-09-09 | `SyntheticPaymentFraudAssessmentServiceIntegrationTest.tc09009ExpiredFraudWorkerCannotWriteAfterLeaseAndRecoveryOnlyInspects` | Slow fraud client returns after processing lease expiry; stale worker cannot write DECLINED; PENDING/no issuer code remains for inspection, without reissuing an operation. |

Opt-in owned path now reserves the same one-time processing token after initial payment creation and **before** injected fraud assessment. Fraud CONTINUE passes the token unchanged to the separate synthetic issuer stage. Fraud terminal decisions use `saveFraudOutcomeWithProcessingClaim`, locking recovery-work row, checking current token and PostgreSQL-clock expiry, committing status/version CAS and releasing token in one transaction. Existing unowned constructors remain compatible for synthetic-only cases; **they are not enrolled in this ownership protection**. Tests do not establish an authenticated ATM fraud adapter, a real payment issuer, durable external request/response provenance or genuine JVM termination/restart. Expected payment-module count **59** (CI #600 verified prior 56). **CI PENDING** for source commit `137b88ee08018f36c4f232c6607d7fa4ea1ec500`.


## CI verification checkpoint — #605 (2026-11-16)

[CI #605](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43830132072) **SUCCESS** at exact source/test SHA `137b88ee08018f36c4f232c6607d7fa4ea1ec500`. Completed Java job `133173400363` Maven logs confirm **59 payment-integration-service tests, 0 failures, 0 errors, 0 skips**. `SyntheticPaymentFraudAssessmentServiceIntegrationTest` **6/6** and `SyntheticPaymentAuthorizationOrchestratorIntegrationTest` **8/8**. TC-09-009-OWNED-FRAUD-A/T/E are now **CI-VERIFIED** for opt-in original processing ownership acquired before injected synthetic fraud assessment, terminal fraud outcome token fencing, and expired original-worker refusal. Historical CI PENDING status for these tests is superseded. Default/unowned entrypoints, live authenticated fraud/issuer integration, authoritative reconciliation, real JVM kill/restart, dispense/reversal recovery and production migration remain OPEN.


## TC-09-009-JVM-DEATH — real process kill during owned fraud stage (CI PENDING)

| ID | Requirement | Executable test | Expected |
| --- | --- | --- | --- |
| TC-09-009-JVM-DEATH | LIFE-09-09 | `PaymentOwnedAuthorizationJvmRestartIntegrationTest.tc09009OwnedAuthorizationProcessDeathRestartsOnlyForInspection` | A separate child JVM creates PENDING + recovery work, reserves original ownership and enters synthetic fraud assessment; parent observes the DB record while the child is alive, forcibly terminates it, then starts a distinct JVM after processing lease expiry. The restarted JVM reads persisted PENDING with no issuer response, refuses a second original processing reservation and fraud replay, claims inspection-only recovery, marks REVIEW, and preserves the unchanged payment. |

Test-only child entry point: `PaymentOwnedAuthorizationCrashProbeMain`. Inspired by the already accepted Spec 06 `AuthorizationJvmCrashRecoveryIntegrationTest` **process-launch/forced-death pattern**, but tests a different failure boundary (Spec 09 original processing owner terminated **before fraud resolution**, not Spec 06 crash after successful authorization commit and before HTTP response). Test uses PostgreSQL 16 Testcontainers, actual `ProcessBuilder` child JVMs and `destroyForcibly()`. No actual payment/issuer/fraud network operations; review-only recovery does not resend anything. Expected module test count **60** (previous CI #605 verified 59). Source SHA `b9449e2ffa53ac680771caa02d480f7035357214`. **CI PENDING**; process exit, test execution and exact 60 count must be inspected before calling verified.


## CI verification checkpoint — #607 (2026-11-16)

[CI #607](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43832194235) **SUCCESS** at exact source/test commit `b9449e2ffa53ac680771caa02d480f7035357214`. Completed Java job `133180148771` Maven logs show **60 payment-integration-service tests, 0 failures, 0 errors, 0 skips**. `PaymentOwnedAuthorizationJvmRestartIntegrationTest` explicitly executed **1/1 PASS** (4.379 s). TC-09-009-JVM-DEATH is now **CI-VERIFIED** for a genuine forcibly terminated child JVM mid-synthetic-fraud assessment and a separate JVM performing inspection-only restart. Prior CI PENDING entries for this case are superseded. This does not demonstrate a live external issuer's authoritative outcome or dispense/reversal recovery.


## TC-09-009-EVIDENCE — immutable correlated inspection candidate (CI PENDING)

| Test | Executable method | Expected |
| --- | --- | --- |
| TC-09-009-EVIDENCE-REPLAY | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009InspectionEvidenceIsImmutableAndIdenticalReplaySafe` | Active AUTHORIZATION inspector records one evidence candidate; exact replay returns IDENTICAL_REPLAY; recorded APPROVED candidate does not mutate PENDING payment or fabricate issuer DE39; REVIEW revokes lease. |
| TC-09-009-EVIDENCE-CONFLICT | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009ConflictingEvidenceAndWrongFingerprintAreRejected` | Wrong request fingerprint rejected; conflicting source/digest/outcome rejected without overwriting first immutable evidence. |
| TC-09-009-EVIDENCE-LEASE | `JdbcPaymentRecoveryRepositoryIntegrationTest.tc09009ExpiredOrReplacedInspectorCannotRecordEvidence` | Expired/replaced recovery token cannot record candidate; current claim may record once. |

The review-only schema adds `payment_reconciliation_evidence` keyed by (payment_id,phase), with normalized source identifier/reference, stored canonical command fingerprint, evidence digest, and observed outcome. The JDBC repository acquires a work-row lock, verifies phase/current token/DB-time expiry/no active original processing, validates the existing payment's stored request fingerprint, and inserts an immutable candidate or accepts byte-for-byte field equality on replay. **This is a source-claimed inspection candidate, not authenticated authoritative external issuer evidence.** Authentication, signature/provenance verification, timestamp/freshness policy, contradiction resolution across sources, audited operator action, and any state transition remain unimplemented. No automatic approval, no issuer retry, no dispense/reversal effect. Earlier CI #607 verified **60** payment tests. New expected count **63**, exact test SHA `c66d1871d647a77f0cdfa5558ef8546a0c0b6963`, **CI PENDING**.


## CI verification checkpoint — #609 (2026-11-16)

[CI #609](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43834224969) **SUCCESS** on exact test/code commit `c66d1871d647a77f0cdfa5558ef8546a0c0b6963`. Completed Java job `133186950660` confirms **63 payment-integration-service tests, 0 failures, 0 errors, 0 skips**, and `JdbcPaymentRecoveryRepositoryIntegrationTest` **12/12** (including TC-09-009-EVIDENCE-REPLAY, -CONFLICT and -LEASE). Change detection and Java Build, Test & Coverage succeeded; Terraform/frontend were correctly skipped. Prior CI PENDING references for this exact evidence-persistence increment are superseded. This is inspection-only candidate storage with caller-supplied source/digest; authenticated external-source provenance, authoritative reconciliation and payment state resolution are NOT verified.


## TC-09-009-SIGNED-EVIDENCE — synthetic source-verification gateway (CI PENDING)

| Case | Executable test | Expected |
| --- | --- | --- |
| TC-09-009-SIGNED-A | `VerifiedAuthorizationEvidenceGatewayIntegrationTest.tc09009AuthenticatedSyntheticSourceEvidenceRecordedWithoutAuthorizing` | Current configured source/key, canonical HMAC-SHA256 signature and freshness accepted under live recovery lease; identical replay permitted; signed APPROVED candidate does not change PENDING authorization or issue DE39. |
| TC-09-009-SIGNED-T | `VerifiedAuthorizationEvidenceGatewayIntegrationTest.tc09009RejectTamperedAndUnknownKeyEvidence` | Digest tampering and nonallowlisted key ID denied with no evidence persisted. |
| TC-09-009-SIGNED-F | `VerifiedAuthorizationEvidenceGatewayIntegrationTest.tc09009RejectStaleFutureAndWrongPaymentEvidence` | Observation older than five minutes or more than 30 seconds in the future, wrong payment identity, or signed-but-mismatched request fingerprint rejected. |
| TC-09-009-SIGNED-L | `VerifiedAuthorizationEvidenceGatewayIntegrationTest.tc09009SignedEvidenceStillRequiresCurrentRecoveryLease` | Valid signature is not sufficient to bypass stale/replaced recovery lease; current inspector may record. |

New `VerifiedAuthorizationEvidenceGateway` is a synthetic-only opt-in verification boundary. Its canonical form uses length-prefixed UTF-8 fields and protocol version/domain separation; source/key allowlist is resolved through an injected key resolver, not stored in PostgreSQL. `HmacSHA256` verification uses constant-time comparison; application clock enforces age and future skew. This cryptographic proof establishes possession of the configured secret by the signer only—it **does not establish issuer authority, transport authentication, evidence truth or financial finality**. Existing public `recordAuthorizationEvidence` still allows direct caller-supplied observations without this gateway; all production callers must be required to traverse the authenticated boundary before this can be considered enforced. No replay nonce, source-side monotonic sequence, cross-source contradictions, signature persistence, key rotation policy, production secrets integration or lifecycle mutation is established.

Previous verified CI #609: **63** payment tests. Four new tests imply **67**; code/test SHA `19d41f81518e8e306a3f9074537e597623a1e4c0`; **CI PENDING**.


## CI verification checkpoint — #612 (2026-11-16)

[CI #612](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43837641434) **SUCCESS** for exact source commit `6a20fa8554b5338b3458fb50e590985329c92f82` (the synthetic signed evidence gateway plus the ISO 8583 documentation clarification). Completed Java job `133198326334` reports `payment-integration-service` **67 tests, 0 failures, 0 errors, 0 skipped**; `VerifiedAuthorizationEvidenceGatewayIntegrationTest` **4/4**, covering TC-09-009-SIGNED-A, -T, -F, and -L. Source/key HMAC checking, tampering rejection, bounds on observation freshness, claim/payment correlation, and stale recovery lease rejection are **CI-VERIFIED for the opt-in synthetic gateway**. Earlier CI #611 was CANCELLED rather than passed; its pending label is superseded by this exact-source CI #612 verification. Production source authentication, enforceable exclusive entrypoint, real issuer provenance and authoritative reconciliation remain NOT VERIFIED.


## TC-09-009-SIGNED-API — verified evidence gateway is the public Java entry point (CI PENDING)

| Test | Executable method | Expected |
| --- | --- | --- |
| TC-09-009-SIGNED-API | `VerifiedAuthorizationEvidenceGatewayIntegrationTest.tc09009UnverifiedEvidencePersistenceIsNotPublicApi` | `JdbcPaymentRecoveryRepository.recordAuthorizationEvidence` is neither public nor protected, while `VerifiedAuthorizationEvidenceGateway.verifyAndRecord` remains public. External-package callers cannot use the raw evidence-write API. |

The raw evidence-write persistence primitive is package-private; existing same-package JDBC integration tests intentionally retain access to verify ledger immutability, correlation and stale-lease fencing. **This restricts the public Java API but does NOT cryptographically prevent trusted same-package code, reflection, or independent SQL writers from bypassing signature verification.** An actual deployed integration must enforce the verified adapter path through module boundaries, database access controls and authenticated upstream routing. The change has no effect on the existing ledger's audit/data model. Last verified baseline **CI #612: 67/67**; expected new baseline **68**, source SHA `3260e0ac0956d893f01f559d555725ce8395dfb4`, **CI PENDING**.


## TC-09-009-EVIDENCE-ACL — distinct PostgreSQL evidence privileges (CI PENDING)

| ID | Executable test | Expected |
| --- | --- | --- |
| TC-09-009-EVIDENCE-ACL | `PaymentReconciliationEvidencePrivilegesIntegrationTest.tc09009ReaderCannotForgeEvidenceAndWriterCannotMutateRecordedEvidence` | Inspection reader role cannot INSERT evidence (SQLSTATE 42501); isolated writer role can INSERT but cannot UPDATE or DELETE existing records; original evidence remains unchanged. |

The review-only, separately maintained policy `docs/sql/09-payment-reconciliation-evidence-privileges.sql` defines read-only and append-only evidence permissions for separately provisioned NOLOGIN roles `payment_recovery_reader` and `payment_evidence_writer`. No production migration or role deployment occurs. **PostgreSQL table grants do not verify HMAC signatures or source truth:** the authorized writer can insert a forged row if its credentials are abused; enforce verified-gateway execution, credential separation, network policy, account ownership, role inheritance, and audit at a future production integration. Reader also requires appropriate access to other recovery tables separately. Source/test commit `c98f71aab0300df9792941c0e04634fa839ebf1e`, expected **69** payment module tests (prior CI #612 verified 67; CI #614 for API visibility expected 68 and remains separately unverified). CI PENDING for this source.


## CI verification checkpoint — #615 (2026-11-16)

[CI #615](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43840827845) **SUCCESS**, exact tested source/test SHA `c98f71aab0300df9792941c0e04634fa839ebf1e`. Completed Java job `133208990863`: **69 payment-integration-service tests, 0 failures, 0 errors, 0 skips**. `VerifiedAuthorizationEvidenceGatewayIntegrationTest` **5/5**, including TC-09-009-SIGNED-API; `PaymentReconciliationEvidencePrivilegesIntegrationTest` **1/1**, TC-09-009-EVIDENCE-ACL. Both cases are now **CI-VERIFIED** for Java API visibility and isolated test-database role permissions. Earlier CI #614 was CANCELLED, not passed. The privilege script remains review/test-only and is not deployed to production. Neither SQL roles nor package visibility prove external issuer authority or guarantee signature verification against privileged/same-package bypasses.


## TC-09-009-ISO-CORRELATION — original synthetic ISO 8583 identity checks (CI PENDING)

| Case | Executable test | Expected |
| --- | --- | --- |
| TC-09-009-ISO-MATCH | `SyntheticIso8583CorrelationVerifierIntegrationTest.tc09009ExactIsoOriginalIdentityAndIndependentRouteMatch` | Immutable persisted payment attributes and separately supplied trusted original routing context match; inspection does not alter payment state or issuer response. |
| TC-09-009-ISO-ROUTE | `SyntheticIso8583CorrelationVerifierIntegrationTest.tc09009WrongAcquirerSourceNodeAndOriginalMtiFailClosed` | Wrong acquirer/source node rejected; unsupported original MTI rejected. |
| TC-09-009-ISO-IDENTITY | `SyntheticIso8583CorrelationVerifierIntegrationTest.tc09009WrongAmountRrnStanDe7OrFingerprintFailClosed` | Mismatched amount, DE37 RRN, DE11 STAN, DE7 timestamp, or canonical request fingerprint rejected. |
| TC-09-009-ISO-MISSING | `SyntheticIso8583CorrelationVerifierIntegrationTest.tc09009AbsentPaymentAndUntrustedExpectationAreNotCorrelated` | Absent payment and conflicting independently configured expected route fail closed. |

`SyntheticIso8583CorrelationVerifier` is an **inspection-only** PostgreSQL validator. It checks terminal, RRN, STAN, DE7, minor-unit amount, currency, processing code, request fingerprint and a separately injected routing context (synthetic acquiring institution, forwarding institution, source node, original MTI 0100). The routing expectation MUST be obtained from an independent trusted upstream/acquirer configuration, never copied from the observation being tested. These extra routing attributes are **not yet persisted** in the existing payment schema; equality against independently supplied expected routing is a synthetic contract rather than independently anchored external evidence. This verifier is **not wired into `VerifiedAuthorizationEvidenceGateway.verifyAndRecord`**, and neither read-only matching nor HMAC proves external issuer authenticity or financial finality. The synthetic profile omits real network DE90, transmission-year disambiguation, channel-specific processing-code and routing variations, and live ISO 8583 parsing/MAC validation. These require a separately vetted network integration before authoritative reconciliation or lifecycle mutation. Four new tests from source/test SHA `e8afba187d8aeb28ae088e3d3c90795ed7db29cc`; expected **73** payment-module tests (CI #615 verified **69**). **CI PENDING**.


## CI verification checkpoint — #617 (2026-11-16)

[CI #617](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43843062231) **SUCCESS** at exact tested source/test SHA `e8afba187d8aeb28ae088e3d3c90795ed7db29cc`. Java job `133216575998` Maven logs show **73 payment-integration-service tests, 0 failures, 0 errors, 0 skipped**. `SyntheticIso8583CorrelationVerifierIntegrationTest` executed **4/4 PASS** (8.195 s). TC-09-009-ISO-MATCH, -ROUTE, -IDENTITY, -MISSING are **CI-VERIFIED** for inspection-only PostgreSQL synthetic identity/routing comparison. Prior CI PENDING status for the four cases is superseded. This test does not provide a live external ISO 8583 issuer integration, authenticated routing provenance, or reconciliation state transition.


## TC-09-009-ROUTING-SNAPSHOT — once-only original routing capture (CI PENDING)

| Case | Test method | Expected |
| --- | --- | --- |
| TC-09-009-ROUTE-SNAPSHOT | `JdbcOriginalPaymentRoutingRepositoryIntegrationTest.tc09009OriginalRouteCapturedOnceAndExactReplayAccepted` | Append once before processing; exact replay idempotent; later persisted correlation succeeds without authorization mutation. |
| TC-09-009-ROUTE-CONFLICT | `JdbcOriginalPaymentRoutingRepositoryIntegrationTest.tc09009ConflictCannotOverwriteOriginalRouting` | Different acquiring route denied; original retained; persisted verifier rejects conflicting observation. |
| TC-09-009-ROUTE-MISSING | `JdbcOriginalPaymentRoutingRepositoryIntegrationTest.tc09009MissingRoutingFailsClosedEvenWhenIsoFieldsMatch` | Matching ISO identifier tuple is insufficient if trusted routing snapshot is absent. |
| TC-09-009-ROUTE-FROZEN | `JdbcOriginalPaymentRoutingRepositoryIntegrationTest.tc09009CannotRegisterOrChangeRouteOnceOriginalProcessingStarted` | Once original processing is reserved, further writes (even identical) are denied before/after claim release. |
| TC-09-009-ROUTE-NOBACKFILL | `JdbcOriginalPaymentRoutingRepositoryIntegrationTest.tc09009OriginalProcessingBeforeRoutingCaptureCannotBeBackfilled` | Recovery cannot backfill invented trusted routing context after original processing began. |

New `payment_original_routing` in review-only PostgreSQL DDL captures the independently validated acquiring/forwarding institution, source node and original MTI once. `JdbcOriginalPaymentRoutingRepository.captureBeforeProcessing` locks original recovery work, requires READY + processing_started=FALSE + PENDING/version=0 + no issuer response; `INSERT .. ON CONFLICT DO NOTHING` permits only identical original replay, never overwrite. `SyntheticIso8583CorrelationVerifier.requirePersistedCorrelated` refuses missing stored routing context and compares route/transaction against the persisted original. **It is NOT yet integrated into original acquisition path**, which can still reserve processing without routing; not all original payments are guaranteed to have snapshots. Routing provenance is asserted by upstream acquisition caller, not cryptographically authenticated in this code; enforcement at service entrypoint and production DB roles remain future work. Signed evidence gateway still does not bind original route fields or call this verifier; no issuer authorization or financial reconciliation. Five new PostgreSQL tests at SHA `50faaaddd4337d71bc99fa337e2114b3682db815`; expected **78** payment integration tests (CI #617 verified 73). CI PENDING.


## CI verification checkpoint — #623 (2026-11-16)

[CI #623](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43846298827) **SUCCESS** on exact tested source/test SHA `50faaaddd4337d71bc99fa337e2114b3682db815`. Completed Java job `133227465537`: `payment-integration-service` **78 tests, 0 failures, 0 errors, 0 skips**. `JdbcOriginalPaymentRoutingRepositoryIntegrationTest` **5/5 PASS** (11.30 s), covering TC-09-009-ROUTE-SNAPSHOT/-CONFLICT/-MISSING/-FROZEN/-NOBACKFILL. These cases are now **CI-VERIFIED** for append-once synthetic original routing registration, replay consistency, rejection of conflicting or post-processing writes and fail-closed persisted-route correlation. Prior CI PENDING references for these cases are superseded. The tests do not establish mandatory original routing capture at all entrypoints, authenticated network routing provenance, signed full-tuple evidence binding, or authoritative issuer reconciliation.


## TC-09-009-ROUTED-ENTRY — opt-in owned authorization requires original routing (CI PENDING)

| Case | Test method | Expected |
| --- | --- | --- |
| TC-09-009-ROUTED-ENTRY-OK | `SyntheticOwnedRoutingAuthorizationIntegrationTest.tc09009RouteAwareOwnedAuthorizationCapturesRoutingBeforeFraudAndIssuer` | New opt-in entrypoint captures immutable original routing before single-use processing and fraud/issuer fixture; duplicate with same route replays 00 without new effects. |
| TC-09-009-ROUTED-ENTRY-CONFLICT | `SyntheticOwnedRoutingAuthorizationIntegrationTest.tc09009RouteAwareReplayRejectsConflictingAcquirerWithoutEffects` | Replayed transaction with different acquiring route is rejected before fraud or issuer can rerun; original route remains intact. |
| TC-09-009-ROUTED-ENTRY-MISSING | `SyntheticOwnedRoutingAuthorizationIntegrationTest.tc09009MissingRouteCannotInvokeFraudOrIssuerOnStrictPath` | Null original route rejected before any payment creation, fraud or issuer effect. |
| TC-09-009-ROUTED-ENTRY-LEGACY | `SyntheticOwnedRoutingAuthorizationIntegrationTest.tc09009PriorUnroutedOwnedStartCannotInventOriginalRouteOnReplay` | Previously started unrouted original cannot be retroactively blessed with route via strict replay, and no second fraud/issuer operation occurs. |

`SyntheticPaymentAuthorizationOrchestrator.authorizeWithRoute` opts into a strict original routing capture path through `SyntheticPaymentFraudAssessmentService.submitAndAssessOwnedWithRoute`. It captures the acquisition-supplied original route before the single-use processing claim and injected fraud fixture, checks an identical replay's stored original route, and rejects conflicting or missing route. **This is not yet mandatory for all application entrypoints**: the existing `authorize` and `submitAndAssessOwned` methods remain intentionally backward-compatible, while no trusted network route provider is integrated. A replay racing original snapshot capture may be conservatively rejected rather than polling until capture completes. No signed evidence full-tuple binding, issuer source-of-truth or financial resolution is implemented. Test/code SHA `354203867550f561a94012152ce14fd91f9f2b5c`; expected **82** payment integration tests (CI #623 verified 78). CI PENDING.


## CI verification checkpoint — #626 (2026-11-16)

[CI #626](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43849557263) **SUCCESS** at exact tested source/test SHA `354203867550f561a94012152ce14fd91f9f2b5c`. Java job `133238547887`: **82 payment-integration-service tests, 0 failures, 0 errors, 0 skips**. `SyntheticOwnedRoutingAuthorizationIntegrationTest` **4/4 PASS** (8.465s). TC-09-009-ROUTED-ENTRY-OK/-CONFLICT/-MISSING/-LEGACY are **CI-VERIFIED** for the explicitly opted-in route-aware authorization entrypoint: route capture before fraud and issuer, safe matching replay, rejection of conflicting acquirer and missing route, and rejection of retroactive routing registration. Prior CI PENDING references for these exact tests are superseded. The legacy `authorize`/`submitAndAssessOwned` paths remain available and are not universally route-enforced; authenticated original route provenance, signed full-ISO-tuple evidence binding and authoritative issuer reconciliation remain unverified.


## TC-09-009-SIGNED-ISO-V2 — signed complete original transaction binding (CI PENDING)

| Case | Test method | Expected |
| --- | --- | --- |
| TC-09-009-SIGNED-ISO-V2-OK | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2SignedOriginalTransactionAndStoredRouteRecordOnlyEvidence` | HMAC-SHA256 V2 verifies original transaction and persisted route, stores only inspection evidence, allows exact replay, does not resolve authorization or synthesize issuer DE39. |
| TC-09-009-SIGNED-ISO-V2-MISMATCH | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2ValidSignatureForWrongAcquirerOrRrnFailsCorrelation` | Even a cryptographically valid signature is rejected when original acquirer/route or DE37 RRN disagrees with persisted original. |
| TC-09-009-SIGNED-ISO-V2-TAMPER | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2TamperedBoundIsoFieldsAndDifferentPaymentRejected` | Reusing a signature after changing signed amount or presenting it for another payment is rejected. |
| TC-09-009-SIGNED-ISO-V2-MISSING | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2MissingOriginalRouteAndUnsignedLegacyPathFailClosed` | Missing persisted original route fails closed, and V1 gateway write cannot bypass configured V2-only gateway. |

`VerifiedAuthorizationEvidenceGateway` supports opt-in V2 `SignedCorrelatedObservation` with unique domain `SPEC09-SYNTHETIC-CORRELATED-EVIDENCE-V2`. The HMAC covers payment UUID, source/key/reference, original evidence digest/fingerprint/outcome/freshness and all synthetic original ISO transaction attributes (terminal, DE11, DE37, DE7, amount, currency, processing code) plus acquiring/forwarding institution, source node, original MTI. `verifyAndRecordCorrelated` validates signature/key/time/payment-claim first and then calls `SyntheticIso8583CorrelationVerifier.requirePersistedCorrelated` before writing through the existing lease-fenced immutable evidence ledger. V2-configured gateway rejects calls through its V1 write method. The older V1 fixture constructor remains for backward compatibility and **is not end-to-end enforced or production-grade**; V2 signature and original route are **not durably retained with evidence records** or protected against concurrent privileged SQL alterations. True issuer authority, transport authentication, key management, real DE90/year, and transaction-state reconciliation are out of scope. Test SHA `bdce430da6eadd7ad1c28fdfa1fc95f56f7b0f9c`, expected **86** payment tests (CI #626 verified 82), **CI PENDING**.


## CI verification checkpoint — #628 (2026-11-16)

[CI #628](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43851958058) **SUCCESS** at exact tested source/test SHA `bdce430da6eadd7ad1c28fdfa1fc95f56f7b0f9c`. Completed Java job `133246725701`: `payment-integration-service` **86 tests, 0 failures, 0 errors, 0 skipped**. `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest` **4/4 PASS** (7.898 s). TC-09-009-SIGNED-ISO-V2-OK/-MISMATCH/-TAMPER/-MISSING are **CI-VERIFIED** for opt-in V2 HMAC-bound original synthetic transaction/routing correlation, cross-payment and tamper rejection, missing-route fail-closed behavior, replay, and no financial lifecycle mutation. Earlier CI PENDING label for these tests is superseded. Production issuer authentication, complete durable signed envelope, atomic evidence/correlation snapshot, and global entrypoint enforcement remain unverified.


## TC-09-009-SIGNED-ISO-V2-ATOMIC — one transaction for correlation and evidence insert (CI PENDING)

| Case | Executable method | Expected |
| --- | --- | --- |
| TC-09-009-V2-ATOMIC-LEASE | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009AtomicV2RejectsExpiredRecoveryLeaseWithoutWriting` | Expired/stolen recovery claim cannot insert evidence; fresh lease succeeds. |
| TC-09-009-V2-ATOMIC-ROUTE | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009AtomicV2RejectsPreviouslyChangedRoute` | After a privileged SQL route change is committed, a previously valid signed original route cannot be used to insert evidence and payment remains PENDING. |

`VerifiedAuthorizationEvidenceGateway.verifyAndRecordCorrelated` now delegates to package-internal `JdbcPaymentRecoveryRepository.recordCorrelatedAuthorizationEvidence`. One PostgreSQL transaction checks the active lease, locks recovery work + original payment (`FOR UPDATE OF w,p`), compares immutable ISO identity, locks and rechecks original routing (`FOR UPDATE`), then inserts or verifies immutable evidence before commit. The pre-existing V1 synthetic path and same-package trusted writer remain separate. This reduces the previous read/write TOCTOU window **against concurrent ordinary SQL writers**. The tests exercise lease fencing and a route change committed **before** correlation; they do **not yet prove blocking under an actively concurrent route writer**. No production DB lock topology review, signed-envelope audit persistence, real authenticated issuer source or automatic financial reconciliation. Two new tests on SHA `a0e22d28b08f00d1b87ec7d6619c1709d08c567b`; expected **88 payment tests**, baseline CI #628 **86**. CI PENDING.


## CI #632 failure and corrective boundary mapping (2026-11-16; re-verification PENDING)

[CI #632](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43855393035) completed **FAILURE** at code SHA `a0e22d28b08f00d1b87ec7d6619c1709d08c567b`. Payment module ran **88 tests, 2 failures, 0 errors, 0 skips**. Existing TC-09-009-SIGNED-ISO-V2-MISMATCH and TC-09-009-SIGNED-ISO-V2-MISSING expected the public V2 gateway's `UntrustedObservationException` but received the new atomic repository's `ConflictingReconciliationEvidenceException`. The new TC-09-009-V2-ATOMIC-LEASE and TC-09-009-V2-ATOMIC-ROUTE cases did not appear in the failure list, but the overall suite is **NOT VERIFIED**.

**Corrective commit `7ad0131c174a12a5232029f7d49eab07686a4ecc`** catches the repository correlation conflict in `VerifiedAuthorizationEvidenceGateway.verifyAndRecordCorrelated` and maps it to `UntrustedObservationException`, without catching `StaleRecoveryEvidenceLeaseException` or allowing rejected evidence to persist. No assertion was loosened. Expected result on re-verification: **88/88**. **CI PENDING**.


## CI #633 failure and final V2 route assertion correction (2026-11-16; CI PENDING)

[CI #633](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43858071007), Java job `133267485929`, **FAILED** at source/test SHA `7ad0131c174a12a5232029f7d49eab07686a4ecc`: **88 payment tests, 1 failure, 0 errors, 0 skips**. The previously failing V2 mismatch/missing-route cases passed after gateway exception mapping. Remaining TC-09-009-V2-ATOMIC-ROUTE (`tc09009AtomicV2RejectsPreviouslyChangedRoute`) correctly received public `UntrustedObservationException` but its new test expected repository `ConflictingReconciliationEvidenceException`.

Corrective test-only commit `22bdbee369cae53a8ee5f4b3247eb782ac0200c6` updates this one assertion to the public gateway exception, retaining checks for no evidence persisted and payment PENDING/no issuer DE39. No production logic changed or verification relaxed. Expected **88 payment tests**; re-verification **PENDING**. Last verified green CI #628 **86/86**.


## CI verification checkpoint — #634 (2026-11-16)

[CI #634](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43860001058) **SUCCESS** on exact tested source/test SHA `22bdbee369cae53a8ee5f4b3247eb782ac0200c6`. Java job `133274081296`: **88 payment-integration-service tests, 0 failures, 0 errors, 0 skips**. `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest` **6/6 PASS** (12.90 s), including TC-09-009-V2-ATOMIC-LEASE and TC-09-009-V2-ATOMIC-ROUTE. CI #632 (2 failures) and CI #633 (1 failure) are historical failed checkpoints, superseded by this exact-source PASS. The V2 public gateway rejects mismatched original evidence with `UntrustedObservationException`, while expired claims retain distinct lease-fencing rejection; negative cases also assert no payment authorization effect. This validates atomic single-transaction implementation and previously committed route-change rejection, **not an explicit simultaneous held-row-lock/blocking concurrency test**.


## TC-09-009-V2-ATOMIC-CONCURRENT — two-session held-lock contention (CI PENDING)

| Case | Executable method | Expected |
| --- | --- | --- |
| TC-09-009-V2-ATOMIC-CONCURRENT | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009AtomicV2BlocksConcurrentRoutingAndPaymentUpdates` | In a real PostgreSQL Testcontainers database, an authenticated synthetic V2 evidence-write transaction acquires payment/route locks before pausing inside a test-only `BEFORE INSERT` trigger on an advisory lock. A **separate JDBC session** receives SQLSTATE `55P03` for both a conflicting original-route UPDATE and a payment amount UPDATE under bounded `lock_timeout`. Once the trigger is released, evidence commits exactly once and routing, amount, payment authorization and issuer DE39 remain unchanged. |

The test uses a PostgreSQL advisory-lock rendezvous and `pg_stat_activity` to observe an insert waiting after row locks, rather than assuming timing from sleeps. Its trigger and advisory key are test-only. A second session checks actual database-level row blocking under simultaneous work. **Not a production lock benchmark:** source-identity authentication, abnormal process termination, privileged role bypass, long-term audit, and high-load contention remain independent concerns. Test SHA `f1598d8b799a411d1ee89dfe0d3f8227fa2315d8`; expected **89** payment tests vs CI #634's verified **88**. **CI PENDING**.


## CI #635 trigger fixture syntax failure and fix (2026-11-16; RE-VERIFICATION PENDING)

[CI #635](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43865275130) **FAILED** at exact source/test SHA `f1598d8b799a411d1ee89dfe0d3f8227fa2315d8`. Java job `133292205007`: **89 payment tests, 0 assertion failures, 1 error, 0 skipped**. The only error was `tc09009AtomicV2BlocksConcurrentRoutingAndPaymentUpdates`, at test line 245: PostgreSQL `CREATE FUNCTION` failed with `syntax error at or near "$"` (SQL position 81) because the test-only PL/pgSQL body used bare single-dollar delimiters, not valid SQL string quoting. The test never reached the intended concurrent row-lock assertion.

Test-only corrective commit `f931c40eca616e5a5f318fb789d958c7e8cbc2b5` replaces the invalid bare `$` function-body delimiter with a valid single-quoted PostgreSQL function body (no embedded apostrophes). Production lock/transaction code and all test assertions are unchanged. New CI verification **PENDING**, expected **89/89**; last verified green CI #634 **88/88**. A pass must be confirmed from the replacement Maven logs, not inferred from the syntax fix.


## CI verification checkpoint — #636 (2026-11-16)

[CI #636](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43867031804) **SUCCESS** for exact tested source/test SHA `f931c40eca616e5a5f318fb789d958c7e8cbc2b5`. Java job `133298220412`: **89 payment-integration-service tests, 0 failures, 0 errors, 0 skips**. `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest` **7/7 PASS** (15.77s), including **TC-09-009-V2-ATOMIC-CONCURRENT**. The PostgreSQL Testcontainers two-session regression demonstrates a concurrent routing and payment UPDATE each receives `55P03` while the V2 evidence transaction holds locks, followed by successful evidence commit and unchanged original route/amount, PENDING authorization and null issuer response. The test-only BEFORE INSERT trigger is disposable and does not represent production DDL. Prior CI #635 **FAILED** at trigger creation before concurrency assertions; CI #636 supersedes that pending status. This is **CI-VERIFIED for the tested lock contention scenario**, not proof of arbitrary workloads, privileged bypass prevention or live issuer authority.


## TC-09-009-V2-FORENSIC — exact signed envelope and append-only audit retention (CI PENDING)

| Case | Executable test | Expected |
| --- | --- | --- |
| TC-09-009-V2-AUDIT-REVERIFY | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditPersistsCanonicalBytesAndReverifiesAcrossInstances` | V2 atomic evidence recording retains exact canonical signed payload and 32-byte HMAC with source/key ID/timestamp; new gateway instance re-verifies; exact replay does not duplicate audit records. |
| TC-09-009-V2-AUDIT-TAMPER | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditRejectsReSignedReplayAndDetectsDbTampering` | A separately signed replay with changed signed timestamp cannot replace prior audit and is rejected; a privileged SQL signature modification is detected by historical HMAC re-verification. |
| TC-09-009-V2-AUDIT-LEGACY | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditMissingKeyAndLegacyEvidenceAreNotReverified` | Missing audit returns false, and legacy V1 evidence cannot be retroactively upgraded to trusted V2 audit merely by presenting the later signature. |

New review/test-only `payment_signed_evidence_v2` is append-only from supported Java path, with `(payment_id,phase)` PK/FK to the existing inspection evidence. The V2 gateway verifies HMAC/key/time/claim then writes the **exact** canonical synthetic identity payload, HMAC, key ID and observation time **in the same transaction** as the immutable evidence row. Identical V2 audit replay is byte-for-byte; re-signing altered material causes rollback. Historical re-verification recomputes HMAC from stored bytes using an independently retained/resolved key version **without imposing the original five-minute freshness window**. This detects tampering of stored payload/signature **when signing keys remain trusted**, but does not interpret stored bytes to re-check semantic payment state, establish issuer truth, detect collusion/privileged edits backed by stolen keys, or guarantee production write protection. No raw ISO 8583 packets or cardholder data are stored.

Last verified **CI #636 89/89**; new tests at code/test SHA `c16de264455a66a918416c663924932ae167595f`, expected **92** payment tests. **CI PENDING**. Deployment/role hardening and key rotation/retention are not implemented.


## CI #640 compilation failure and corrective fix (2026-11-16; CI PENDING)

[CI #640](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43870399626) **FAILED during Java compilation** at source/test SHA `c16de264455a66a918416c663924932ae167595f`; its payment integration tests **did not run**. Compiler errors:
- `JdbcPaymentRecoveryRepository.java:303`: undefined `audit` referenced in the V1 `recordAuthorizationEvidence` path; the V2 audit insert had been placed in the wrong method.
- `VerifiedAuthorizationEvidenceGateway.java:153`: invalid `paymentId()` invocation on UUID parameter in historical audit lookup.

Corrected with code SHAs `9b3b929444d2e2aad8952e8018bd97c00983468d` (V1 retains existing evidence-only commit; V2 atomic method performs evidence + V2 audit insertion together) and `a6f9916c1863ffa293a642164411219f24b87be5` (pass UUID directly into `findSignedAuthorizationAudit`). These are compilation/scoping fixes, **not verified test passes**; expect 92 payment tests if compilation succeeds. Last confirmed green remains CI #636 (89/89). Re-verification **CI PENDING**.


## TC-09-009-V2-RETAINED-STATE — signed evidence semantic consistency (CI PENDING)

| Case | Automated PostgreSQL regression | Acceptance requirement |
| --- | --- | --- |
| TC-09-009-V2-STATE-EVIDENCE | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditDetectsPersistedEvidenceAndRouteDivergence` | Original valid HMAC/retained payload passes; privileged change to recorded source reference fails; restoring reference permits verification; independently changed captured route fails even though retained HMAC is still valid. |
| TC-09-009-V2-STATE-PAYMENT | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditDetectsPersistedPaymentIdentityDivergence` | Privileged mutation of persisted amount makes unchanged, authentic signed audit fail verification. |

Strict decoder accepts exactly 23 length-prefixed UTF-8 fields of the versioned synthetic V2 domain, rejects truncation, excess bytes and malformed UTF-8. Decoded payment identities, signed metadata and original route/amount are compared against recorded evidence and payment through one read-only PostgreSQL statement. This does NOT authenticate external issuer authority, block privileged database modification, or reconstruct real ISO 8583 network messages. Added 2 tests after previous 92-test target, hence **94 expected** if all run. Code/test commits `f6dc49a`, `86e8dd4`, `bf2b7a2`; **CI PENDING**. Do not mark tests passing without CI logs.

| TC-09-009-V2-AUDIT-MALFORMED | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditMalformedRetainedPayloadFailsClosed` | Retained V2 canonical bytes corrupted under valid database byte-length constraints cause historical verification to return false, without any authorization state mutation. |

Additional targeted regression after retained-state checks: **95 expected payment-module tests**, CI unverified at code/test SHA `5b135ff`. `fa374b4` also makes malformed repository material fail closed when read instead of propagating a runtime validation error. Actual successful test count must be verified from a matching CI run.

| TC-09-009-V2-TIMESTAMP-PRECISION | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2RejectsSubMicrosecondObservationTime` | V2 signed evidence rejects timestamps finer than PostgreSQL microsecond precision before signing/persistence; accepts an exact six-digit fractional timestamp without rounding. |

Added Java-only precision regression at SHA `969ad6c` following validation SHA `05c3e06`. **Expected 96 payment tests**, not CI-verified; no successful execution is claimed.

| TC-09-009-V2-AUDIT-RESIGNED-AMOUNT | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditRejectsValidlyResignedIncorrectPaymentAmount` | A privileged test writer replaces retained V2 canonical bytes and signature with a **validly re-signed** envelope containing a different original amount. Historical inspection must reject despite a matching HMAC because the original persisted payment amount differs, while payment remains PENDING and issuer response absent. |

Expected **97 payment-module tests** after the new regression at source/test commit `bc48e53`. **CI PENDING** for this commit. No real issuer provenance or production key custody is demonstrated.

| TC-09-009-V2-AUDIT-RESIGNED-DOMAIN | `VerifiedCorrelatedAuthorizationEvidenceIntegrationTest.tc09009V2AuditRejectsResignedWrongDomain` | A privileged test writer changes only the length-preserving V2 canonical signing domain to V3, computes a new **valid** HMAC with the known synthetic test key, and verifies historical inspection rejects the incompatible domain while payment remains PENDING with no issuer response. |

Expected **98 payment-module tests** following test SHA `d310f6c`; **CI PENDING**. The test independently asserts that the persisted forged material has a valid HMAC before checking domain-separation rejection.
