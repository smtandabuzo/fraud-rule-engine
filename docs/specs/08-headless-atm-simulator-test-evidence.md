# Spec 08 — Headless ATM Simulator Verification Evidence

## Initial implementation — awaiting CI

- **Base:** merged Spec 07 PR #4, merge commit `f03fc4b191b7f8d5c7650e652ce008f29ccfe45b`.
- **Branch:** `spec/08-headless-atm-simulator`.
- **Implementation:** `AtmSimulationRequestFactory` builds deterministic synthetic framed `0200` requests; `HeadlessAtmTcpClient` performs a bounded IPv4 loopback TCP exchange through Spec 07 framing, checks `0210` correlation, and distinguishes `DECLINED`, `UNKNOWN` and `RESPONSE_APPROVED_UNVERIFIED`.
- **Tests:** `AtmSimulationRequestFactoryTest` and `HeadlessAtmTcpClientTest`. No CI PASS is claimed until the exact head commit is verified.
- **Known exclusions:** No real payment integration listener, no verified running Spec 06 service, no cash dispense or reversal simulation, no durable financial lifecycle, no remote/TLS transport, no production-use claim. The approved TC-07-007 cross-service deferral remains open.
