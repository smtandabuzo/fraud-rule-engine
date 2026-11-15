# Current implementation status — 15 November 2026

This is a development-status record, **not a production-readiness certification**. The existing root README and [design document](DESIGN.md) contain substantial core-system documentation that must be preserved. This status applies to the open `spec/07-iso8583-atm-profile` branch; Specs 05 and 06 are already merged to `main`, whereas Spec 07 remains in draft [PR #4](https://github.com/smtandabuzo/fraud-rule-engine/pull/4).

| Capability | Implementation | Remaining limitations |
| --- | --- | --- |
| Core fraud engine | REST/Kafka assessment, fraud rules, PostgreSQL persistence, API key controls, Redis and supporting operations components | Production AWS deployment, throughput, security and recovery claims require independent verification |
| Spec 05: transactional outbox | Merged PR #2; transactionally stored outbox and at-least-once publication/recovery | Downstream deduplication is consumer-owned; no exactly-once guarantee; deferred operational tests documented |
| Spec 06: synthetic authorization | Merged PR #3; `0100/0110` authorization contract, synthetic funds/fraud decision, PostgreSQL durable replay and conflict detection | No real account debit, issuer, financial settlement or physical cash dispense |
| Spec 07: synthetic ATM ISO 8583 profile | Draft PR #4; `0200/0210` financial and `0420/0430` reversal **message formats**, strict codec, bitmap/DE90, framing, privacy/validation tests | Live socket timeout, network fault injection and independent golden vectors not fully verified; no reversal business effects |
| Spec 07: authorization decision boundary | Typed financial intent, trusted-context resolver contract, decision handler and authenticated HTTP adapter calling the existing Spec 06 JSON endpoint; mock tests committed | CI for latest adapter test fix pending; real service-to-service integration and trusted fixture provisioning not yet verified |
| Spec 08 | Headless ATM simulator planned | Not implemented |
| Spec 09 | Durable payment lifecycle, reversal processing and reconciliation planned | Not implemented |

## Contract and service boundaries

- **Authorization:** Spec 06 `0100` request and `0110` response. Durable synthetic authorization and fraud decision are implemented in `fraud-service`.
- **Financial request/response:** Spec 07 `0200` and `0210` belong to a separate financial-message protocol contract in `transaction-service`. The `0200` MTI must not be relabelled or blindly converted into `0100`.
- **Subordinate decision:** The financial-message handler can construct a **separate internal authorization request** to the existing Spec 06 service using a typed intent and server-side trusted synthetic context. A positive authorization response is **not** evidence of completed withdrawal, funds posting or cash dispensing.
- **Reversal:** Spec 07 owns the `0420/0430` message format and DE90; Spec 09 owns reversal state transitions, idempotency, compensation and reconciliation.
- **Simulator:** Spec 08 owns ATM client scenarios and simulated dispense outcomes. No real PAN, PIN, track data or physical ATM device is supported.
- **Delivery:** Spec 05's transactional outbox supports at-least-once publication. Consumers must handle duplicates.

## CI and evidence

- [CI #425](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43685792972) passed at `be79c4edfb556e76ff0249e284c3b4891b94af3b`, covering the decision-port tests.
- [CI #428](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43688148018) failed in `AtmAuthorizationHttpAdapterTest` due to nested Mockito stubbing; the test fix was committed at `eb1dcc9e0c965cfeb1d96b8de0a0cc3b1c37fd7b`. **Do not claim the fix passed until exact-head CI succeeds.**
- [Spec 05](specs/05-transactional-outbox.md), [Spec 06](specs/06-iso8583-authorization.md), [Spec 07](specs/07-iso8583-atm-profile.md), [Spec 07 tests](specs/07-iso8583-atm-profile-test-cases.md), [Spec 07 evidence](specs/07-iso8583-atm-profile-test-evidence.md), and [closure gate](specs/SPEC-CLOSURE-GATE.md) provide detailed scope and limitations.

## Architecture/deployment status caveat

AWS EKS, RDS Multi-AZ, Kafka security, API gateway and Kubernetes configurations described in the existing README/DESIGN are architectural targets or repository configurations unless separately supported by deployment evidence. GitHub Actions passing does not demonstrate a production deployment. The application is an engineering portfolio and synthetic payment simulation, not a production-certified payments switch.
