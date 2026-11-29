# Spec 09 — Functional gap assessment and bounded synthetic compensation authority

**25 November 2026 | Proposed design, owner review required | No implementation or new execution.**

## Evidence baseline and scope

Sources: [original requirements](09-payment-lifecycle-reversals-recovery.md), [test catalogue](09-payment-lifecycle-test-cases.md), [execution ledger](09-payment-lifecycle-test-evidence.md), [current submission matrix](../submission/2026-11-20/11-current-acceptance-matrix.md).

| Case | Disposition |
| --- | --- |
| TC-09-001–012 | Retain recorded automated/operator acceptance and qualifications; no repeat requested. |
| TC-09-013 | **CLOSED/PASS — explicitly bounded synthetic scope** | REV-05–07 and combined crash/replay gate verified; see final closure record below. |
| TC-09-014 | OPEN/deferred for submission. LIFE-09-08 applies where payment events are introduced; no new event consumer proposed. LIFE-09-11 payment metrics require inventory; Spec 15 HTTP preflight is not payment lifecycle load evidence. |
| TC-09-015 | Operator PASS for protected credential bootstrap, SYSTEM HTTP 200, ISO 00, durable record and listener cleanup; retain script CI qualification. Not overall Spec 09 signoff. |

Spec 15 and 16 remain closed in their accepted scopes. No physical dispense, real issuer, clearing, settlement, production PCI or Postilion integration is proposed.

## Decision proposed

Add a narrowly scoped synthetic compensation authority with its own durable store and transaction boundary, separate from the payment lifecycle database and credentials. It may run as a test-only local process with a private authenticated interface; no new cloud deployment, Kafka topic, UI or production dependency. Its simulated effect is one immutable committed compensation record, not money movement. A receipt signer must read the committed authority record, never sign a caller-supplied outcome. Payment service cannot write authority records or access the signing key. Use disposable stores in tests. Existing assessor database is not migrated or reset.

## Contract

- Payment service validates existing original transaction/routing/DE90 checks and registers the existing durable reversal attempt before any authority call. Stable operation ID is the persisted attempt UUID, never regenerated on retry; bind payment UUID, original request fingerprint, DE90, amount minor units and currency to the canonical command. Authority enforces unique operation ID AND unique original payment identity, atomically rejecting conflicts. No raw card fields.
- Logical operations: submit(command) and inquire(operationId). Submit commits the simulated effect and immutable outcome atomically in the authority store; identical replay returns the same receipt; mismatched identity/payload returns conflict without mutation. Inquiry is read-only and returns committed outcome or NOT_FOUND. NOT_FOUND is not proof of compensation or failure. Concurrent requests must converge on one record.
- Outcome contract: CONFIRMED (committed synthetic effect), FAILED (durably recorded terminal rejection with no effect), UNKNOWN (transport/unavailable/ambiguous, not a terminal receipt). Receipt binds operation and payment IDs, fingerprint, DE90, amount/currency through canonical command digest, outcome, stable source reference and observation time; use existing SyntheticReversalOutcomeEvidence verifier/repository where compatible. If additional signed fields require a new version, define it explicitly and retain existing verification semantics. No untrusted ISO field may assert outcome.
- Separate authority signing credential from payment service; prefer asymmetric signature with pinned verification key for actual signer separation, or explicitly document shared HMAC trust limitation in existing fixture verifier. Authenticate requests; reject altered, uncorrelated or unauthorized receipts. Never log credentials or raw payment identifiers. No claim of real issuer authenticity.
- Proposed bounded demo defaults (review before implementation): 1 s connect, 2 s response, 3 s overall authority-call budget within existing listener deadline (use smaller remaining budget); no inline automatic retry; explicit recovery inquiry only, bounded batch <= 20, no unbounded polling. Preserve existing lease/token and transaction safety; do not hold local DB transaction across remote call. Reuse existing recovery controls where applicable, do not assume authorization leases cover reversal work.
- Timeout, unavailable, NOT_FOUND or unverifiable receipt leaves PENDING/UNKNOWN and correlated 0430/91. Recovery queries same operation identity; never blindly reissues effect. If NOT_FOUND remains, flag for review; any later resubmission requires explicit policy and same identity. Persist verified receipt and lifecycle/attempt terminal status atomically through guarded reconciliation. Only after durable CONFIRMED may the synthetic profile return correlated 0430/00; replay reads durable outcome. FAILED remains fail-closed 91 in this bounded profile. No generic lifecycle transition may bypass evidence. No change to existing default 0430/91 behavior until opt-in path is accepted.
- Crash window: authority commits, payment process dies before local reconciliation; fresh JVM inquires with persisted attempt ID, validates receipt, commits once, then terminal replay returns confirmed outcome. Authority record count and local evidence count each equal one. A second crash after local commit but before response must also replay safely.

## New acceptance cases (all NOT RUN)

