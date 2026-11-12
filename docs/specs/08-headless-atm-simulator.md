# Task 08: Headless ATM Simulator

## Status
- Design baseline recorded 2026-11-13; implementation and tests pending.
- Modules: proposed `payment-integration-service`, separate simulator package/application as selected at implementation review.
- Depends on Task 07 demonstration ISO 8583 profile and Task 09 lifecycle.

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
