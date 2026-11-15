# Spec 08 — Headless ATM Simulator Test Catalogue

**Status:** Implementation slice 1 committed on `spec/08-headless-atm-simulator`; CI verification pending. Stable identifiers are linked to original ATM-08 requirements.

| Test ID | Requirement | Executable test | Expected behavior | Current status |
| --- | --- | --- | --- | --- |
| TC-08-001 | ATM-08-01, ATM-08-07, ATM-08-09 | `AtmSimulationRequestFactoryTest.tc08001GeneratesDeterministicFramed0200WithExactProtocolFields` | Exact deterministic framed `0200` over the merged Spec 07 codec; repeat generates identical wire bytes | CI PENDING |
| TC-08-001-N | ATM-08-01, ATM-08-07 | `AtmSimulationRequestFactoryTest.tc08001RejectedInvalidFixturesNeverGenerateWireMessages` | Reject invalid terminal, RRN, STAN, amount and missing clock | CI PENDING |
| TC-08-002 | ATM-08-02 | `HeadlessAtmTcpClientTest.tc08002SendsRealFramed0200AndValidatesCorrelated0210` | Real loopback TCP exchange; 0200 request, correlated 0210 decline | CI PENDING |
| TC-08-002-A | ATM-08-02 / ATM-08-03 | `HeadlessAtmTcpClientTest.tc08002ApprovalRemainsUnverifiedFinancialOutcome` | Correlated 0210 code 00 is explicitly **RESPONSE_APPROVED_UNVERIFIED**, not completed withdrawal or cash dispense | CI PENDING |
| TC-08-002-N | ATM-08-02 | `HeadlessAtmTcpClientTest.tc08002RejectsUnboundedOrInvalidNetworkConfiguration` | Reject unbounded timeouts or invalid port | CI PENDING |
| TC-08-003 | ATM-08-03 | `HeadlessAtmTcpClientTest.tc08003UncorrelatedApprovalCannotAuthorizeDispensing` | Mismatched response correlation yields UNKNOWN | CI PENDING |
| TC-08-003-T | ATM-08-03, ATM-08-06 | `HeadlessAtmTcpClientTest.tc08003TimeoutOrDisconnectedSessionCannotBecomeApproval` | Network timeout yields UNKNOWN | CI PENDING |

## Requirement coverage and deferred work

- **PARTIAL:** ATM-08-01/02/03/07/09. Factory and network client implemented as reusable code within `transaction-service`, not as a separately runnable simulator. A real loopback socket test server is **a synthetic protocol stub**, not the running integration/payment service.
- **NOT STARTED:** ATM-08-04 simulated dispense success/failure; ATM-08-05 correlated reversal; ATM-08-06 duplicate/replay, malformed, reconnection and process restart beyond read-timeout test; ATM-08-08 redacted structured operational telemetry.
- **No full integration claim:** TC-07-007 remains OPEN / PARTIAL with owner-approved live Spec 06 integration deferral. Spec 09 owns durable withdrawal lifecycle, financial posting and reversal effects. These must not be implied by an HTTP authorization result or a received 0210.
- **Verification gate:** Replace CI PENDING with exact passing run, SHA and scope in `08-headless-atm-simulator-test-evidence.md` only after successful CI. Do not merge without explicit user approval.

## TC-08-005 — Reversal format-only slice (CI pending)

- `AtmSimulationReversalFactoryTest.tc08005CorrelatedReversalAdviceUsesTrustedDe90Fixture`: deterministic `0420` with DE90 built from original `0200` identity and **explicit trusted** synthetic institution identifiers; secondary bitmap and framed round-trip validated.
- `AtmSimulationReversalFactoryTest.tc08005Correlated0430IsOnlyProtocolAcknowledgement`: validates `0430` message format and DE3/4/7/11/37/41/49/90 correlation; deliberately **does not** imply durable reversal success even when DE39 is `00`.
- `AtmSimulationReversalFactoryTest.tc08005RejectsMissingTrustedInstitutionIdentityAndNonFinancialOriginal`: rejects malformed/missing institution fixtures and non-`0200` original.
- **Scope:** Partial ATM-08-05 format capability only. No dispense failure handler, actual `0420` network exchange, reversal state transition, persistence or Spec 09 verification. Await exact-head CI.

## TC-08-003 / TC-08-004 / TC-08-007 — simulated dispense policy (CI pending)

