# Spec 05 — Transactional Outbox Operations Runbook (draft; not production-approved)

## Scope and guarantees
The fraud service writes a real evaluation and its publication intent in one PostgreSQL transaction. The publisher sends the existing `FraudEvaluationCompleted` Avro event to Kafka. Delivery is **at least once**: Kafka may acknowledge an event before PostgreSQL records PUBLISHED. A restart can send that same logical event again. Consumers own durable deduplication by the existing evaluation ID. Do not claim exactly-once processing.

## State model
- `PENDING`: eligible when `next_attempt_at <= now()`; retained through process restarts.
- `PUBLISHED`: Kafka acknowledged and the database status transaction committed.
- `DEAD_LETTER`: the configured maximum send attempts was reached; the row remains available for investigation, but the publisher does not automatically retry it.
- `attempts`: counts failed publication attempts; default ceiling is 20, configurable via `FRAUD_OUTBOX_MAX_ATTEMPTS`. A dead-letter row does not imply publication to a separate Kafka DLQ topic.

## Metrics and suggested alert rules (thresholds are proposals, not tuned)
- `fraud.outbox.pending`: queue depth; alert if growing persistently.
- `fraud.outbox.dead.letter`: count of terminal records; page or open an incident on any increase after deployment.
- `fraud.outbox.failed`: send attempts deferred after failure; investigate sustained increases.
- `fraud.outbox.acknowledged`: broker-acknowledged sends; can include sends whose database status update later rolls back.
- `fraud.outbox.published`: committed PUBLISHED transitions (registered after transaction commit).
- `fraud.outbox.oldest.unpublished.age.seconds`: age in seconds of oldest `PENDING` or `IN_FLIGHT` row, zero when none; implemented, **CI verification pending**. Proposed warning: >600 seconds sustained for 5 minutes; proposed critical: >1800 seconds sustained for 5 minutes. Tune from observed baseline and SLO before production.
- Metrics are process-local counters; a process restart resets them. Use database status and monitoring history for reconciliation.

## Safe diagnosis (read-only)
Run against an approved read-only production connection with organisation-authorised access:

```sql
SELECT status, count(*) FROM fraud_evaluation_outbox GROUP BY status ORDER BY status;
SELECT id, evaluation_id, attempts, created_at, next_attempt_at, last_error
FROM fraud_evaluation_outbox WHERE status = 'DEAD_LETTER'
ORDER BY created_at LIMIT 50;
SELECT count(*) AS pending_older_than_10m
FROM fraud_evaluation_outbox
WHERE status = 'PENDING' AND created_at < now() - interval '10 minutes';
```

Do not export customer IDs, credentials, raw event payloads or payment details into incident tickets.

## Incident response
1. Confirm Kafka bootstrap reachability, topic ACLs, broker health, Schema Registry connectivity and Avro compatibility; check PostgreSQL connectivity, lock waits and connection pool pressure.
2. Compare PENDING, PUBLISHED and DEAD_LETTER counts with monitoring history. Inspect redacted `last_error`, retry attempts and event/evaluation identifiers.
3. Treat a Kafka timeout or lost acknowledgement as **ambiguous**: the event may already be in Kafka. Do not create a new logical evaluation ID when replaying.
4. Do not delete or manually change terminal records to conceal an incident. Do not blindly reset every DEAD_LETTER row to PENDING.
5. Escalate replay to an authorised operator with a documented change request, incident identifier, scope, preflight verification of consumer idempotency, and an audit record of affected IDs. **No approved replay command or API exists yet**; implement, secure and test one before any production replay.
6. After a controlled recovery, verify matching Kafka events, eventual database PUBLISHED status, absence of duplicate evaluation rows, and idempotent effects in each downstream consumer.

## Deployment and rollback gates (NOT SATISFIED)
- Review the **proposal only** in `docs/sql/05-outbox-lease-migration-proposal.sql`; it is not an approved or executed production migration. Produce and review a versioned PostgreSQL migration for all new entity fields/indexes, including pre-existing data, rolling deployments, backup and rollback. The independent Spec 06 SQL schema is **test-only** and must not be applied as a production migration.
- Verify `spring.jpa.hibernate.ddl-auto=validate` against the migrated schema before deployment; do not use `update` for production.
- Confirm broker security, secret handling, network policy, database least privilege, Kafka topic retention, and telemetry permissions.
- Verify concurrent worker claims, JVM crash windows, terminal retry exhaustion in PostgreSQL, metrics rollback behaviour, operational replay, pending-age alert, load/soak tests and rollback drill.
- Obtain owner and operations approval before a production rollout. No production deployment or approval is claimed.

## Open design decision: bounded lock duration
Current `FOR UPDATE SKIP LOCKED` claims hold PostgreSQL locks through Kafka acknowledgement. The safe replacement needs a durable claim token/owner and lease expiry, a short claim transaction, Kafka send outside the claim transaction, fenced status finalisation, and recovery tests for expiry, slow sends, duplicate workers and process crashes. Never split the existing transaction without implementing fencing: that can cause overlapping publishers or lost work.
