# Spec 05 verification gate — source review and test plan

**Date:** 2026-11-13  
**Branch:** `spec/05-transactional-outbox`  
**Status:** Read-only review complete for core classes; runtime verification **NOT EXECUTED**. No application code changes approved.

## Source-verified observations

1. `FraudEvaluationService.evaluate(Transaction)` is `@Transactional` and saves evaluation plus `FraudEvaluationOutboxEntity` in the same method. This is the intended atomic write boundary, **not proof** of rollback tests passing.
2. `FraudEvaluationOutboxEntity` has unique `evaluation_id`, `PENDING/PUBLISHED` state, attempts, next attempt, created/published timestamps and last error. There is no explicit event ID in the Avro payload.
3. `FraudEvaluationOutboxRepository.lockDue` uses PostgreSQL `FOR UPDATE SKIP LOCKED` and due-time filtering.
4. `FraudEvaluationOutboxWorker.publishDue` opens a transaction, selects up to 100 due rows, waits for Kafka acknowledgement for **each row while DB row locks are held**, then marks published or schedules retry. Default batch size 10, acknowledgement timeout 10s. Broker outage can cause long lock retention, connection occupancy and delayed retry. The worker does not currently use a separate durable claim/lease stage.
5. A Kafka ack can precede a database transaction rollback/crash; subsequent publication is possible. Delivery must be described as **at least once**, and consumers should deduplicate by stable business event identity.
6. `FraudEvaluationEventPublisher` still provides a direct asynchronous Kafka send method. Verify all active callers before removing or disabling; avoid a second authoritative path.
7. Existing evaluation duplicate pre-check `existsByTransactionId` is race-prone unless backed by a database uniqueness constraint. Confirm deployed DDL and concurrent tests.
8. `FraudEvaluationService` records metrics inside the transaction; a later rollback could leave metrics counting an evaluation that did not commit. Treat operational counters as observational, not a financial source of truth.
9. No local Podman containers or GitHub Actions were run in this review; no test or production claims are warranted.

## Required evidence before marking Spec 05 verified

- [ ] Identify all call sites of `FraudEvaluationEventPublisher.publish` and ensure no live direct publication bypasses outbox.
- [ ] Verify DB uniqueness for transaction ID and outbox evaluation ID in actual PostgreSQL schema.
- [ ] PostgreSQL integration: successful evaluation creates one committed evaluation and one pending outbox row.
- [ ] PostgreSQL integration: forced rollback leaves neither row.
- [ ] Concurrency: simultaneous same-ID assessments cannot persist duplicate evaluations or events.
- [ ] Kafka unavailable: outbox remains pending and retries are bounded; measure DB lock/connection occupancy.
- [ ] Kafka restored: pending event eventually publishes and is marked PUBLISHED.
- [ ] Kafka ack followed by DB rollback/crash: redelivery does not produce duplicate downstream business effects.
- [ ] Concurrent worker instances: `SKIP LOCKED` prevents concurrent claim of the same row.
- [ ] Restart during publication: pending rows become eligible again.
- [ ] Published Avro event matches actual committed evaluation, existing topic/key/schema.
- [ ] Test that no fabricated timer-generated events are emitted by default.
- [ ] Run Maven `verify`, coverage gate and relevant integration tests; attach command, environment, date, pass/fail and CI links.

## Proposed engineering decisions for review

- **OUT-01** Keep the single transactional evaluation+outbox write boundary.
- **OUT-02** Prefer a short DB transaction to claim a bounded batch with durable lease/claim metadata, Kafka send outside the DB transaction, then a short status-update transaction. If adopting this, specify lease expiry, retry, crash recovery, and concurrent-worker tests first.
- **OUT-03** Preserve existing `FraudEvaluationCompleted` Avro contract and topic. Do not claim end-to-end exactly-once.
- **OUT-04** Ensure only one active publisher path; remove old direct publisher only after checking usages and tests.
- **OUT-05** No application code changes or PR merges until separately authorized.

## Next steps

1. Inventory publisher call sites, uniqueness constraints and current tests/CI.
2. Decide whether to retain lock-through-ack for the timeboxed demo or implement a leased claim strategy; record tradeoff and measured evidence.
3. Implement approved changes and run PostgreSQL/Kafka integration verification.
4. Mark Spec 05 complete only after recorded test results.
