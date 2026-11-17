# Task 09: Payment Lifecycle, Reversals and Recovery

## Status
- Design baseline recorded 2026-11-13; **first immutable lifecycle-model slice implemented, exact-head CI pending**. Specification remains **OPEN/PARTIAL**.
- Target module: `payment-integration-service` scaffolded and included in Maven reactor, with no running integration service or database yet.
- Depends on Tasks 05–08.

## Latest implementation checkpoint — TC-09-013 first recovery slice (2026-11-17)

This latest feature branch contains a **real-service ATM approval and durable simulated dispense/reversal intent test**, but full reversal lifecycle acceptance remains **OPEN/PARTIAL**. The previous 2026-11-13 and 2026-11-15 status entries below are preserved as historical checkpoints, not claims about today's implementation.

- `payment-integration-service` does contain a loopback synthetic `0200/0210` payment listener, authenticated ATM-V1 fraud HTTP client, persistent PostgreSQL lifecycle and safe one-shot runner. The original test stages `APPROVED` authorization before any simulated dispense status is changed.
- New `SyntheticAtmDispenseRecoverySmokeMain` `stage` persists `dispense: NOT_STARTED→PENDING→FAILED` and `reversal: NOT_REQUIRED→PENDING`; checks the **format-only** synthetic `0420/DE90` original-correlation data. It does **not** send a reversal advice or claim funds compensation.
- A **separate verifier JVM** reopens payment PostgreSQL and proves the `APPROVED/FAILED/PENDING` record survives the process boundary. It rejects duplicate `beginReversal` calls and confirms no durable state mutation from the rejected duplicate. A separate verifier JVM is **not** proof of an actual ATM listener crash/restart.
- One command: `bash scripts/local-atm.sh run-dispense-recovery <UNUSED_RRN>`. The existing one-shot owned listener and protected local credentials are reused. [Operational workflow](../release/2026-11-17-start-test-and-log-guide.md#10-tc-09-013--durable-simulated-dispense-failure-and-reversal-intent-recovery-partial).
- **Not implemented/verified:** authenticated live `0420/0430` durable reversal acceptance, DE90 + trusted original route validation before effects, irreversible/duplicate-compensation fencing, external issuer/ledger semantics, `UNKNOWN` reversal reconciliation, crash-process recovery and payment-owned outbox. These remain the next TC-09-013 gates. No physical cash is handled.
- **Verification status:** source and regression tests committed; exact-source Java CI and local operator execution pending at this checkpoint. Do not mark TC-09-013 as full PASS from format validation or PENDING intent alone.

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

## First implementation slice — immutable transition policy (2026-11-15)

- Created `payment-integration-service` as a Maven reactor module on branch `spec/09-payment-lifecycle-recovery` based on Spec 08's approved squash merge `4da45373a9508def8dfb15b2c8d3c43c035c5996`.
- `SyntheticPaymentLifecycle` defines immutable synthetic payment identity, distinct authorization/dispense/reversal statuses, explicit permitted transitions and incrementing model version. Authorization must be APPROVED before dispense starts, reversal can only begin after a failed dispense, and UNKNOWN authorization cannot silently become APPROVED.
- Added five pure unit tests covering successful flow, blocked/unknown authorization, failed-dispense reversal with unresolved acknowledgement, invalid transitions and malformed synthetic identity. See [test catalogue](09-payment-lifecycle-reversals-recovery-test-cases.md) and [verification evidence](09-payment-lifecycle-reversals-recovery-test-evidence.md).
- **Not yet implemented:** any running application or listener, SQL schema, transactional persistence, database concurrency checks, replay deduplication, fraud-service integration, financial debit/compensation, durable reconciliation or operational metrics. The in-memory version does not provide optimistic DB concurrency; `CONFIRMED` is a status value and is not a completed real reversal.
- **Verification status:** source and test code committed, CI pending. No acceptance checkbox above is marked complete.


## PostgreSQL schema verification increment (CI pending)

- Proposed independent [PostgreSQL DDL](../sql/09-payment-lifecycle-postgresql.sql) contains a synthetic composite request identity unique constraint, command fingerprint, separate state checks, unresolved-state index and version column. It is **not a production migration**.
- Added two PostgreSQL/Testcontainers tests to exercise duplicate identity, rollback, re-opened connection durability, safety CHECK and compare-and-swap update.
- **Important limitation:** no payment repository or transaction management code exists yet, and the query-level CAS is a test, not the running service implementation. Actual restart/recovery and conflict resolution remain OPEN.


## First JDBC persistence implementation — CI pending

- `JdbcPaymentLifecycleRepository` now accepts an externally supplied `DataSource`; records initial synthetic payment state with PostgreSQL uniqueness and SHA-256 canonical fingerprint **supplied by caller**, rejects conflicts, replays already recorded state, and updates one legal domain transition with optimistic-version CAS. It does **not** yet compute or authenticate the fingerprint.
- Four new PostgreSQL/Testcontainers integration tests cover recorded replay from a distinct repository instance, conflicting replay payload/internal ID, stale writers and forged state jump prevention.
- The database DDL remains independently applied in tests, not a production migration; there is no running service adapter or explicit connection to Spec 06/08 yet. Distinguish stored lifecycle state from actual funds movement, issuer authorization, cash dispensing or financial reversal.
- **CI PENDING**; requirements LIFE-09-01/04/05 remain **PARTIAL**, not complete, until exact-head passing evidence plus required recovery/concurrency/security integrations.


## CI verification checkpoint — 2026-11-15

- [CI #549](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43730672808) **SUCCESS** at `9c034f66ca6445b78b2a6c363c9a9732b7ad3e87`. All four CI jobs passed; the backend log shows **11 payment-integration-service tests, 0 failures/errors/skips** (5 lifecycle, 2 PostgreSQL schema, 4 JDBC repository tests). Docker/Testcontainers was available and PostgreSQL tests actually ran.
- **Verified subset:** domain-level legal transitions, PostgreSQL uniqueness and checks, JDBC persistent create/replay/conflict handling and version-based stale writer rejection. **LIFE-09-01/04/05 remain PARTIAL**: no deployed running service, source-generated canonical fingerprint, durable command-to-response integration, genuine crash restart, financial processing or recovery operator.
- Document-only evidence updates do not rerun tests; preserve exact tested code SHA. PR #6 remains draft/unmerged.


## Validated synthetic command service increment — CI pending

- `SyntheticPaymentCommand` validates the supported project-specific synthetic profile and generates a deterministic external request identity and canonical, domain-separated SHA-256 fingerprint; a changed amount under the same identity is detected as a conflicting replay. This is **not** cryptographic authentication or verified cardholder/account provenance.
- `SyntheticPaymentCommandService` adds a narrow application-facing boundary to record/replay requests and persist legal authorization/dispense/reversal status transitions through `JdbcPaymentLifecycleRepository`. It does not call a fraud engine, issuer, payment switch or ATM hardware.
- Three unit and two PostgreSQL/Testcontainers tests exercise stable keys, input validation, replay across new service instances, conflict rejection, stale versions and fail-closed UNKNOWN behavior. **CI status pending.** No production service, durable outbox, financial debit/reversal or actual process restart is claimed.


## CI #560 verified command service — 2026-11-15

- [CI #560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43732916497) **SUCCESS**, source SHA `a0fc3933646f80cb0033ea5a3bb0bcc06271c4fb`. All four CI jobs passed. The payment integration module ran **16 tests: 0 failures, 0 errors, 0 skips**, including both new PostgreSQL-backed command service tests.
- Accepted as a **verified synthetic command/repository slice**: deterministic identity/fingerprint, validated inputs, persisted create/replay and conflict checks, version-checked legal transitions and UNKNOWN dispensing safeguards.
- **Full Spec 09 remains OPEN/PARTIAL.** No running trusted payment listener, authentic fraud/issuer processing, financial posting or reversal, actual JVM crash recovery, payment-owned outbox, or reconciliation workflow is verified.


## LIFE-09-02 fraud gate policy increment (CI pending)

- Introduced `SyntheticAtmFraudGate` as a **typed port** awaiting a Spec 06 channel-aware ATM assessment API. Unlike the existing merchant fraud endpoint, it accepts only separately resolved, trusted synthetic ATM context and never invents merchant ID or MCC.
- Policy: fraud APPROVED permits **only** consideration of an independent issuer simulation; FLAGGED/BLOCKED become decline; missing trusted context, timeout/unavailable/unknown result or error must not authorize. `SyntheticPaymentFraudAssessmentService` first inserts a PENDING payment, persists DECLINED/UNKNOWN results and avoids re-running assessment on identical replay. Fraud APPROVED stays PENDING.
- Five unit + three PostgreSQL integration tests added; CI not yet verified. The passed 16-test CI #560 is **historical evidence for the prior code**, not verification of this increment.
- A deadline is passed to `Client`, but **the port does not enforce elapsed time**. Any live adapter must enforce bounded network/overall deadlines. A fraud-approved PENDING payment can remain unresolved on replay until a separate issuer integration/reconciliation handler exists.
- **Outstanding:** versioned authenticated ATM assessment endpoint, all nine rule applicability controls, trusted context resolution, real simulated issuer separation, persisted assessment provenance, retry/crash recovery and cross-service integration. Spec 06 TC-07-007 remains OPEN/PARTIAL.


## Verified LIFE-09-02 synthetic fraud boundary — CI #564

- [CI #564](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43738942529), source SHA `aea99e5fba7569c06f9339ca8ea408b243d69859`: **SUCCESS**, 24 payment-integration-service tests executed with **0 failures, 0 errors and 0 skips**. All five ATM fraud policy unit tests and three PostgreSQL-backed fraud assessment persistence tests passed.
- Verified synthetic behavior: fraud-approved request remains issuer-PENDING, FLAGGED/BLOCKED decline, unavailable/missing context persists UNKNOWN and prevents dispensing, and replayed existing payment does not re-invoke the injected fraud client.
- **LIFE-09-02 remains PARTIAL.** No running authenticated ATM fraud-service adapter or enforceable elapsed-time budget; the existing merchant assessment endpoint must not be repurposed through fabricated merchant/MCC fields. Separate issuer authorization, replay recovery, actual JVM restart and financial effects remain open.


## LIFE-09-03 independent simulated issuer increment — CI pending

- `SyntheticIssuerAuthorization` decides 00/APPROVED or 51/DECLINED using a versioned **server-side synthetic funds fixture**, distinct from fraud approval. It does not model a bank account, hold, debit or issuer connectivity.
- `SyntheticPaymentAuthorizationOrchestrator` combines the injected ATM fraud gate and the independent issuer fixture: fraud APPROVED is a necessary but not sufficient condition; it then persists the simulated issuer outcome before returning the response code. Fraud BLOCKED/FLAGGED/UNKNOWN never invoke the issuer. Missing funds fixture commits UNKNOWN; replay neither reinvokes gate nor issuer.
- Added three unit and three PostgreSQL/Testcontainers tests; **CI pending**.
- **Important unresolved LIFE-09-04/05 gap:** response code and fraud/issuer provenance are **not stored**; an identical replay returns the stored authorization state with **null response code** rather than recreating proof of the initial response. A previous PENDING record may reflect an interrupted attempt and requires recovery, not auto-approval. Persisted response/recovery and Spec 06 channel-aware integration must precede complete acceptance.


## CI #568 verified separate simulated issuer decision — 2026-11-15

- [CI #568](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43740539184) **SUCCESS** at `79088429856097f92e28dcde6f76b710f1b15c50`: 30 payment module tests run, 0 failed/errors/skipped, including 3 issuer unit and 3 PostgreSQL/Testcontainers orchestrator integration tests.
- Verified narrow slice: distinct injected fraud gate and deterministic trusted-fixture issuer simulation (00/51), no issuer call on fraud decline/UNKNOWN, persisted terminal authorization status before returning, and no repeated injected work on identical replay.
- **LIFE-09-03/04/05 remain PARTIAL** because response code is not persisted/replayed, interrupted PENDING states lack reconciliation and the integration does not invoke any live issuer, payment/ATM hardware or authenticated Spec 06 ATM assessment endpoint.


## LIFE-09-04/05 persisted synthetic issuer response replay — CI pending

- Added nullable `issuer_response_code` (synthetic 00/51) with PostgreSQL CHECK constraints aligned with final issuer-authorized states, in the existing independently applied test DDL (not a migration rollout).
- The JDBC repository now uses one version-checked SQL UPDATE to commit issuer response code and authorization status together. New attempts to change the committed issuer decision must fail the CAS. `SyntheticPaymentAuthorizationOrchestrator` returns the stored code for identical replays without re-invoking injected fraud/issuer components.
- A fraud decline remains DECLINED **without issuer code**; replay does not infer a 51. Tests assert same 00/51 on issuer replays, no 51 on fraud decline and no stale issuer overwrite. **CI pending** for this new increment.
- Still out of scope: persisted fraud provenance, durable pending/unknown work orchestration and true crash recovery, complete ISO 8583 0210 response storage, authenticated online issuer or ATM fraud service, financial posting, concurrency stress and production DDL migration.


## CI #573 — synthetic response persistence verified

- [CI #573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43742010361), tested code SHA `e0d4107de3f685775fe7e8c1afd4d705552ccd4b`: **32 payment-integration-service tests run, 0 failures, 0 errors, 0 skipped**. PostgreSQL integration tests verified persisted issuer 00/51 replay, fraud decline separate from issuer decline, and stale-version update rejection.
- **LIFE-09-04/05 retain PARTIAL status** pending simultaneous retries, crash/restart, full ISO response provenance and remaining external service integration.


## LIFE-09-05 concurrent command race verification — CI pending

- Added PostgreSQL integration tests for eight simultaneous identical create/replay submissions and two simultaneous conflicting commands sharing one external identity. The unique constraint and transactional repository are expected to elect one creator and reject conflicts.
- This covers the first-write database race only, not concurrent completion of fraud/issuer work or immediate full-response replay while a winning request remains PENDING. **CI PENDING**; do not extend previous #573 success to these tests.


## CI #574 — concurrent insert/replay test verification

- [CI #574](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43743170010) **SUCCESS**, source SHA `fbfdd6c4b6afdde97270e71aa40df105275e5e93`; payment module **34 tests passed, 0 failures/errors/skips**. The eight-same-key and two-conflicting-key PostgreSQL concurrency tests passed.
- **LIFE-09-05 remains PARTIAL**: the unique constraint provides first-insert idempotency but does not yet coordinate waiting callers while fraud/issuer processing is still pending or recover a process crash.


## LIFE-09-05 bounded duplicate wait increment — CI pending

- `SyntheticPaymentReplayCoordinator` optionally waits up to five seconds for a pending original payment's committed terminal authorization/issuer result, using read-only PostgreSQL polling and preserving the thread interrupt flag.
- The orchestrator offers an opt-in bounded replay constructor; existing immediate-replay behavior is preserved. New cases check separate-connection outcome observation, deadline fail-closed PENDING and no repeat fraud/issuer calls.
- **This is not a crash recovery mechanism**: a stale PENDING request remains unresolved, with no durable lease/retry election or reconciliation. New tests require CI confirmation.


## CI #578 rerun — verified bounded duplicate request coordination

- [CI #578](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43744684442) retried after unrelated pre-payment-module Testcontainers Kafka startup failure; **retry SUCCEEDED** at `28edc1eb93a5d1d1924694a6653830a0f14d8f94`, with **37 payment module tests executed and zero failures/errors/skips**. All three bounded polling and replay integration tests ran against PostgreSQL.
- LIFE-09-05 read-only wait increment is verified within the stated scope; LIFE-09-09 remains OPEN/PARTIAL because no processing ownership lease, retry eligibility, source-of-truth reconciliation or actual crash/restart implementation exists.


## LIFE-09-09 initial durable recovery lease implementation — CI PENDING

- Added payment-owned `payment_recovery_work` table in Spec 09 review/test DDL, distinct from fraud Spec 05 outbox. The table tracks inspection phase, claim status, lease token, lease expiry, claim attempts, next-check time and non-sensitive review evidence.
- Added `JdbcPaymentRecoveryRepository`: register PENDING/UNKNOWN authorization for inspection, atomically elect one worker using PostgreSQL `FOR UPDATE SKIP LOCKED`, reclaim expired work with new token, deny stale-token review writes, and reject review of completed issuer authorizations. A claim **cannot retry any external effect**.
- Added four PostgreSQL tests for claim races, expiry/fencing, committed issuer immutability, and UNKNOWN fail-closed review. CI PENDING.
- **Not full LIFE-09-09:** registration is not atomic with payment insertion, no orphaned-work backfill, token does not fence regular payment writers, no authoritative source reconciliation, no retry orchestration, crash/restart test or dispense/reversal workflow. These remain explicit acceptance blockers.


## CI #580 — recovery lease initial slice verified

- [CI #580](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43753738161) **SUCCESS** against exact code SHA `250508a0fd2a372c1bc7a52574d8899d51914a49`: **41 payment module tests run, 0 failures, 0 errors, 0 skipped**, including all 4 PostgreSQL recovery-leasing tests.
- Verified: one claimant per active recovery lease, token replacement after expiry, stale-token review disposition blocked, committed issuer decision protected by recovery-claim query/disposition predicates, and UNKNOWN states remaining unresolved during inspection.
- **LIFE-09-09 remains PARTIAL:** no atomic payment/recovery registration, backfill for interrupted registration, fencing of all regular payment writers, authoritative outcome verification, actual application crash/restart workflow or dispense/reversal recovery.


## LIFE-09-09 atomic payment and recovery work registration — CI PENDING

- Moved initial recovery work creation inside `JdbcPaymentLifecycleRepository.createOrReplay`'s existing JDBC transaction, before its payment INSERT commit. New PENDING payments cannot commit without their recovery work row; failures roll back both. Existing payment replays preserve prior recovery state, including leases/review.
- Added PostgreSQL tests for combined commit and rollback/retry after missing recovery table, and updated four existing recovery lease tests for automatic registration. **CI PENDING**.
- **Still PARTIAL:** no legacy-orphan backfill, no global lease fencing of payment state writers, no real JVM interruption/restart test, no authoritative downstream reconciliation, and no dispense/reversal work ownership.


## CI #583 — recovery registration atomicity verified

- [CI #583](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43755765485) **SUCCESS**, code SHA `6eba30579749f5d36fe532ac14657a2b0a7bae66`: **43 payment module tests passed, 0 failures/errors/skips**, including 2 PostgreSQL atomic create/rollback tests and 4 regression-tested recovery lease cases.
- The initial new-payment/no-recovery-row crash gap is addressed by committing both rows in one database transaction. **LIFE-09-09 remains PARTIAL**: historical orphaned payment records still need backfill, regular writers are not globally lease-fenced, and no real process-death/restart or authoritative reconciliation has been verified.


## LIFE-09-09 historical orphan recovery backfill — CI pending

- Added a bounded PostgreSQL registration pass for legacy authorization PENDING/UNKNOWN records missing a recovery row. The scan is read-only against `payment_lifecycle` and inserts only inspection work; completed issuer responses and preexisting work are excluded.
- The batch has configurable minimum age (0–30 days) and capped size (1–500); row locking and unique-key conflict handling prevent concurrent duplicate registration. Three PostgreSQL tests added for age/eligibility, protected final/REVIEW states and concurrent scanners.
- This does not reissue fraud, issuer, cash, or reversal operations. It requires later scheduling, operational authorization and authoritative reconciliation logic. **CI PENDING; LIFE-09-09 remains PARTIAL**.


## CI #585 — verified historical orphan recovery backfill

- [CI #585](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43757152477) **SUCCESS** at code SHA `ff08ac701fc171a06fa47e28a5a8d5de3ba8cd86`: **46 payment module tests executed with zero failures/errors/skips**. All seven PostgreSQL recovery repository tests passed, including age-gated orphan registration, finalized outcome/review protection and competing scanner idempotency.
- **LIFE-09-09 remains PARTIAL.** Backfill creates only inspection work. Live authoritative status lookup, JVM process crash/restart proof, lifecycle writer fencing and dispense/reversal recovery remain unimplemented.


## LIFE-09-09 retained signed-V2 reconciliation inspection (CI PENDING, 2026-11-16)

Historical V2 HMAC verification now also strictly decodes the synthetic, domain-separated 23-field payload, verifies metadata and compares signed evidence, original payment identity and captured routing against a read-only database snapshot. A cryptographically authentic envelope with changed stored amount, source reference or routing context must fail inspection. Two PostgreSQL regression cases were added (94-test expected suite, not yet CI-verified). No network ISO parser/issuer trust/financial reconciliation or payment state mutation is introduced; the draft PR remains unmerged and LIFE-09-09 PARTIAL.


## LIFE-09-09 V2 observed-time precision contract (2026-11-16; CI PENDING)

For signed V2 envelopes, `observedAt` must have at most microsecond precision (`getNano() % 1000 == 0`), compatible with PostgreSQL `TIMESTAMPTZ` retention and exact forensic signature metadata comparison. Reject finer-precision source timestamps instead of silently altering signed evidence. Existing V1 compatibility path is unchanged. Test TC-09-009-V2-TIMESTAMP-PRECISION added; CI not yet verified.
