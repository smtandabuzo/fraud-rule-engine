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