| ID | Scenario and required evidence |
| --- | --- |
| REV-01 | Independent authority commits exactly one synthetic effect; inspect authority store and receipt provenance. |
| REV-02 | Identical sequential/concurrent submits return same operation and receipt; one effect row. |
| REV-03 | Changed payload or second operation ID for same payment rejected; original authority and payment records unchanged. |
| REV-04 | Unavailable/timeout/NOT_FOUND/invalid receipt leaves unresolved state and 0430/91; no invented confirmation. |
| REV-05 | Force-kill payment JVM after independent authority commit but before local confirmation; verify committed authority row and unresolved local row before restart. |
| REV-06 | Fresh JVM performs read-only inquiry and guarded reconciliation; exactly one authority effect and local evidence receipt; stale/duplicate/conflicting observations cannot mutate outcome. |
| REV-07 | Real framed synthetic 0420/0430 exchange returns 00 only after durable verified confirmation; replay after lost response returns same correlated outcome, no extra effect. |

## Implementation gates and stop conditions

1. Owner approves contract and trust/timeout decisions. Inspect existing listener, receipt verifier, schema and recovery wiring for compatibility before code changes.
2. First implementation PR: isolated authority contract/store and REV-01–04 tests only. Second PR: opt-in integration and REV-05–07. No changes to accepted fraud, authorization, UI, performance or browser assertions. Run targeted disposable PostgreSQL tests and required CI, not paid BrowserStack or unrelated manual scenarios.
3. Record exact SHA, executed test counts, job links, authority/local row counts and crash markers in evidence ledger; no PASS from source alone. Update catalogue and current matrix only after observed results. Keep full TC-09-013 PARTIAL until new gates pass and owner reviews remaining limitations.
4. TC-09-014 remains separate: inspect existing payment telemetry before proposing metrics; defer payment outbox absent concrete event consumer. No new load/soak scope in this increment.

This is a design proposal, not a release approval or proof of financial compensation.

## Increment A implementation checkpoint

Test-source-only JDBC authority fixture and four mandatory Docker/PostgreSQL tests added. Ed25519 v2 receipts bind the canonical command digest; existing HMAC v1 unchanged. Confirmed effect is one row; inquiry signs committed state. REV-01–03 pending CI. REV-04 covers missing, tampered, wrong-key and unavailable database at the authority boundary only; transport timeout, authenticated process interface, terminal FAILED outcome and payment-side unresolved/0430/91 assertions remain outstanding. No independent process or restricted database role is established yet; fixture uses a separate disposable container and in-process key. This is a partial Increment A foundation, not complete contract acceptance. No existing runtime wiring or assessor schema changed.

## Increment A finalization checkpoint

PR #114 merged at fe24d853; CI #45666114225 job 139388693808 verified 4/4 process tests and 4/4 foundation tests, payment 130/130. Finalization adds fixture-only terminal rejection for currency 999, signed outcome and generated zero effect count for FAILED; immutable outcome row is not a compensation effect. The loopback receipt adds a seventh outcome field. Signing identity is retained in a POSIX 0600 file in a disposable fixture directory, created by the authority and reused after forced JVM restart. This is same-OS-user test isolation, not production secret isolation or key rotation. New combined rejection/restart test is NOT RUN pending CI. Increment A remains open; REV-05–07 and payment-side ISO integration remain deferred.


## Increment A — authority-side acceptance CLOSED / PASS (25 November 2026)

