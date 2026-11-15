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
