# Current submission acceptance — 25 November 2026

**Decision: CONDITIONAL GO recommendation for the isolated synthetic assessment only; owner signoff and selected submission SHA pending.** This is a reconciliation of existing evidence, not a fresh execution or production approval. Historical reports remain evidence of their dated revisions.

| Requirement | Current disposition | Evidence and boundary |
| --- | --- | --- |
| Core categorized input, rules, persistence and retrieval | PASS in recorded scope | [Java #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767), SHA 69b22129da17a91ebc2756ff3da450eab832288c; 18/18 fraud integration tests; [operator smoke](../../SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md). REST smoke is not live Kafka acceptance. |
| Docker reproducibility and README | PASS with qualification | [Fresh bootstrap #2](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296944796), [#3](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296969809); earlier first POST 503 retained. Final checkout walkthrough pending. |
| ATM approval/decline, payment evidence and UI | PASS in recorded scope | [23 Nov operator record](09-operator-acceptance-2026-11-23-atm-history.md), terminal/SQL/log/React correlation; exact operator checkout SHA not supplied. |
| Independent maker/checker, signed actor rejection, fresh ISO under approved policy, unchanged earlier payment, audit | PASS in recorded automated scope | [Unified real-service run #45615782554](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45615782554), sequence documented in [testing guide](../../testing/README.md). Not a claim of human non-repudiation or production identity. |
| Frontend audit | Latest recorded audit PASS | [#45012257077](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45012257077) at 0f074290: zero vulnerabilities; [Spec 16 #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573) also passed audit. Historical five HIGH findings retained; no waiver. |
| Spec 15 HTTP fraud preflight | PASS | [#45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), SHA 33727d2d, 1180 requests, 9.91 RPS, zero failures, p95 110ms, p99 130ms, resource gate PASS. Not ISO TPS or payment recovery load. |
| Spec 16 synthetic browser contracts | CLOSED / PASS | [#45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573), SHA efe9e8a12ce4dedbdb82c9c12d43f530495ef6f3, 24/24 across seven SDK invocations; [Spec 16](../../specs/16-browserstack-compatibility-acceptance.md). Not live identity or ISO. |
| TC-09-013 | **CLOSED/PASS — explicitly bounded synthetic scope** | REV-05–07 and combined crash/replay gate verified; see final closure record below. |
| TC-09-014 | OPEN / deferred | Payment operational acceptance remains separate. |
| TC-09-015 | OPERATOR PASS | Credential/bootstrap and lifecycle smoke only. |
| Assessor evidence and release | OPEN | [Screenshot bundle prepared separately](12-browserstack-authentic-screenshot-manifest.md) (PDF and original PNGs, not repository-hosted); verify assessor actually receives it. Final checkout provenance and owner release decision pending. |

## Next actions

1. Review Spec 09 case ledger and implementation before proposing code changes.
2. Confirm assessor walkthrough and evidence links at selected submission revision; preserve existing databases.
3. Attach authentic screenshots and verify binary evidence availability; distinguish catalogue exports from actual screenshots.
4. Obtain explicit owner release decision for the bounded local demo. Production and full Spec 09 closure remain NO GO/not established.

No new test execution, issue closure, security waiver or production certification is implied by this document. Evidence is revision-specific; selective skipped jobs are not passes.


## 25 November — focused Spec 09 gap assessment

[Bounded synthetic compensation authority contract](../../specs/09-synthetic-compensation-authority-contract.md) records proposed REV-01–07 (NOT RUN). TC-09-013 remains PARTIAL; TC-09-014 remains OPEN/deferred; TC-09-015 retains its operator PASS for credential/bootstrap and lifecycle smoke, not overall release signoff. No implementation or new execution; owner review required.


## Increment A verification checkpoint - 25 November 2026

[PR #112](https://github.com/smtandabuzo/fraud-rule-engine/pull/112), source SHA `b00d76d4468cb5bea844a541fa148986fde68495`: [CI #45660032028 attempt 2](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45660032028/job/139373686942) **SUCCESS**, isolated `SyntheticCompensationAuthorityIntegrationTest` **4/4 PASS**, payment module **126/126 PASS**. The first attempt failed in an unrelated Kafka Testcontainers startup (`/tmp/testcontainers_start.sh: Text file busy`) and was rerun without weakening any tests. REV-01–03 and the limited REV-04 test-only foundation have verified CI evidence on the PR branch; **Increment A is not fully accepted** until independent authenticated process, least-privilege database role, timeout and failure-boundary scenarios are implemented and tested. REV-05–07 remain NOT RUN; TC-09-013 remains PARTIAL. This checkpoint is more recent than the historical 'REV-01–07 NOT RUN' paragraph above and supersedes it only for the four foundation tests.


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


## 26 November — B1 checkpoint (PARTIAL)

[PR #117](https://github.com/smtandabuzo/fraud-rule-engine/pull/117) [CI 45684391137](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45684391137/job/139453094364): 132 payment tests, zero failures/errors/skips. B1-TC-001/003/007/008/009/011/012 PASS within framed HTTP test-double scope. [PR #118](https://github.com/smtandabuzo/fraud-rule-engine/pull/118) [CI 45759345562 retry](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45759345562/job/139707284315): 133 payment tests, zero failures/errors/skips; B1-TC-005/006/013/014 transport-only PASS. Initial change detection failure cause unconfirmed; retry succeeded. Merged at 2261efca454a29f81df2331c22aa7f4f3d01cfe3.

B1-TC-002/004/010 and payment-side unavailable outcome: new assertions pending CI. Exact v2 receipt storage and terminal replay checks pending CI; legacy digest/source projection retained for compatibility. No automatic migration of retained assessor database. Payment-side timeout, independent authority process integration (B1-TC-015), and B2 crash recovery remain outstanding. REV-04 payment boundary and REV-05–07 remain partial/not fully accepted; TC-09-013 remains PARTIAL. TC-09-014/015 unchanged. No production claims.

## 26 November — B1 independent-process and failure-boundary test extension (PENDING CI)

Following merged [PR #119](https://github.com/smtandabuzo/fraud-rule-engine/pull/119) (merge `542f2ae5825539081ac9773be32675f4b13d1089`; [CI run 45784931179](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45784931179/job/139789281251): 134/134 payment tests PASS), a separate B1-focused test change adds:

- **Payment-side timeout -> UNKNOWN:** authority receipt exceeds the 2s client deadline; verify correlated `0430/91`, zero terminal evidence, one submission and read-only subsequent inquiries.
- **PostgreSQL rollback fault:** temporarily rename the v2 receipt table in a **disposable Testcontainers database** to force an INSERT error after the legacy evidence insert; verify rollback prevents partial evidence/state update, restore the fixture table, then reconcile a valid receipt.
- **Independent-process boundary:** start `AuthorityProcess` in a separate Java process with a separately provisioned PostgreSQL container, restricted SELECT/INSERT role, bearer token and public Ed25519 key; submit via framed `0420/0430`, verify one authority effect, one local evidence pair, and two concurrent signed read-only inquiries without resubmission.
- **Stale-worker fencing:** reject UNKNOWN downgrades after terminal confirmation, retaining the established state.

These scenarios are **NOT YET CI-VERIFIED**. The existing Increment A evidence remains accepted; TC-09-013 and B1 remain PARTIAL until verified results are recorded. This is synthetic compensation, not issuer settlement. No retained assessor database migration, physical dispense, B2 crash/restart, or production key management is claimed.

## 26 November — B1 PR #120 verified execution (supersedes PENDING CI checkpoint above)

[PR #120](https://github.com/smtandabuzo/fraud-rule-engine/pull/120) tested head `a8976f0035fd01da5469012ec157a94de31ccb61` — [CI #45787317033, Build/Test job 139797345734](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45787317033/job/139797345734): **SUCCESS**. Payment module **135/135**, zero failures/errors/skips. `SyntheticAtmPaymentLoopbackListenerIntegrationTest` **11/11 PASS**; coverage gate met, Maven BUILD SUCCESS.

| Test evidence | Verified result | Limits |
| --- | --- | --- |
| Delayed authority response | PASS — timed-out receipt yields correlated `0430/91`, durable UNKNOWN and no local terminal evidence; only original submit is counted | Framed test-double timeout, not forced independent process crash |
| Receipt persistence SQL failure | PASS — disposable v2 receipt table made unavailable, previous evidence write rolled back; subsequent valid inquiry succeeds after fixture schema restoration | This is fault injection via table rename, not a production migration |
| Independent authority process | PASS — separate JVM and PostgreSQL authority database, authenticated loopback, pinned Ed25519 public key, correlated `0430/00` for CONFIRMED | Synthetic fixture process, not real issuer or settlement |
| Authority effect and payment evidence | PASS — one authority operation/effect and one local evidence digest plus full signed receipt | Checks row counts; no physical cash effect |
| Concurrent inquiries | PASS — two simultaneous read-only authority inquiries yield CONFIRMED, with no duplicate effect/evidence | Concurrent terminal replay; simultaneous competing *new* submissions are not asserted |
| Stale-terminal protection | PASS — UNKNOWN downgrade rejected after terminal reconciliation | Additional stale-worker crash/restart fencing remains B2 |

**B1 decision:** requested remaining B1 scenarios have passing CI at the identified test SHA. B1 implementation evidence is **PASS for this bounded synthetic test scope**; final B1 closure still requires owner review and PR merge confirmation. TC-09-013 remains **PARTIAL** because REV-05–07 payment-process crash/restart recovery is reserved for B2. TC-09-014 OPEN/deferred; TC-09-015 unchanged. This documentation-only update creates a new head that must also pass repository checks before merge. No retained assessor database was changed.


## 26 November — B1 final bounded synthetic acceptance closure

**Decision: CLOSED / PASS for Increment B1's bounded synthetic scope only.** [PR #120](https://github.com/smtandabuzo/fraud-rule-engine/pull/120) merged into `main` at `e1ea5f9d5d00d3de2b560d7986a928a82e3db430`; tested head `fec7d6d1cf447d9df90bbeb22fed28f3d21a4975` passed [CI #45790188520, Build/Test job 139807024574](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45790188520/job/139807024574). Payment integration module **135/135 PASS**, 0 failures/errors/skips; ATM loopback **11/11 PASS**; coverage gate and Maven build successful. Prior PR #117/#118/#119 evidence retained.

**Accepted B1 boundary:** separately authenticated authority JVM and disposable store, Ed25519-pinned signed receipt verification, correlated synthetic `0420/0430`, CONFIRMED/FAILED, fail-closed UNKNOWN after timeout/unavailable/invalid evidence, one authority effect and one local evidence pair, atomic local rollback after injected receipt persistence failure, read-only concurrent terminal inquiries and stale-token rejection. The atomic transaction diagram is retained in [authority contract](../../specs/09-synthetic-compensation-authority-contract.md) (relative link applies to spec ledger; use `../../specs/` from submission matrix).

**B2 remains OPEN:** REV-05–07 require **forced payment JVM termination after independent authority commit and before payment-side reconciliation**, fresh JVM read-only inquiry using the persisted operation ID, guarded one-time reconciliation, ISO terminal replay after lost acknowledgement, and crash fencing. Earlier `PaymentReversalJvmRestartIntegrationTest` covers death **after durable intent and before HMAC fixture reconciliation**, not the independent-authority post-commit crash window; it must not be cited as B2 acceptance. TC-09-013 remains **PARTIAL** until B2 is verified. TC-09-014 remains OPEN/deferred; TC-09-015 retains operator-only PASS. No issuer settlement, real cash dispense, production key management, physical ATM device integration or retained assessor database migration is asserted.

## 26 November — Increment B2 initial post-authority-commit JVM crash test (PENDING CI)

After [PR #120](https://github.com/smtandabuzo/fraud-rule-engine/pull/120) merged at `e1ea5f9d5d00d3de2b560d7986a928a82e3db430`, bounded **B1 is CLOSED / PASS** based on [CI run 45790188520, job 139807024574](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45790188520/job/139807024574) (**135/135** payment module, **11/11** listener suite, zero failures/errors/skips).

**B2 initial implementation, NOT YET CI-VERIFIED:** A test-only payment JVM registers a durable reversal attempt, sends one authenticated submission to the independent authority JVM, verifies the Ed25519 receipt, then writes `AUTHORITY_COMMITTED_LOCAL_PENDING` and deliberately does not reconcile. The parent confirms **one committed authority row and zero local evidence rows**, force-kills the payment JVM, then launches a **new payment JVM** to inquire using the original persisted attempt ID and reconcile. A second fresh JVM replays the terminal inquiry. Expected checks: operation token stable, one authority effect, one local digest/receipt pair, original payment-side state CONFIRMED, and no duplicate submission.

This specifically targets REV-05 (post-authority-commit/pre-local-confirmation crash) and the payment-side portion of REV-06. It is **not** the existing pre-authority-intent JVM fixture. Required independent CI evidence must precede PASS status. **REV-07 still OPEN:** real framed ISO `0420/0430` after this crash and lost response, plus duplicate terminal acknowledgement, have not yet been exercised with the B2 crash probe. Do not close TC-09-013 or claim full B2 acceptance. No real issuer, physical dispense, settlement, production keys, or retained assessor database modifications.


## 26 November — REV-07 framed ISO lost-acknowledgement replay (PENDING CI)

Following [PR #121](https://github.com/smtandabuzo/fraud-rule-engine/pull/121) merge `5b18e90f4992a078f30d07ca266da56d4839bade`, the source tested at `8b802120ab01bb8bf4c55eb852ad165377da3815` passed [CI #45793692320, job 139818886433](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45793692320/job/139818886433): authority process integration 6/6 PASS, payment module 136/136 PASS. This supplies bounded REV-05/06 payment-JVM force-kill/inquiry evidence; **REV-07 remained open**.

The focused REV-07 addition is a second test path in `SyntheticAtmPaymentLoopbackListenerIntegrationTest`, using a **real independent authority JVM and independent disposable PostgreSQL database**. It sends a framed synthetic `0420` over TCP, waits until the payment database is **durably CONFIRMED**, deliberately closes the client with unread `0430` (simulated lost acknowledgement), and replays the **same** `0420` twice. Expected assertions: two correlated `0430/00` acknowledgements matching DE90/RRN/STAN, stable terminal lifecycle version, same operation token, exactly one authority record/effect and exactly one local digest/signed-receipt pair, plus two concurrent inquiry-only replays. No second authority submission is permitted by the already-persisted attempt path.

**Status: NOT RUN / PENDING CI for new REV-07 assertion.** This test exercises a lost acknowledgement after a durable authority-confirmed payment-side terminal commit, but it is not yet a **combined forced payment-JVM crash plus lost-ack** exercise. Existing PR #121 separately covers the post-authority-commit/pre-local-commit crash and fresh-JVM recovery. Do not call full TC-09-013 closed before the scope review and successful CI, and do not infer production issuer/settlement/physical dispense or retained assessor DB migration.

## 26 November — TC-09-013 final combined post-commit crash/replay gate (historical pre-CI checkpoint)

Following [PR #122](https://github.com/smtandabuzo/fraud-rule-engine/pull/122) (merge `9bb2d5d66001187a2f706b1e4820b78fd456b75f`, [CI #45796593992](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45796593992/job/139828783029): **137/137 payment tests PASS**), REV-05/06/07 are separately verified. The remaining [authority contract](../../specs/09-synthetic-compensation-authority-contract.md) gate is payment-JVM **forced death after local terminal COMMIT but before ISO `0430` is written**, followed by replay in a separate new payment JVM.

New focused integration test `tc09013CombinedPostCommitPaymentJvmDeathBefore0430AndFreshIsoReplay` in `AuthorityProcessIntegrationTest` uses the existing **independent authenticated authority JVM** and separately provisioned **disposable payment PostgreSQL**. The parent records an original routed/authorized/failed-dispense payment, registers the stable reversal token, and establishes exactly one signed committed authority effect. A separate payment listener JVM receives real framed `0420`, performs authenticated read-only authority inquiry and local atomic reconciliation, then stops at a **test-only after-commit/before-response-write hook**; parent checks durable CONFIRMED and one evidence pair, forcibly kills that JVM, and confirms no acknowledgement arrived. A fresh payment listener JVM processes two identical framed `0420` requests, expected to return correlated `0430/00` with DE90/RRN/STAN preserved; verifies stable attempt token, fingerprint, original DE90, lifecycle version, single authority effect and single evidence/receipt pair. Normal constructors invoke a no-op hook and retain existing runtime behavior.

**New gate status: NOT RUN / PENDING CI**. Do not mark TC-09-013 closed until the exact test source passes CI and the executed assertions are inspected. If successful, TC-09-013 may be **CLOSED/PASS for this bounded synthetic scope only**, not production issuer settlement, physical dispense, production signing keys, migration of the retained assessor database, or closure of TC-09-014 (payment operational scope).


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


## 27 November — functional scope freeze

See the audience-neutral [current engineering acceptance summary](../../testing/current-acceptance.md). **OA-01B CLOSED/PASS — bounded synthetic process-local instrumentation (27 November 2026).** [PR #129](https://github.com/smtandabuzo/fraud-rule-engine/pull/129) merged at `4081ba164c7d1a796e6987f8eb92c707415f030d`; tested head `66e7e1b9767ac2f9634b36b66955c5dcb09d6ab3`, [CI #1231](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45837806276/job/139971318072): 143/143 payment tests, 15/15 listener tests, 7/7 independent authority tests, 2/2 metrics tests, 1/1 authority client test. The new authorization/replay fault-injection test asserts actual registry exceptions, ISO 00, unchanged durable outcome/version, one fraud and one issuer invocation. Authority-path telemetry failure remains helper-level coverage. No payment exporter, durable counters or TC-09-014 closure.

Release approval remains pending documentation, visual/screenshot distribution and reproducibility gates.