[PR #115](https://github.com/smtandabuzo/fraud-rule-engine/pull/115) merged at `136c521655d8e1631b6f0c0a99dd08843243b591`. [CI #1187 / run 45668977950, job 139398851669](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45668977950/job/139398851669) SUCCESS at tested head `a80c3fedd0a5d0d0e3c5ed85d5e18545af81966b`. SyntheticCompensationAuthorityIntegrationTest 4/4; AuthorityProcessIntegrationTest 5/5; payment module 131/131, zero failures/errors/skips; Maven BUILD SUCCESS. Selectively skipped unrelated jobs are not passes. Prior checkpoint NOT RUN statements are superseded for authority-side tests only.

| Case | Disposition |
| --- | --- |
| REV-01 | PASS — committed synthetic outcome and receipt verification |
| REV-02 | PASS — concurrent/sequential replay, one effect |
| REV-03 | PASS — conflicting identities/payload rejected |
| REV-04 authority boundary | PASS — missing/tampered/wrong-key evidence, DB unavailability, authenticated loopback, role restrictions, timeout and inquiry after delayed response |
| Finalization | PASS — durable FAILED row with zero effect, altered outcome rejected, replay/conflict, forced authority JVM restart retaining pinned signing identity and both receipts |
| REV-04 payment boundary | NOT RUN — payment-side unresolved state and 0430/91 reserved for Increment B |
| REV-05–07 | NOT RUN — payment JVM crash after authority commit, guarded local reconciliation and framed terminal confirmation |

Decision: close Increment A **only as the isolated synthetic authority fixture increment**. Full REV-04 end-to-end and TC-09-013 remain PARTIAL; no production runtime wiring, real issuer compensation, production key isolation or key rotation claimed. TC-09-014 unchanged; TC-09-015 operator PASS retained. No new tests were run for this documentation reconciliation. Spec 15/16 remain closed. Final submission release signoff remains separate.


## B1 — Atomic payment-side reconciliation (PR #119; acceptance pending CI)

The authority HTTP submit/inquiry and pinned Ed25519 verification occur **before** opening the local PostgreSQL transaction. The following flow describes a new terminal reconciliation, not the read-only duplicate path.

```mermaid
flowchart TD
    V["Java: verify Ed25519 receipt and command binding"] --> B
    subgraph TX["PostgreSQL — single local transaction"]
      B["BEGIN TRANSACTION"] --> P["Lock original payment — FOR UPDATE"]
      P --> A["Lock reversal attempt — FOR UPDATE"]
      A --> C{"Validate attempt identity and state"}
      C -->|"New terminal outcome"| D["Persist verified evidence digest"]
      D --> E["Persist complete signed authority receipt"]
      E --> L["Update payment lifecycle"]
      L --> R["Update reversal attempt"]
      R --> K["COMMIT"]
      C -->|"Exact terminal replay"| Q["Compare persisted digest and complete receipt"]
      Q -->|"Exact match"| K
      C -->|"Conflict or stale identity"| X["ROLLBACK"]
      Q -->|"Mismatch"| X
      D -. "Persistence failure" .-> X
      E -. "Persistence failure" .-> X
      L -. "Update failure" .-> X
      R -. "Update failure" .-> X
    end
    K --> O{"Durable outcome"}
    O -->|"CONFIRMED"| Y["0430/00"]
    O -->|"FAILED"| N["0430/91"]
    X --> N
  classDef normal fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef success fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px
  classDef caution fill:#fff7ed,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  classDef failure fill:#fef2f2,stroke:#b91c1c,color:#7f1d1d,stroke-width:1.5px
  classDef context fill:#f1f5f9,stroke:#64748b,color:#334155,stroke-width:1.5px
  class V,B,P,A,D,E,L,R,Q normal
  class C,O caution
  class K,Y success
  class X,N failure
```

Both evidence writes and both state updates share one transaction; a failure must not produce a partial terminal outcome. The v2 receipt table retains the signed source reference with its original case, command digest, operation/payment identifiers, canonical timestamp, outcome and Base64 signature. The legacy evidence digest projection is retained for compatibility. Exact terminal replay is read-only. Invalid or missing receipts are handled outside this terminal transaction by guarded UNKNOWN persistence where applicable; a terminal attempt is never downgraded. No remote call is made while the payment locks are held.

This is the implemented design under review, not yet a verified rollback or concurrency acceptance result. The additive schema is for disposable fixtures; no automatic migration of the retained assessor database is authorized. Independent authority integration and B2 remain outstanding.


## 26 November 2026 — Formal bounded synthetic acceptance closure

**Current decision (supersedes earlier pending/partial checkpoints): Increment B2 CLOSED/PASS; REV-05, REV-06, REV-07 CLOSED/PASS; TC-09-013 CLOSED/PASS for the explicitly bounded synthetic scope.** Owner authorized closure after verification and merge of [PR #124](https://github.com/smtandabuzo/fraud-rule-engine/pull/124), merge `4d1e5dc3f5843cb963da9b028bc54ca6511d5a4d`.

Evidence: [CI #1212](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069), [backend job](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069/job/139870634169), tested head `6553b56798afa489668941d0ba64edda793cd242`, [Surefire reports](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069/artifacts/15111018304). Payment integration 138/138 PASS; AuthorityProcessIntegrationTest 7/7 PASS, including both independent-process crash methods. Prior PR #121 and #122 evidence remains applicable.

| Gate | Accepted evidence |
| --- | --- |
| REV-05 | Actual payment JVM forcibly terminated after independent signed authority commit and before local confirmation. |
| REV-06 | Fresh JVM read-only inquiry using persisted operation identity; guarded reconciliation, one authority effect and one local evidence pair; duplicate/stale protections retained. |
| REV-07 | Framed synthetic 0420/0430/00 correlation and replay after lost acknowledgement; stable terminal lifecycle and attempt identity. |
| TC-09-013 combined gate | `tc09013CombinedPostCommitPaymentJvmDeathBefore0430AndFreshIsoReplay`: durable local CONFIRMED before forced JVM death, no acknowledgement received, fresh JVM replays identical 0420 twice, correlated 0430/00, stable version/token/fingerprint, exactly one authority record and one local digest/receipt pair. Counts are test assertions, not independent database exports. |

Fixture regression: failed run 45801234166; operator reproduced existing B2 alone 1/1 PASS, combined gate alone 1/1 PASS, both together 1/2 PASS with identical missing-receipt exception. Shared deterministic payment identity conflicted with independent reversal tokens and authority payment uniqueness. HTTP 409 is inferred from source, not captured. Corrective commit changed three test RRN references to isolate the new scenario (SYN000000002 versus SYN000000001); operator then reported 7/7 PASS and corrected CI passed. No timeout, security, schema or acceptance assertion relaxation.

Scope exclusions: real issuer compensation/settlement, physical dispense, production signing key management, retained assessor database migration and production switch certification. TC-09-014 remains OPEN/deferred; TC-09-015 operator-only PASS unchanged. Overall Spec 09 and release signoff remain separate. This reconciliation is documentation-only; no new runtime test or assessor database mutation performed.
