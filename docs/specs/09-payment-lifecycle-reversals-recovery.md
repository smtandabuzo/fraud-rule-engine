# Task 09: Payment Lifecycle, Reversals and Recovery

## Status
- Design baseline recorded 2026-11-13; implementation and tests pending.
- Target module: proposed `payment-integration-service`.
- Depends on Tasks 05–08.

## Core model
- Payment aggregate: immutable internal payment ID, external request/message identifiers, terminal ID, STAN, RRN, original MTI/DE7, trusted simulated institution context, amount minor units, currency, processing code and version.
- Separate outcomes:
  - Authorization: PENDING, APPROVED, DECLINED, UNKNOWN.
  - Dispense: NOT_STARTED, PENDING, SUCCEEDED, FAILED, UNKNOWN.
  - Reversal: NOT_REQUIRED, PENDING, CONFIRMED, FAILED, UNKNOWN.
- Derive overall status; do not conflate fraud approval, simulated issuer approval and physical dispensing.

## Requirements
- **LIFE-09-01** Validate and durably record inbound payment commands; enforce legal transitions and optimistic concurrency or equivalent.
- **LIFE-09-02** Fraud gate invokes versioned ATM assessment with bounded timeout. APPROVED may proceed to simulated issuer authorization; FLAGGED/BLOCKED decline for v1; missing critical context, unavailable controls or timeout must never authorize.
- **LIFE-09-03** Simulated issuer authorization is deterministic and independent of fraud; no actual funds verification, ledger posting or issuer integration is claimed.
- **LIFE-09-04** Persist authorization outcome before returning confirmed response. Unknown downstream result must remain UNKNOWN, not treated as decline or approval.
- **LIFE-09-05** Repeated identical requests replay recorded outcome. Conflicting payload under the same external identity is rejected and auditable. Define unique composite request identity; STAN alone is insufficient.
- **LIFE-09-06** Reversal advice must reference and validate original transaction (DE90 plus terminal/RRN/amount/currency consistency). A reversal is a simulated financial-compensation state transition, not a claim of actual clearing reversal.
- **LIFE-09-07** Duplicate/concurrent reversal requests must not cause duplicate compensation; unknown outcomes remain unresolved until reconciliation.
- **LIFE-09-08** Committed payment state and business events use durable outbox where events are introduced; preserve at-least-once delivery and stable deduplication identity. Task 05 fraud outbox is not automatically a payment outbox.
- **LIFE-09-09** Persist recovery metadata and provide a safe reconciliation procedure for authorization/dispense/reversal UNKNOWN states.
- **LIFE-09-10** Enforce transaction deadlines, bounded concurrency, short DB transactions, service auth, synthetic data, masking and correlation.
- **LIFE-09-11** Expose operational counters, p50/p95/p99 latency, error/timeout rates, unresolved-state count and outbox backlog, without high-cardinality labels.

## Acceptance criteria
- [ ] Successful simulated authorization and dispense.
- [ ] Fraud BLOCKED and FLAGGED produce defined decline without dispense.
- [ ] Timeout and unavailable critical assessment produce no approval.
- [ ] Simulated issuer decline distinct from fraud decline.
- [ ] Dispense failure initiates reversal with original-data correlation.
- [ ] Identical retries and concurrent duplicates do not create duplicate financial effects.
- [ ] Conflicting duplicate rejected.
- [ ] Unknown authorization and reversal states are durable and reconciliable.
- [ ] Crash/restart preserves committed state.
- [ ] Payment outbox events, if implemented, map to committed payment state; no dummy production events.
- [ ] Unit, contract, PostgreSQL integration and end-to-end TCP simulator tests pass.
- [ ] Locust baseline records throughput, latency and correctness under load.

## Out of scope
Real banking authorization, clearing/settlement, cash device integration, full ISO certification, production PCI compliance or enterprise reconciliation platform.

## Delivery gates
1. Specs and ADRs approved.
2. Functional vertical slice verified.
3. Operational and recovery baseline verified.
4. Broader spike/stress/soak/security hardening separately evidenced.

## Remaining implementation decisions
Exact database schema, timeout budgets, simulator trust fixture, event naming/schema, reconciliation operator API, and transport security beyond isolated local demonstration.
