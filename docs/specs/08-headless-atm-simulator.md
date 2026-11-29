# Task 08: Headless ATM Simulator

## Status
- Design baseline recorded 2026-11-13. **Current status: PARTIAL / OPEN, synthetic protocol demonstration.** CI #512 verified the seeded scenario matrix at SHA `51a9409f8ed902d1f2f4c53c4ade3b28011ce6fd`. CI #517 independently passed at SHA `a414ed343167eb3d1f71556015654970837bbe67` (Java tests and selective CI: change detection/Java passed; frontend/Terraform skipped). Later documentation-only commits require evidence of their own workflow outcome and cannot be represented as code-test passes. See the separate test catalogue and evidence register.
- Runnable Java CLI `HeadlessAtmSimulatorCli` and reusable components live in `transaction-service` under `com.fraudengine.transaction.iso8583`. A separately packaged simulator service and actual payment integration listener are **not implemented**.
- Builds on merged Spec 07 demonstration ISO 8583 codec/framing (PR #4); Spec 09 remains the owner of payment posting, durable withdrawal lifecycle and reversal effects.
- **Cross-spec dependency:** TC-07-007 remains OPEN / PARTIAL with explicit owner-approved deferral of running Spec 06 integration. Revisit before integrated ATM/payment demo acceptance.

## Closure review — 2026-11-15

**Decision: OPEN / PARTIAL — do not merge solely on historical green CI.** The current branch implements a synthetic protocol-only ATM CLI and loopback socket tests; it does not implement a payment switch or a durable financial lifecycle. CI #512 succeeded at `51a9409f8ed902d1f2f4c53c4ade3b28011ce6fd`, including the telemetry and seeded scenario catalogue. Later documentation commits require their own exact-head CI result.

| Requirement | Assessment | Implementation and remaining boundary |
| --- | --- | --- |
| ATM-08-01 | VERIFIED (synthetic profile) | `AtmSimulationRequestFactory` deterministic framed `0200`; Spec 07 codec. |
| ATM-08-02 | PARTIAL | Real loopback TCP `0200/0210` with stub listener; no actual payment integration listener. |
| ATM-08-03 | VERIFIED (synthetic decision scope) | Decline/UNKNOWN and absent trusted readiness block simulated dispensing. |
| ATM-08-04 | PARTIAL | Deterministic dispense success/failure under caller-provided trusted synthetic fixture; no authoritative Spec 09 readiness or completed withdrawal. |
| ATM-08-05 | PARTIAL | `0420/0430` DE90 construction and loopback response classification; no durable financial reversal/reconciliation. |
| ATM-08-06 | PARTIAL | Same-JVM exact replay, conflict, concurrency, TCP disconnect, malformed message and timeout tests; restart test **demonstrates unsafe state loss**. No durable recovery, distributed deduplication or supported auto-retry. |
| ATM-08-07 | PARTIAL | Synthetic terminal and trusted institution inputs validated; live trusted account/customer registry and Spec 06 integration not verified. |
| ATM-08-08 | VERIFIED — synthetic telemetry scope (CI #506/#512) | `AtmScenarioTelemetry` emits fixed-schema redacted JSON with process-salted opaque correlation and elapsed duration on first execution, replay, conflict and unresolved outcomes. Four tests passed under CI #506 and were included in successful CI #512. No durable audit/retention or telemetry-failure alerting. |
| ATM-08-09 | VERIFIED — seeded test-fixture scope (CI #512) | `AtmSyntheticScenarioCatalog` supplies bounded seeded fixtures and five outcome cases; three test methods cover reproducible wire bytes, invalid seeds and loopback protocol scenario matrix. CLI still accepts explicit fixtures rather than a seed flag. |

**Remaining independent work:** the synthetic telemetry and seeded scenario matrix have passed CI. Review the runnable demonstration's usability, validate the closure gate's privacy/audit evidence scope, and reconcile any operational limitations before a proposed narrowed acceptance. Full log-retention/access-control policies and independent sink-failure alerting remain operational/deployment work. **Integration-owned work:** actual running payment/fraud listener, Spec 09 durable financial readiness/reversal/recovery and cross-restart idempotency; TC-07-007 running Spec 06 integration remains OPEN/PARTIAL with approved deferral.

**Merge gate:** This review is not approval to merge. Any acceptance with explicit deferred requirements must identify the owner, risk and target cross-spec gate; the user must separately approve PR #5 merge.

## Final scoped acceptance review — 2026-11-15

**Recommendation: eligible for owner review as a synthetic-only protocol demonstration; full Spec 08 remains OPEN/PARTIAL.** CI #517 ([run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43722983241)) passed for exact code SHA `a414ed343167eb3d1f71556015654970837bbe67`, including the added seed-boundary test. Its `Detect changed areas` and `Build, Test & Coverage` jobs passed; frontend and Terraform were intentionally skipped. Earlier full CI #512 verifies the five-scenario matrix, and #506 verifies telemetry tests.

**Scoped synthetic acceptance results (not claims of actual money movement):**
- **PASS / synthetic-only:** deterministic framed `0200`; loopback `0200/0210` response parsing; decline/unknown block; explicit synthetic-readiness gating; simulated dispense success/failure; conditional correlated `0420/0430` protocol exchange; identity validation; same-process duplicate replay/conflict protection; allowlisted JSON telemetry; seeded fixture matrix and seed-boundary validity.
- **LIMITED:** reversal code `0430/00` is only `ACKNOWLEDGED_UNVERIFIED`; no proof of financial reversal. Same-JVM replay guard is volatile; the test demonstrating state loss across restart is **not** a durable recovery PASS. CLI uses explicit arguments; seeded catalogue is exercised by tests but is not a CLI seed option.
- **OPEN / external integration:** ATM-08-02 running payment integration listener; ATM-08-04 authoritative, persisted financial readiness; ATM-08-05 durable reversal/settlement effects and reconciliation; ATM-08-06 crash-safe and distributed idempotency/recovery; ATM-08-07 trusted account/customer/terminal-country mapping; end-to-end running fraud/payment services and persisted DE90 lifecycle correlation. Spec 09 owns financial processing/recovery; Spec 06 running-service integration remains deferred under **TC-07-007 (OPEN/PARTIAL)**.
- **OPEN / operational maturation:** durable/auditable log retention, access governance, independent telemetry-sink-failure alerting, production transport and environment. Existing telemetry tests verify the allowlisted event component, **not** all MDC, infrastructure-side or third-party logging paths.

**Review-only decision:** Do not mark full Spec 08 COMPLETE and do not merge PR #5 without explicit owner approval of the narrowed protocol-only scope and its accepted integration deferrals. This record is an acceptance review, not a claim of integrated financial correctness.

## Scope and requirements
- **ATM-08-01** Build deterministic synthetic ATM withdrawal requests using exact ISO 8583:1987 project profile, including TCP length prefix, binary bitmap, supported fields and explicit terminal configuration.
- **ATM-08-02** Submit real framed `0200` requests to the payment integration listener and parse `0210` responses; do not substitute a JSON-only path.
- **ATM-08-03** Never simulate dispensing after decline, timeout or unknown authorization outcome.
- **ATM-08-04** On approved response, simulate either successful dispensing or a defined dispense failure. The simulator is not a physical cash device.
- **ATM-08-05** On dispense failure, initiate correlated `0420` reversal advice; parse `0430` and distinguish confirmed reversal from unresolved/failed reversal.
- **ATM-08-06** Exercise retransmissions, duplicates, malformed messages, delayed responses, disconnected TCP sessions and restart scenarios.
- **ATM-08-07** Use only synthetic identities; trusted fixture maps terminal to authorized synthetic account/customer, terminal country and institution identifiers. Never invent values from missing ISO fields.
- **ATM-08-08** Record message correlation, business outcomes and timing with redacted structured logs; never log raw messages.
- **ATM-08-09** Support deterministic seeds/scenarios and assertions for reproducible demos.

## Acceptance criteria
- [ ] Approved withdrawal -> simulated dispense success -> complete.
- [ ] Fraud decline -> no dispense.
- [ ] Approved withdrawal -> dispense failure -> correlated reversal request -> confirmed or unresolved outcome.
- [ ] Repeated identical request replays the appropriate response without duplicate financial effect.
- [ ] Unknown authorization outcome never causes dispensing.
- [ ] Reversal request references the original transaction through DE90 and persisted correlation.
- [ ] Malformed or unsupported messages are handled without service crash.
- [ ] Automated integration tests exercise real payment/fraud processing.
- [ ] Clear simulation-only labeling in docs and demo.

## Out of scope
Real ATM devices, proprietary device protocols, PIN processing, cardholder data, production switch connectivity and physical cash movement.

## Implementation slice 1 — synthetic request and TCP transport

- Deterministic `Scenario` produces the same framed ISO `0200` request for the same explicit synthetic terminal, RRN, STAN, positive amount and UTC clock. Currency is fixed to synthetic ZAR (`710`); no PAN, PIN or account identity appears on the wire.
- `HeadlessAtmTcpClient` submits actual length-prefixed frames on IPv4 loopback only with bounded connection and read timeouts, decodes `0210`, and checks DE3/4/11/37/41/49 correlation. Any missing, malformed, mismatched or timed-out response is classified `UNKNOWN`.
- A correlated `0210` with DE39=`00` yields `RESPONSE_APPROVED_UNVERIFIED`, **not** a completed withdrawal or dispense permission. More lifecycle checks are required before any simulated dispense behavior can be implemented.
- Loopback integration tests use a **protocol stub**, not a live payment integration listener. Current tests do not prove payment/fraud processing, durability or reversal.
- Tracked tests: `docs/specs/08-headless-atm-simulator-test-cases.md`; evidence: `docs/specs/08-headless-atm-simulator-test-evidence.md`. No accepted Spec 08 requirement is marked completed until exact-head CI evidence and the closure gate support it.

## Implementation slice 2 — reversal advice format, NOT financial reversal

- `AtmSimulationReversalFactory` constructs a deterministically correlated `0420` using the validated original `0200` and explicit trusted synthetic 11-digit institution identifiers. DE90 preserves the original MTI/STAN/transmission timestamp and both trusted institution identifiers.
- The current `0430` helper checks full protocol correlation but **never treats an acknowledgement as proof of balance restoration or completion**. The original Spec 08 requirement to send reversal on dispense failure, handle unknown outcomes and persist financial effects remains outstanding, with financial effects owned by Spec 09.
- Executable unit tests and exact CI acceptance are tracked in the Spec 08 test catalogue/evidence register.

## Implementation slice 3 — deterministic simulated dispense policy

- `AtmDispenseScenarioEngine` blocks dispense on DECLINED and UNKNOWN outcomes and also blocks a correlated `0210/00` unless **independent, explicitly trusted** financial-readiness context confirms the exact same synthetic terminal, RRN, STAN and amount. DE39 alone does not prove financial readiness.
- A confirmed synthetic readiness fixture permits selection of `SIMULATED_DISPENSE_SUCCESS` or `SIMULATED_DISPENSE_FAILURE` without moving money or cash. This is a testable scenario decision component, **not** a complete ATM client workflow or trusted Spec 09 lifecycle integration.
- Dispense-failure-triggered `0420` transmission, `0430` acknowledgement classification, retries/recovery, and live Spec 06/09 execution remain open. New test methods and outstanding scope are tracked in the catalogue; CI pending.

## Implementation slice 4 — simulated dispense failure to reversal TCP exchange

- `AtmDispenseFailureReversalClient` accepts a `SIMULATED_DISPENSE_FAILURE` outcome and an explicit trusted institution fixture, constructs `0420` using the validated original `0200`, sends it over bounded IPv4 loopback TCP, and checks a `0430` response.
- Correlated `0430/00` yields `ACKNOWLEDGED_UNVERIFIED`; rejection yields `REJECTED`; no reply, timeout, invalid MTI, or mismatched correlation yields `UNKNOWN`. A dispense outcome other than failure yields `NOT_REQUIRED`, with no reversal transmission.
- **Boundary:** `ACKNOWLEDGED_UNVERIFIED` is not proof of a durable financial reversal. This is a testable protocol exchange against a loopback stub, not an integrated ATM/payment lifecycle. Persistent reversal effects, deduplication, settlement and recovery remain Spec 09 responsibilities. Cross-service TC-07-007 remains deferred and OPEN.
- Five new test methods are registered in the test catalogue. Exact-head CI pending.

## Implementation slice 5 — single-attempt orchestrated synthetic ATM scenario


### Synthetic ATM withdrawal and conditional reversal flow

The following flowchart corresponds to `HeadlessAtmScenarioRunner` and its loopback TCP tests. The `0210` and `0430` responses come from **synthetic protocol stubs in the tests**, not a deployed payment switch or an integrated Spec 06/09 service.

```mermaid
flowchart TD
    A["Synthetic ATM scenario"] --> B["Withdrawal request (0200)"]
    B -->|"Loopback TCP — Spec 07 framing"| C["Withdrawal response (0210)"]
    C --> D{"Response correlated and approved?"}
    D -->|"Declined or unknown"| E["No dispensing; no reversal"]
    D -->|"Approved — protocol response only"| F{"Trusted financial readiness confirmed and correlated?"}
    F -->|"No, missing or mismatched"| G["No dispensing; no reversal"]
    F -->|"Yes — explicit synthetic fixture"| H{"Simulated dispense outcome"}
    H -->|"Success"| I["Simulated dispense success; no reversal"]
    H -->|"Failure"| J["Reversal advice (0420)"]
    J -->|"Loopback TCP — Spec 07 framing"| K["Reversal response (0430)"]
    K --> L{"Response correlated and code 00?"}
    L -->|"Yes"| M["ACKNOWLEDGED_UNVERIFIED — not a durable financial reversal"]
    L -->|"Explicit rejection"| N["REJECTED — reversal unresolved"]
    L -->|"Timeout, malformed or mismatched"| O["UNKNOWN — reversal unresolved"]
  classDef normal fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef success fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px
  classDef caution fill:#fff7ed,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  classDef failure fill:#fef2f2,stroke:#b91c1c,color:#7f1d1d,stroke-width:1.5px
  classDef context fill:#f1f5f9,stroke:#64748b,color:#334155,stroke-width:1.5px
  class A,B,C,J,K normal
  class D,F,H,L,M caution
  class I success
  class E,G,N,O failure
```

**Safety and responsibility boundaries:** A `0210/00` alone never authorizes dispensing: the scenario requires a separately supplied, matching trusted synthetic financial-readiness fixture. A `0430/00` confirms only a correlated protocol acknowledgement; it does not establish durable reversal, restoration of funds, or withdrawal completion. Financial lifecycle and reversal business effects belong to Spec 09. Live Spec 06 integration remains deferred under OPEN/PARTIAL TC-07-007.


- `HeadlessAtmScenarioRunner` combines `HeadlessAtmTcpClient`, `AtmDispenseScenarioEngine` and `AtmDispenseFailureReversalClient`. It first sends `0200` and validates `0210`, checks a separate trusted synthetic financial-readiness fixture, and sends `0420` only if deterministic simulated dispensing fails.
- Three test methods cover full loopback protocol-stub orchestration, decline/no-dispense/no-reversal and approved-but-unconfirmed/no-dispense/no-reversal. The `0430/00` result remains **ACKNOWLEDGED_UNVERIFIED**, not durable reversal completion.
- **Still missing:** a runnable independent simulator application, an actual integrated payment listener/Spec 06–09 workflow, persistent scenario/reversal state, crash-safe replay/retries, operational redacted telemetry, and robust malformed/disconnect/restart scenarios. This is an isolated synthetic protocol demonstration, not production payment processing. CI pending.

## Implementation slice 6 — process-local retransmission and duplicate guard

- `InMemoryAtmScenarioReplayGuard` wraps the single-attempt `HeadlessAtmScenarioRunner`. For the synthetic identity `(terminalId, RRN, STAN)`, it reserves the identity **before** any network call and stores one result. Exact-input retransmission returns the stored result without another simulated dispense or reversal; conflicting inputs using the same identity are rejected.
- The guard synchronizes its per-process map to serialize concurrent submissions. An unexpected exception leaves the identity `UNRESOLVED`, blocking a potentially unsafe retry rather than silently repeating side effects.
- **Critical limitation:** The wrapper is not yet wired into a runnable simulator entrypoint. Its map exists only in one JVM; it loses all state on restart, cannot coordinate multiple replicas and is **not a durable idempotency guarantee**. Recovery, replay and correctness of financial effects across process death belong to Spec 09. Four automated tests are recorded under TC-08-006; exact-head CI pending.

## Implementation slice 7 — network fault behavior and restart gap

- Actual loopback socket tests now cover withdrawal disconnect after request acceptance, an unsupported/invalid `0210` response body, and a truncated `0430` response on disconnect; the clients report UNKNOWN, never success.
- A restart-limitation test instantiates a new `InMemoryAtmScenarioReplayGuard` and demonstrates that the same identity may execute again because no state survives process restart. This is a **known safety gap**, **not** successful restart recovery. Do not enable automatic replay after restart without Spec 09 durable idempotency and reconciliation.
- These tests are documentation and negative-path evidence only for current synthetic components; no runnable independent simulator or durable ledger/recovery exists yet. CI pending.

## Implementation slice 8 — standalone synthetic CLI entrypoint

- `HeadlessAtmSimulatorCli.main` is a Java command-line entrypoint within `transaction-service` that composes `HeadlessAtmScenarioRunner` with `InMemoryAtmScenarioReplayGuard` and the two loopback TCP clients. The test suite invokes `run(String[], PrintStream)` directly. This is *not* a separately packaged simulator artifact; it can be run using a Java IDE/run configuration with the transaction-service runtime classpath.
- CLI arguments: `<withdrawalPort> <reversalPort> <terminalId> <rrn> <stan> <amountMinorUnits> <utcLocalDateTime> <SUCCESS|FAILURE> <repeatCount:1..8> <syntheticAcquirer11> <syntheticForwarder11> <--trusted-synthetic-ready|--unconfirmed>`. Ports are loopback only, and the two remote peers must be provided as separate synthetic protocol listeners.
- **Example (test fixtures only):** `9101 9102 ATM00001 SYN000000001 123456 1000 2026-11-15T13:10:25 FAILURE 3 00000000001 00000000002 --unconfirmed`. This mode **cannot dispense**; the other mode `--trusted-synthetic-ready` explicitly enables a *test-only* readiness fixture and is **not evidence of financial posting**.
- The entrypoint accepts at most eight exact repeats in a single JVM. The guard returns cached outcomes without repeating network calls. It does not survive process restart. The CLI emits only submission, status and simulation outcome labels; it does not print raw ISO frames or identities.
- **CI pending:** Three new CLI tests exercise the end-to-end loopback protocol stub exchange, guarded exact replay and safe handling of missing readiness or invalid arguments. No real Spec 06 or Spec 09 service integration is asserted.

## Implementation slice 9 — ATM-08-008 structured operational telemetry

- `AtmScenarioTelemetry` provides **fixed-schema structured JSON events** via the existing SLF4J logger for every synthetic scenario submission made through the replay guard, including first execution, duplicate replay, conflict and unresolved result. The CLI uses this instrumented guard by default.
- Event fields are strictly limited to `event`, `correlationRef`, `replayStatus`, `withdrawalStatus`, `dispenseStatus`, `reversalStatus` and `durationMillis`. Statuses are closed enums; duration is nonnegative. The scenario's terminal/RRN/STAN identity is transformed into a 24-character **process-salted opaque correlation reference**. Raw identity values, customer/account data, institution IDs, API credentials, full wire frames, ISO fields and exception messages are not logged by this component.
- An event is generated on `EXECUTED`, `REPLAYED`, `CONFLICT` and `UNRESOLVED`. Telemetry sink exceptions are contained and cannot cause a duplicate financial/protocol side effect. **Operational caveat:** suppressed telemetry-sink failures are not independently alerted; production monitoring, audit storage and retention are not implemented.
- Four executable `AtmScenarioTelemetryTest` cases validate allowed fields, elapsed duration, replay/conflict correlation, failure-path sanitization and non-retry behavior on sink failure. **CI #506 and CI #512 passed**.
- **Scope:** This satisfies the synthetic scenario's application-level structured/redacted event emission requirement subject to passing CI, but is **not** a durable financial audit trail. Opaque references are deliberately not stable across process restarts, and real Spec 06/09 integration remains outstanding.

## Implementation slice 10 — ATM-08-009 deterministic seed-based scenario matrix

- `AtmSyntheticScenarioCatalog` maps bounded integer seed plus a named case to repeatable synthetic identities, amount, clock, dispense fixture, trusted readiness fixture (only when permitted), protocol-stub response and expected outcomes. Cases: `APPROVED_DISPENSE_SUCCESS`, `APPROVED_DISPENSE_FAILURE`, `DECLINED`, `APPROVED_READINESS_UNCONFIRMED`, `UNKNOWN_RESPONSE`.
- `AtmSyntheticScenarioCatalogTest` proves identical inputs produce byte-for-byte identical framed `0200` requests and exercises all five cases through real loopback protocol stubs, asserting appropriate reversal suppression or conditional `0420/0430` exchange. Test identities are **synthetic and not safe production transaction identifiers**.
- **Current boundary:** This is a test and demo fixture catalogue; the separate CLI still takes explicit inputs and is not yet driven by this catalogue. Spec 09 durable financial readiness and actual Spec 06 integration remain outstanding. **CI #512 passed**.
