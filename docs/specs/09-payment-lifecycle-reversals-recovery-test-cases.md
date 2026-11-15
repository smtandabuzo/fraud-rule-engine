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
