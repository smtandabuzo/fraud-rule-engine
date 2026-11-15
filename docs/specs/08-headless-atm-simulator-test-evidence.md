# Spec 08 — Headless ATM Simulator Verification Evidence

## Initial implementation — awaiting CI

- **Base:** merged Spec 07 PR #4, merge commit `f03fc4b191b7f8d5c7650e652ce008f29ccfe45b`.
- **Branch:** `spec/08-headless-atm-simulator`.
- **Implementation:** `AtmSimulationRequestFactory` builds deterministic synthetic framed `0200` requests; `HeadlessAtmTcpClient` performs a bounded IPv4 loopback TCP exchange through Spec 07 framing, checks `0210` correlation, and distinguishes `DECLINED`, `UNKNOWN` and `RESPONSE_APPROVED_UNVERIFIED`.
- **Tests:** `AtmSimulationRequestFactoryTest` and `HeadlessAtmTcpClientTest`. No CI PASS is claimed until the exact head commit is verified.
- **Known exclusions:** No real payment integration listener, no verified running Spec 06 service, no cash dispense or reversal simulation, no durable financial lifecycle, no remote/TLS transport, no production-use claim. The approved TC-07-007 cross-service deferral remains open.

## TC-08-005 reversal-advice format slice — CI pending

- `AtmSimulationReversalFactory` derives `0420` DE90 from the original `0200` STAN and transmission time together with **trusted synthetic** acquiring/forwarding institution IDs. It neither invents institution IDs from unrelated fields nor mutates financial state.
- Three `AtmSimulationReversalFactoryTest` cases cover deterministic DE90/secondary bitmap, `0430` correlation and invalid fixtures.
- **Not verified:** physical/simulated dispense, reversal network exchange, response DE39 semantic acceptance, durable business reversal or live service integrations. Exact-head CI not yet verified.

## CI #465 — initial ATM and reversal format slices verified (2026-11-15)