| Case | Executable method | Acceptance and boundary |
| --- | --- | --- |
| TC-08-003-D | `AtmDispenseScenarioEngineTest.tc08003DeclineAndUnknownBlockDispenseRegardlessOfFixtures` | Declined or unknown authorization never triggers simulated dispensing, even if a positive readiness fixture is present. |
| TC-08-004-G | `AtmDispenseScenarioEngineTest.tc08004ApprovalWithoutTrustedFinancialReadinessMustNotDispense` | `0210/00` alone is insufficient; require separately confirmed readiness matching exact terminal/RRN/STAN/amount. Missing, unconfirmed or mismatched readiness is blocked. |
| TC-08-004-SF | `AtmDispenseScenarioEngineTest.tc08004DeterministicSuccessAndFailureRequireTrustedExactMatch` | Given *explicit synthetic* readiness fixture, deterministic success/failure outcomes are selected. **No physical dispense or financial posting occurs.** |
| TC-08-007-V | `AtmDispenseScenarioEngineTest.tc08007RejectsMalformedReadinessFixtures` | Reject malformed synthetic trusted context. |

**Scope:** Policy-only simulated dispense outcomes: `AtmDispenseScenarioEngine` is not wired to a live Spec 09 financial lifecycle or ATM device. Trusted readiness is a **caller-supplied synthetic fixture**, not proof of durable financial authorization. A dispense failure does **not yet automatically send `0420`**; network reversal and recovery remain open. CI verification pending.

## TC-08-005 — Real loopback reversal exchange (CI pending)

| Case | Executable test | Expected result |
| --- | --- | --- |
| TC-08-005-T | `AtmDispenseFailureReversalClientTest.tc08005DispenseFailureTransmitsCorrelated0420AndAccepts0430ProtocolAck` | Failed synthetic dispense sends framed `0420` over loopback TCP and receives fully correlated `0430/00`; classify **ACKNOWLEDGED_UNVERIFIED**, not durable reversal. |
| TC-08-005-R | `AtmDispenseFailureReversalClientTest.tc08005ReversalRejectionCannotBeReportedAsSuccess` | Correlated `0430/94` is REJECTED. |
| TC-08-005-C | `AtmDispenseFailureReversalClientTest.tc08005Mismatched0430CannotConfirmReversal` | Mismatched STAN in `0430/00` is UNKNOWN, never confirmed. |
| TC-08-005-U | `AtmDispenseFailureReversalClientTest.tc08005TimeoutIsUnknownNotDurableReversalSuccess` | Timed-out response is UNKNOWN. |
| TC-08-003-R | `AtmDispenseFailureReversalClientTest.tc08003BlockedOrSuccessfulDispenseMustNotTransmitReversal` | No reversal transport call unless outcome is SIMULATED_DISPENSE_FAILURE. |

**Verification:** CI pending for this new slice; previous CI #469 verified the earlier decision-policy slice only. This TCP peer is a protocol stub, not a Spec 09 payment state service. The caller still supplies the dispense outcome and trusted institution fixture. No durable financial effect, retry/reconciliation, or running Spec 06 integration is verified.

## Orchestrated synthetic ATM scenario — CI pending

| Test case | Executable method | Assertion |
| --- | --- | --- |
| TC-08-009-O | `HeadlessAtmScenarioRunnerTest.tc08009OrchestratesApprovedSyntheticWithdrawalFailureAndCorrelatedReversal` | A real loopback `0200/0210` exchange, explicitly trusted synthetic financial-readiness fixture and simulated dispense failure produce one framed `0420/0430` exchange. Correlated `0430/00` is `ACKNOWLEDGED_UNVERIFIED`, never proof of durable reversal. |
| TC-08-003-O | `HeadlessAtmScenarioRunnerTest.tc08003DeclinedWithdrawalNeverTriggersReversalOrDispense` | Declined `0210` blocks dispense, and no reversal is required. |
| TC-08-004-O | `HeadlessAtmScenarioRunnerTest.tc08004UnverifiedReadinessBlocksDispenseAndReversal` | `0210/00` without separately trusted financial readiness cannot trigger simulated dispense or reversal. |

**Implementation:** `HeadlessAtmScenarioRunner` orchestrates the existing bounded loopback TCP clients and dispense decision policy, without automatic retry, event logging, persistence or live payment-service integrations. All new tests use synthetic protocol servers, not Spec 06/09 services. **Status: CI PENDING**; TC-07-007 remains OPEN/PARTIAL with approved cross-service deferral.

## TC-08-006 — In-process replay and duplicate-request guard (CI pending)

