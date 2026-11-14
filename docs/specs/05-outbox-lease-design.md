# Spec 05 — Short-lived claim/lease design (TC-05-017)

**Status:** design proposal; implementation and CI verification outstanding. This document does not imply that the current worker uses leases.

## Problem

The existing worker runs `SELECT ... FOR UPDATE SKIP LOCKED` and waits synchronously for Kafka acknowledgement while holding a PostgreSQL transaction open. With multiple rows, one slow broker response can extend locks, exhaust the connection pool and increase contention. Simply committing before Kafka send without recording a durable claim allows two instances to publish the same row concurrently.

## Proposed state machine

`PENDING` -> `IN_FLIGHT` -> `PUBLISHED`; failed attempts return `IN_FLIGHT` -> `PENDING` with backoff, or `IN_FLIGHT` -> `DEAD_LETTER` at the retry ceiling. Expired `IN_FLIGHT` leases can be reclaimed. This preserves at-least-once delivery; duplicate Kafka records remain possible after ambiguous acknowledgements.

Persist additional columns `claim_token UUID NULL`, `lease_expires_at timestamptz NULL` and optionally `claimed_at timestamptz NULL`. Use a **new random token for every claim**, not a reusable instance ID. Review schema changes and indexes as a versioned migration before production deployment. A token is not an event identity; the existing `evaluation_id` remains the logical event identity.

## Algorithm and transaction boundaries

1. **Claim transaction (short):** select eligible `PENDING` rows and expired `IN_FLIGHT` rows using `FOR UPDATE SKIP LOCKED`, bounded batch size; set `status=IN_FLIGHT`, `claim_token=<random UUID>`, `lease_expires_at=database_now+lease_duration`, commit. Return immutable event payload and token. No Kafka call inside this transaction.
2. **Send outside database transaction:** construct the unchanged authoritative Avro event from committed data and wait for broker acknowledgement with a bounded timeout. Kafka acknowledgement does not imply DB status commit.
3. **Finalize transaction (short):** update row to `PUBLISHED` **only where** `id=:id AND status='IN_FLIGHT' AND claim_token=:token`. Clear claim metadata. Check exactly one affected row. On zero rows, the lease may have been reclaimed; do not overwrite another owner's state. Increment `published` only after successful DB commit.
4. **Failure transaction (short):** under the same token fence, increment attempts and either schedule a bounded retry (`PENDING`) or persist `DEAD_LETTER` at exhaustion. Clear lease/token. An acknowledgement timeout is ambiguous; do not assert the event was not published.
5. **Lease expiry:** expired claims are eligible for re-claim. A slow first worker may subsequently receive acknowledgement; its stale token cannot finalize the row. A second worker may publish the same event: this is at-least-once, not exactly-once.
6. **Slow broker / lease sizing:** choose a lease longer than the configured Kafka acknowledgement timeout plus scheduling and commit margin, or implement a bounded, fenced lease renewal protocol. Document clock source (database clock), limits and renewal behaviour. A very short lease without renewal causes avoidable duplicates.
7. **Failure isolation:** one row's broker failure must not abort finalisation of unrelated rows. Use independent short finalisation transactions or an explicitly tested batch strategy.

## Acceptance tests (must execute before TC-05-017 PASS)

- Two publisher instances compete for one due row: exactly one active valid claim token at a time; no database row lock is held while the broker send is blocked.
- Claim committed, JVM killed before send: after lease expiry, a new JVM publishes the event and finalises.
- Kafka acknowledged, JVM killed before finalisation: after lease expiry, a new JVM republishes; at least two matching authentic Kafka records; one durable outbox row.
- Lease expires while original sender is slow: new owner may publish; old owner's fenced status update affects zero rows and must not corrupt new owner's status.
- Kafka unavailable: bounded attempts/backoff and eventual DEAD_LETTER after exhaustion; operator-controlled replay is separately authorised.
- Crash after claim but before failure bookkeeping: row is recoverable after lease expiry.
- Load/soak comparison: measure DB lock wait, transaction duration, pool utilisation, throughput, P95/P99 publication latency and duplicate frequency against the current worker.
- Preserve TC-05-013, TC-05-014 and existing Spec 06 integration tests; ensure crash fixture targets the new transaction boundary rather than a removed method.

## Migration and rollback

The current independent SQL schema is a **test fixture only**. Create a reviewed production migration with nullable new claim columns, a backfill/compatibility strategy for existing PENDING/PUBLISHED/DEAD_LETTER rows, an index for due/expired claims, rolling-deployment sequencing, and rollback plan. Do not deploy old and new worker versions concurrently unless claim semantics are proven compatible; otherwise disable workers during cutover. Validate schema with Hibernate `ddl-auto=validate` after migration.

## Decision record

This design is the intended TC-05-017 approach, **not yet accepted as implemented**. It avoids database locks across Kafka I/O while preserving crash recovery and explicit at-least-once semantics. Production readiness and operations sign-off remain separate.