- [CI #465](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43709603553) **SUCCESS** for exact commit `b61abf92b10474b316ca23f65045bc90e9cd3449`.
- **All reported jobs passed:** Build, Test & Coverage; Terraform Format & Validate; Frontend Build & Tests.
- **TC-08-001:** `AtmSimulationRequestFactoryTest` exercises deterministic framed `0200` messages and invalid synthetic fixture rejection.
- **TC-08-002 / TC-08-003:** `HeadlessAtmTcpClientTest` exercises loopback TCP `0200/0210` exchange, correlation failure, timeout, and explicitly unverified approval classification.
- **TC-08-005 (format only):** `AtmSimulationReversalFactoryTest` exercises `0420` DE90/secondary bitmap and `0430` correlation, plus invalid inputs.
- **Not verified by these tests:** a running payment-integration listener or Spec 06 service, durable request replay/financial effects, simulated dispense workflow, actual network reversal exchange, transaction recovery or production/TLS readiness. TC-07-007 remains OPEN/PARTIAL with its approved deferral.

## Dispense scenario decision slice — CI pending

- `AtmDispenseScenarioEngine` introduces deterministic simulated dispense outcome classification gated on both a correlated, protocol-level approval status and an **independent trusted synthetic financial-readiness fixture** matching terminal/RRN/STAN/amount.
- `AtmDispenseScenarioEngineTest` adds four methods covering decline/unknown block, refusal of unverified approval, deterministic simulated success/failure with explicitly trusted fixtures, and invalid fixture rejection.
- This code has **not** been verified by exact-head CI yet; prior CI #465 covers only earlier changes. It neither posts financial effects, changes ATM hardware state, nor sends reversal advice. Do not mark ATM-08-04 fully accepted until lifecycle and integration requirements are met.

## CI #469 — deterministic dispense policy (2026-11-15)

- [CI #469](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43710425499) **SUCCESS** at exact branch-head SHA `5471e312ddd37a607b6122862498d8ce0698f7eb`.
- Jobs **Build, Test & Coverage**, **Terraform Format & Validate**, and **Frontend Build & Tests** all completed successfully.
- `AtmDispenseScenarioEngineTest.tc08003DeclineAndUnknownBlockDispenseRegardlessOfFixtures`: DECLINED and UNKNOWN cannot result in simulated dispense.
- `AtmDispenseScenarioEngineTest.tc08004ApprovalWithoutTrustedFinancialReadinessMustNotDispense`: `0210/00` is insufficient without matching independently trusted readiness.
- `AtmDispenseScenarioEngineTest.tc08004DeterministicSuccessAndFailureRequireTrustedExactMatch`: explicit synthetic fixtures produce deterministic simulation-only success/failure.
- `AtmDispenseScenarioEngineTest.tc08007RejectsMalformedReadinessFixtures`: malformed readiness rejected.
- **Limitations:** The readiness fixture is supplied by the test, not the running Spec 09 financial lifecycle. No automatic reversal network transmission, durable settlement, physical dispense, production ATM listener, or end-to-end Spec 06 service verification. TC-07-007 remains OPEN / PARTIAL under the approved deferral.

## TC-08-005 network reversal exchange (CI pending)

- `AtmDispenseFailureReversalClient` sends a framed `0420` only on `SIMULATED_DISPENSE_FAILURE` and checks `0430` DE3/4/7/11/37/41/49/90 correlation.
- Five new `AtmDispenseFailureReversalClientTest` cases cover real loopback protocol acknowledgement (`ACKNOWLEDGED_UNVERIFIED`), explicit rejection, identity mismatch, read timeout and bypass when dispense was blocked or successful.
- No live payment service, authoritative reversal completion, durable settlement rollback, replay, crash recovery, or outbox assertion. Exact-head CI not yet verified; do not mark these cases PASS before a successful run.

## CI #473 — reversal network exchange (2026-11-15)

- [CI #473](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43711245621) **SUCCESS** at exact SHA `14239aa886abd3c5ef81607dc4da50dc39cec048`.
- **Passed jobs:** Build, Test & Coverage; Frontend Build & Tests; Terraform Format & Validate.
- **TC-08-005-T:** `AtmDispenseFailureReversalClientTest.tc08005DispenseFailureTransmitsCorrelated0420AndAccepts0430ProtocolAck` — synthetic dispense failure sends framed `0420`, receives correlated `0430/00`, and classifies it `ACKNOWLEDGED_UNVERIFIED`.
- **TC-08-005-R:** `tc08005ReversalRejectionCannotBeReportedAsSuccess` — correlated rejection produces `REJECTED`.
- **TC-08-005-C:** `tc08005Mismatched0430CannotConfirmReversal` — mismatched STAN produces `UNKNOWN`.
- **TC-08-005-U:** `tc08005TimeoutIsUnknownNotDurableReversalSuccess` — timeout produces `UNKNOWN`.
- **TC-08-003-R:** `tc08003BlockedOrSuccessfulDispenseMustNotTransmitReversal` — no reversal when dispense was not a simulated failure.
- **Boundaries:** Loopback protocol stub only; no verified running Spec 06 or Spec 09 financial service, durable posting or reversal state, recovery, production/TLS listener or physical dispense. The deferred TC-07-007 cross-service integration remains OPEN/PARTIAL.

## Orchestrated synthetic end-to-end protocol scenario — CI pending

- `HeadlessAtmScenarioRunner` sequences `0200/0210` submission, trusted fixture-gated synthetic dispense decision, and conditional `0420/0430` exchange only on simulated dispense failure.
- `HeadlessAtmScenarioRunnerTest` verifies real loopback TCP messages on separate withdrawal and reversal protocol stubs; a decline and an unverified approval each block dispensing and reversal.
- **Not proven:** Actual payment/fraud service execution, Spec 09 durable financial readiness and reversal effects, crash-safe replay/idempotency, physical cash dispensing or production security. No new CI result verified for this slice yet.

## CI #480 — orchestrated TCP scenario and Mermaid workflow (2026-11-15)

- [CI #480](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43712973223) **SUCCESS** at exact SHA `f1afb237ebf4b120ae1285871d94445c6e92aaa9`.
- **All three jobs passed:** Build, Test & Coverage; Frontend Build & Tests; Terraform Format & Validate.
- **TC-08-009-O:** `HeadlessAtmScenarioRunnerTest.tc08009OrchestratesApprovedSyntheticWithdrawalFailureAndCorrelatedReversal` exercises a single synthetic withdrawal `0200/0210`, fixture-gated dispense failure and correlated reversal `0420/0430` over actual loopback TCP protocol stubs.
- **TC-08-003-O:** `HeadlessAtmScenarioRunnerTest.tc08003DeclinedWithdrawalNeverTriggersReversalOrDispense` confirms a declined response does not trigger dispense or reversal.
- **TC-08-004-O:** `HeadlessAtmScenarioRunnerTest.tc08004UnverifiedReadinessBlocksDispenseAndReversal` confirms a protocol approval without separate trusted financial readiness cannot dispense or reverse.
- **Assessor-facing diagram:** `docs/specs/08-headless-atm-simulator.md` now contains a GitHub-renderable Mermaid flowchart under `Synthetic ATM withdrawal and conditional reversal flow` documenting both loopback TCP exchanges and all safety decision branches.
- **Exclusions:** The peer servers are protocol stubs, not an integrated Spec 06/09 service. No durable balance effects, reversal completion, crash recovery, live payment authorization, physical dispense or production transport security. TC-07-007 remains OPEN / PARTIAL by approved deferral.

## Process-local replay and duplicate guard — CI pending

- `InMemoryAtmScenarioReplayGuard` is an explicit wrapper around `HeadlessAtmScenarioRunner`, implementing same-JVM identity reservation, exact-input cached result replay, conflicting-input rejection and fail-closed unresolved state on runtime failure.
- `InMemoryAtmScenarioReplayGuardTest` adds four executable cases for exact replay, conflicting identity, failure without automatic retry, and concurrent identical requests within one process. The runner is mocked; these are **not** live TCP or persistence tests.
- **Exclusions:** This guard is not yet composed by an independent application/CLI entrypoint. State is not durable or distributed. A process restart loses replay state, so **do not** claim cross-restart idempotency, exactly-once dispensing/reversal or safe automatic retries. A durable Spec 09 state machine remains necessary.
- CI status: new tests pending exact-head run.


## CI #485 — process-local duplicate and replay guard (2026-11-15)

- [CI #485](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43714037331) **SUCCESS** at exact SHA `52410333688d13f9f3589c93a170e3992900092f`.
- **All reported jobs passed:** Build, Test & Coverage; Terraform Format & Validate; Frontend Build & Tests.
- **TC-08-006-R:** `InMemoryAtmScenarioReplayGuardTest.tc08006ExactReplayReturnsStoredOutcomeWithoutSecondSideEffect` — identical same-process replay returns cached result without another runner invocation.
- **TC-08-006-C:** `tc08006ConflictingIdentityCannotExecuteAnotherScenario` — same terminal/RRN/STAN with conflicting input returns `CONFLICT`.
- **TC-08-006-U:** `tc08006UnexpectedFailureRemainsUnresolvedWithoutAutomaticRetry` — unexpected failure leaves an `UNRESOLVED` reservation rather than re-executing uncertain effects.
- **TC-08-006-P:** `tc08006ConcurrentIdenticalRequestsExecuteOnlyOnceInSingleProcess` — eight concurrent identical submissions result in one execution and seven replays.
- **Exclusions:** The runner in these tests is mocked and the guard's state exists only within one JVM. No cross-process/restart persistence, distributed coordination, durable financial posting or financial reversal effect is covered. An application entrypoint integration is still outstanding. TC-07-007 remains OPEN/PARTIAL under the approved cross-service deferral.

## Transport faults and in-memory restart limitation — CI pending

- `AtmSimulatorTransportResilienceTest` adds actual loopback socket disconnect, unsupported response MTI and truncated reversal response checks. Expected safety outcome: UNKNOWN, never authorization or reversal success.
- `InMemoryAtmScenarioReplayGuardTest.tc08006NewGuardInstanceDoesNotRetainReplayStateAcrossRestart` intentionally demonstrates that a new guard instance forgets previous identities and can re-execute an identical scenario. This is a **limitation test**, not an assertion of successful restart deduplication.
- **Not covered:** durable state across process failure, multi-instance coordination, reconciliation, true issuer/payment processing, payment posting or financial reversal. TC-07-007 remains OPEN/PARTIAL under the approved live Spec 06 integration deferral.
- Exact-head CI run and SHA must be recorded only after success.


## CI #490 — network resilience and restart limitation (2026-11-15)

- [CI #490](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43715200507) **SUCCESS** at exact SHA `90e4405cce40d251143feb21b1ce53c7475e05fc`.
- **All reported jobs passed:** Build, Test & Coverage; Frontend Build & Tests; Terraform Format & Validate.
- **TC-08-006-D:** `AtmSimulatorTransportResilienceTest.tc08006WithdrawalDisconnectedAfterRequestIsUnknown` — disconnected `0200` exchange yields UNKNOWN.
- **TC-08-006-M:** `AtmSimulatorTransportResilienceTest.tc08006MalformedWithdrawalResponseIsUnknown` — malformed/unsupported response MTI yields UNKNOWN.
- **TC-08-006-V:** `AtmSimulatorTransportResilienceTest.tc08006ReversalTruncatedFrameAndDisconnectStayUnknown` — incomplete `0430` yields UNKNOWN.
- **TC-08-006-S:** `InMemoryAtmScenarioReplayGuardTest.tc08006NewGuardInstanceDoesNotRetainReplayStateAcrossRestart` — confirms state loss between guard instances; **documents an unsafe restart limitation**, not successful durable deduplication.
- **Limits:** Socket peers are synthetic protocol test servers; no production listener, Spec 09 lifecycle, durable replay, reconciliation, cross-instance idempotency or physical cash dispensing was verified. TC-07-007 remains OPEN/PARTIAL by approved deferral.

## Runnable synthetic CLI and replay composition — CI pending

- `HeadlessAtmSimulatorCli` adds a standalone Java `main` entrypoint to the existing `transaction-service` codebase. It parses explicit synthetic-only inputs, creates the bounded loopback TCP clients, wraps the scenario runner with the in-memory replay guard and supports 1–8 identical submissions.
- `HeadlessAtmSimulatorCliTest` contains three executable tests for one `0200/0210` plus one `0420/0430` exchange across three replay submissions, no reversal without independent readiness, and rejection of invalid arguments without logging untrusted inputs.
- **Not yet verified by CI:** CLI tests and latest composition changes. Running real service dependencies, durable identity/replay, safe multi-process restart, production secure transport and actual monetary reversal remain excluded. The loopback servers used in tests are protocol stubs.


## CI #495 — runnable CLI and replay composition (2026-11-15)

- [CI #495](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43716515137) **SUCCESS** at exact SHA `3b737f5aec7f4a28d1bd3c213f889574b67f4bff`.
- **All reported jobs passed:** Build, Test & Coverage; Terraform Format & Validate; Frontend Build & Tests.
- **TC-08-009-CLI:** `HeadlessAtmSimulatorCliTest.tc08009CliRunsSyntheticWithdrawalThenReversalWithGuardedExactReplay` verifies the runnable Java CLI composes the replay guard with actual loopback TCP protocol-stub withdrawal `0200/0210` and reversal `0420/0430` exchanges, with three identical submissions but one set of network exchanges.
- **TC-08-004-CLI:** `tc08004CliWithoutTrustedReadinessMustNotSendReversal` verifies that `0210/00` without a separate trusted readiness fixture blocks simulated dispensing and reversal.
- **TC-08-007-CLI:** `tc08007CliRejectsInvalidArgumentsWithoutEchoingValues` verifies invalid CLI inputs do not echo untrusted strings.
- **Limits:** The CLI and guard remain process-local; no real Spec 06/09 service, durable state, restart replay protection, production/TLS listeners, financial posting or physical dispensing is verified. TC-07-007 remains OPEN/PARTIAL by the approved deferral. This evidence-only documentation update requires a subsequent CI check.

## Spec 08 closure reconciliation — 2026-11-15

- **Latest verified code snapshot:** [CI #495](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43716515137) **SUCCESS**, SHA `3b737f5aec7f4a28d1bd3c213f889574b67f4bff`, including CLI and process-local replay test coverage. Later evidence and closure documents are additional commits requiring current-head CI verification; historical CI success is not evidence for those commits.
- **Closure outcome:** **OPEN / PARTIAL.** See the requirements matrix in `docs/specs/08-headless-atm-simulator.md` and consolidated test catalogue status in `08-headless-atm-simulator-test-cases.md`.
- **Remaining independently addressable:** ATM-08-008 redacted, structured per-scenario event/timing telemetry with log privacy testing; stronger scenario catalogue coverage (ATM-08-009).
- **External integration gates:** real Spec 06 service authentication and durable replay (TC-07-007 approved deferral), actual payment-integration listener, Spec 09 authoritative financial-readiness, durable lifecycle/reversal, and crash-safe recovery. The process-local guard's restart limitation is demonstrated by a test and remains an open risk, not a completed recovery feature.
- **No merge approval:** This closure review does not mark Spec 08 PASS and does not authorize merging PR #5. All remaining exclusions must be explicitly accepted before a narrowed protocol-only merge can be considered.

## ATM-08-008 — Structured operational telemetry implementation (CI pending)

- `AtmScenarioTelemetry` emits an allowlisted fixed-schema synthetic ATM event (`atm.synthetic.scenario.completed`) with **opaque salted correlation**, replay status, withdrawal response status, dispense decision, reversal response classification and elapsed duration in milliseconds. No raw transaction or identity data is serialized.
- `InMemoryAtmScenarioReplayGuard` now records one event per first execution, exact replay, conflict and unresolved outcome. Default sink writes the fixed-schema JSON through the existing SLF4J logging infrastructure; no exception objects or unchecked request fields are provided to the logger.
- Four `AtmScenarioTelemetryTest` methods verify structured timing fields, deliberate sensitive-marker exclusions, per-submission replay/conflict instrumentation, error-path sanitization, sink failure isolation and allowlist validation.
- **No exact-head CI PASS yet.** Restrictions: in-memory correlation salt is reset on restart; no durable audit storage, multi-instance correlation, log-retention/access-control checks, observability alerting or running Spec 06/09 service integration is demonstrated. The approved TC-07-007 deferral remains OPEN/PARTIAL.


## CI #506 — ATM-08-008 structured telemetry verification (2026-11-15)

- [CI #506](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43718193879) **SUCCESS** at exact SHA `79c2c7efaac607e8c515c4b1368fe4309a0af341`.
- **All reported jobs completed successfully:** Build, Test & Coverage; Terraform Format & Validate; Frontend Build & Tests.
- **TC-08-008-S:** `AtmScenarioTelemetryTest.tc08008EmitsStructuredOutcomeAndTimingWithoutRawTransactionData` — allowlisted JSON outcome fields, process-salted opaque correlation and nonnegative duration; no raw transaction values serialized.
- **TC-08-008-R:** `AtmScenarioTelemetryTest.tc08008GuardReportsExecutedReplayAndConflictWithoutSecondExecution` — one event per submitted execution, replay and conflict; one runner invocation.
- **TC-08-008-E:** `AtmScenarioTelemetryTest.tc08008ErrorAndFailedTelemetrySinkDoNotLeakOrRepeatSideEffects` — error paths sanitize underlying exception text; telemetry sink failures cannot cause repeated execution.
- **TC-08-008-V:** `AtmScenarioTelemetryTest.tc08008RejectsUnallowlistedFieldsAndInvalidTiming` — invalid event names and negative durations rejected.
- **Acceptance boundary:** ATM-08-008 is **CI-VERIFIED for application-level synthetic telemetry** at the SHA above. It is **not** a durable financial audit log, does not verify log retention/access governance, independent sink-failure alerting or live Spec 06/09 processing. TC-07-007 remains OPEN/PARTIAL. This documentation-only commit is later than the verified SHA, so exact-head CI will need checking separately.

## ATM-08-009 seeded scenario matrix — CI pending

- `AtmSyntheticScenarioCatalog` produces reproducible, bounded, synthetic-only fixtures for approved dispense success, approved dispense failure/reversal, explicit decline, approved but unconfirmed financial readiness, and unknown withdrawal outcome due to peer disconnect.
- `AtmSyntheticScenarioCatalogTest` checks identical seed/case produces equal fixtures and framed `0200` bytes, rejects invalid seeds, and executes every catalogue case with actual IPv4 loopback protocol stub servers and expected dispense/reversal assertions.
- **No CI PASS asserted yet** for these new tests. No production transaction sequence, financial ledger, external Spec 06/09 listener, bank account mapping, durable replay or multi-process demo acceptance is implied.


## CI #512 — deterministic synthetic ATM scenario matrix (2026-11-15)

- [CI #512](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43719138454) **SUCCESS**, exact SHA `51a9409f8ed902d1f2f4c53c4ade3b28011ce6fd`.
- **All reported jobs passed:** Build, Test & Coverage; Frontend Build & Tests; Terraform Format & Validate.
- **TC-08-009-SEED:** `AtmSyntheticScenarioCatalogTest.tc08009SameSeedAndCaseProduceIdenticalFixturesAndIsoBytes` — seed/case deterministic fixtures and byte-for-byte identical `0200`.
- **TC-08-009-SEED-N:** `AtmSyntheticScenarioCatalogTest.tc08009RejectsSeedOutOfRange` — invalid seed and missing case rejected.
- **TC-08-009-MATRIX:** `AtmSyntheticScenarioCatalogTest.tc08009EverySeededOutcomeRunsAgainstRealLoopbackProtocolStubs` — five cases cover approved/success, approved/dispense failure + reversal, decline, unconfirmed financial readiness and disconnected/unknown response.
- **Scope:** ATM-08-009 seed-based fixture/test matrix **CI VERIFIED** at this SHA. ATM-08-008 application-level telemetry remains verified by CI #506 and the broader CI #512. Both are synthetic-only. These tests do not exercise a deployed payment listener or persistent account balances, financial reversal and restart recovery.
- **Closure:** Spec 08 remains **OPEN/PARTIAL**; see its requirement matrix. TC-07-007 remains OPEN/PARTIAL with explicit deferral. This is documentation-only evidence added after the tested SHA, not proof of subsequent commits.


## CI #517 — selective Java-only workflow and seed-boundary coverage (2026-11-15)

- [CI #517](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43722983241) **SUCCESS** at exact source SHA `a414ed343167eb3d1f71556015654970837bbe67` (push on `spec/08-headless-atm-simulator`; run shown in repository Actions UI).
- **Observed execution:** `Detect changed areas` passed (7 seconds); `Build, Test & Coverage` passed (6m 44s); `Frontend Build & Tests` **SKIPPED** (0 seconds); `Terraform Format & Validate` **SKIPPED** (0 seconds). Overall elapsed 6m 56s. Selective job execution behaved as intended for a Java test-only commit.
- **TC-08-009-BOUNDARY:** `AtmSyntheticScenarioCatalogTest.tc08009BoundarySeedsMaintainValidDistinctWireCorrelation` verifies seed 0 and 999999 produce valid distinct synthetic RRN/STAN identities, DE49=`710` and reproducible seed-0 wire bytes.
- **Earlier broader evidence:** [CI #512](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43719138454) passed all three build jobs for the five-case seeded matrix; [CI #506](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43718193879) passed telemetry-related tests. CI #517 does not re-run frontend or Terraform, and must not be described as a three-job full verification.
- **Spec 08 review:** eligible for owner review **only as a synthetic-only protocol demonstration**; full completion remains OPEN/PARTIAL pending actual running Spec 06/09 integration, durable financial posting/reversal, process-restart reconciliation, and production audit/logging controls.
- **Evidence discipline:** CI #517 verifies its exact source SHA; this evidence entry and subsequent documentation-only commits are not themselves Java CI verifications. PR #5 remains open and must not be merged without explicit owner approval.
