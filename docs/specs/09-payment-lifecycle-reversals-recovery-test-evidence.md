# Spec 09 — Payment Lifecycle, Reversals and Recovery Verification Evidence

## First implementation slice — CI pending

- **Baseline:** Spec 08 PR #5 was explicitly approved and squash-merged to `main` commit `4da45373a9508def8dfb15b2c8d3c43c035c5996`.
- **Branch:** `spec/09-payment-lifecycle-recovery`.
- **Module:** `payment-integration-service` added to Maven reactor as domain scaffold. No Spring Boot runtime service, listener, DB entity, SQL migration, fraud adapter or reversal handler is implemented.
- **Implementation:** `SyntheticPaymentLifecycle` immutable record validates synthetic identity and separates authorization, dispense and reversal status; transition methods fail closed on illegal sequences and increment in-memory version.
- **Tests:** `SyntheticPaymentLifecycleTest` covers five methods catalogued as TC-09-001-A/D/N, TC-09-006-F and TC-09-004-U.
- **CI:** PENDING. No current-head PASS asserted.
- **Limits:** no transactional persistence, unique identity enforcement, durable idempotency, financial debit/reversal, authoritative fraud decision, crash/restart recovery, operator reconciliation, outbox or end-to-end processing. In-memory state is a design foundation only.