| Case | Executable test | Expected result |
| --- | --- | --- |
| TC-08-006-R | `InMemoryAtmScenarioReplayGuardTest.tc08006ExactReplayReturnsStoredOutcomeWithoutSecondSideEffect` | Repeating the exact scenario returns stored result with `REPLAYED`; the runner is invoked once. |
| TC-08-006-C | `InMemoryAtmScenarioReplayGuardTest.tc08006ConflictingIdentityCannotExecuteAnotherScenario` | Reusing terminal/RRN/STAN with a changed amount or dispense fixture returns `CONFLICT`, with no second runner call. |
| TC-08-006-U | `InMemoryAtmScenarioReplayGuardTest.tc08006UnexpectedFailureRemainsUnresolvedWithoutAutomaticRetry` | An unexpected failure after reservation produces `UNRESOLVED`; an exact replay does not re-execute potentially completed external effects. |
| TC-08-006-P | `InMemoryAtmScenarioReplayGuardTest.tc08006ConcurrentIdenticalRequestsExecuteOnlyOnceInSingleProcess` | Eight concurrent identical submissions execute the single runner once; seven return a stored replay. |

**Implementation:** `InMemoryAtmScenarioReplayGuard` reserves terminal/RRN/STAN identity before invoking the already implemented single-attempt `HeadlessAtmScenarioRunner`; the same identity with different input is rejected. **It is an optional wrapper, not yet wired into a runnable scenario entrypoint.** Its synchronized map guards one JVM only, does not survive restart and offers no multi-instance guarantee, durable ledger or recovery of `UNRESOLVED` attempts. Cross-service durable replay and duplicate financial-effect prevention remain Spec 09 responsibilities. Tests are committed but exact-head CI is pending.

## TC-08-006 — Network fault and restart limitation verification (CI pending)

| Case | Executable method | Acceptance / interpretation |
| --- | --- | --- |
| TC-08-006-D | `AtmSimulatorTransportResilienceTest.tc08006WithdrawalDisconnectedAfterRequestIsUnknown` | TCP peer disconnecting after reading `0200` returns UNKNOWN, never implicit approval or dispense. |
| TC-08-006-M | `AtmSimulatorTransportResilienceTest.tc08006MalformedWithdrawalResponseIsUnknown` | Unsupported MTI in response yields UNKNOWN. |
| TC-08-006-V | `AtmSimulatorTransportResilienceTest.tc08006ReversalTruncatedFrameAndDisconnectStayUnknown` | Truncated `0430` on disconnect yields UNKNOWN, never reversal success. |
| TC-08-006-S | `InMemoryAtmScenarioReplayGuardTest.tc08006NewGuardInstanceDoesNotRetainReplayStateAcrossRestart` | Demonstrates a **known limitation**: an in-memory guard loses state on restart and can execute the same identity again. This is **not** evidence of safe restart recovery or durable idempotency. |

These tests use actual IPv4 loopback TCP protocol stubs for network faults and mocked scenario-runner instances for the restart demonstration. **CI pending.** Durable deduplication, restart reconciliation, recovery and exactly-once business effects are still unimplemented and remain integration dependencies for Spec 09. No automatic retries have been added.

## TC-08-009 / TC-08-004 / TC-08-007 — Runnable CLI entrypoint and guarded replay (CI pending)

| Test ID | Executable test | Expected result |
| --- | --- | --- |
| TC-08-009-CLI | `HeadlessAtmSimulatorCliTest.tc08009CliRunsSyntheticWithdrawalThenReversalWithGuardedExactReplay` | A loopback `0200/0210` and conditional `0420/0430` exchange occurs **once** across three identical submissions; CLI reports `EXECUTED`, `REPLAYED`, `REPLAYED`. |
| TC-08-004-CLI | `HeadlessAtmSimulatorCliTest.tc08004CliWithoutTrustedReadinessMustNotSendReversal` | A protocol-level approval with `--unconfirmed` readiness blocks simulated dispense and does not contact the reversal endpoint. |
| TC-08-007-CLI | `HeadlessAtmSimulatorCliTest.tc08007CliRejectsInvalidArgumentsWithoutEchoingValues` | Invalid arguments are rejected without echoing untrusted input or synthetic identifiers. |

**Scope and risks:** `HeadlessAtmSimulatorCli` is a Java `main` entrypoint within `transaction-service` and explicitly composes `HeadlessAtmScenarioRunner` with `InMemoryAtmScenarioReplayGuard`. No network listener or stub is embedded; loopback `0200/0210` and `0420/0430` peers must run separately. `--trusted-synthetic-ready` deliberately provides test-only readiness, not a trusted Spec 09 integration. In-process replay is not durable across restarts or replicas. This is not a complete ATM/payment integration. CI PENDING.
