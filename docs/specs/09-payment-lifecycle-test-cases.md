# Spec 09 — Payment Lifecycle, ATM V2 and Recovery Test Catalogue

**Scope:** Synthetic-only payment service. No real ATM, switch, issuer, ledger posting or cash dispensing. Requirements map to [Spec 09](09-payment-lifecycle-reversals-recovery.md). This catalogue distinguishes automated CI evidence from manually reported local executions.

| Test ID | Requirements | Scenario / executable | Expected acceptance | Latest status |
| --- | --- | --- | --- | --- |
| TC-09-001 | LIFE-09-02, 04, 10 | `AuthenticatedAtmFraudPaymentIntegrationTest.authenticatedHttpFraudOutcomeControlsDurableIsoResponsesAndReplay` | Framed ISO `0200/0210` + authenticated V2 HTTP **stub** + PostgreSQL; approved `00`, blocked `05`, unavailable `91`, persisted outcomes, replay without repeated stub/issuer calls | **CI VERIFIED** #691/#694; endpoint is a local test stub, not live fraud-service |
| TC-09-002 | LIFE-09-02, 10 | `AuthenticatedAtmFraudHttpClientTest` (3 cases) | Dedicated ATM V2 endpoint, trusted context and SYSTEM header; refuse merchant API, insecure nonlocal HTTP; unavailable transport is UNKNOWN | **CI VERIFIED** #691/#694/#753/#754; six ATM policy tests operator-local PASS, CI #754 Java SUCCESS |
| TC-09-003 | LIFE-09-02 | `AtmRuleAssessmentServiceTest` (6 cases) | ATM-specific rule selection and fail-closed validation; no merchant-only fields | **CI VERIFIED** #691/#694 |
| TC-09-004 | LIFE-09-02, 10 | `FraudServiceIntegrationTest.atmV2RealSpringControllerEnforcesSystemKeyAndNoMerchantFields` | Real Spring filters, V2 controller, role enforcement: no/invalid key `401`, RISK_MANAGER `403`, SYSTEM `200` with `ATM-V1`, bad country `400` | **CI VERIFIED** #694 |
| TC-09-005 | LIFE-09-02, 04 | Operator local: real fraud-service `POST /api/v2/atm/assessments` | Valid SYSTEM principal returns HTTP `200` and `ATM-V1` assessment; inspect verdict rather than assuming approval | **OPERATOR OBSERVED PASS** 2026-11-17, `APPROVED` |
| TC-09-006 | LIFE-09-01, 02, 04 | Operator local: persistent `SyntheticAtmLocalServerMain` + `SyntheticAtmLiveSmokeMain`; RRN `SYN000000901` | Separate process loopback `0200/0210`; `00`, durable `APPROVED` and issuer `00` in payment PostgreSQL | **OPERATOR OBSERVED PASS** 2026-11-17; fraud trace linkage NOT YET PROVEN |
| TC-09-007 | LIFE-09-05 | Operator local: rerun `SyntheticAtmLiveSmokeMain` with same RRN/STAN/terminal/amount while listener still running | Exact response `00` and stored result unchanged | **OPERATOR OBSERVED PASS** 2026-11-17; downstream call counts NOT independently proven |
| TC-09-008 | LIFE-09-04, 05, 09 | Operator local: stop and restart payment listener JVM, retain PostgreSQL; replay same `SYN000000901` | Previously committed response and issuer code recovered unchanged; downstream effects require separate evidence | **OPERATOR REPORTED PASS (response and persistence)** 2026-11-17, following instructed JVM restart; restart event and duplicate downstream-effect counts not independently logged |
| TC-09-009 | LIFE-09-02, 10 | Payment client sends opaque `X-Correlation-ID` UUID and fraud V2 controller logs UUID + verdict; execute fresh synthetic RRN `SYN000000904` and match both sides | Payment REQUEST and APPROVED plus fraud-service ATM-V1 APPROVED share identical UUID; no sensitive identifiers or key in published evidence | **CI VERIFIED (header transport)** #699; **OPERATOR OBSERVED PASS** 2026-11-17, exact correlation UUID matching and `payment-gateway` SYSTEM client; see evidence ledger. Smoke CLI's static `sourceFraudVerification=REQUIRES_SERVICE_TRACE` remains unchanged. |
| TC-09-010 | LIFE-09-02, 04 | Real ATM-V1 country rule BLOCKED using read-only preflight + `bash scripts/local-atm.sh run-blocked SYN000000905` (unique synthetic RRN) | Real fraud-controller BLOCKED with identical request UUID; ISO `0210/05`, persisted `DECLINED`, issuer code `NONE`, listener cleaned up | **OPERATOR OBSERVED PASS** 2026-11-17 at 11:56 SAST, including matching fraud-service client `payment-gateway` and empty post-run port 19090. **Qualification:** independent live issuer invocation count not instrumented; stub-backed PostgreSQL test checks issuer bypass. Dedicated scripts CI status unverified. |
| TC-09-011 | LIFE-09-02, 04 | Controlled local fraud-service outage via `SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES bash scripts/local-atm.sh run-unavailable <UNUSED_RRN>`; healthy listener first, stops only fraud-service, verifies `91`, restores original service | Fail closed: ISO `0210/91`, persisted `UNKNOWN`, issuer code `NONE`; authenticated HTTP `200` after restoration; port 19090 free | **OPERATOR OBSERVED PASS** 2026-11-17: runner reported successful 91/UNKNOWN check, Compose restarted fraud-service, authenticated recovery and independent `verify` HTTP `200`, no listener on 19090. **Evidence limit:** full verifier summary/private JVM log and independent live issuer-call count not supplied. Lightweight script CI #44062422356 PASS. |
| TC-09-012 | LIFE-09-05 | `bash scripts/local-atm.sh run-conflict SYN000000907`: approve original ISO `0200` amount 10000, then submit same terminal/RRN/STAN/DE7 with changed amount 11000 and verify original PostgreSQL record unchanged | Original ISO `0210/00`, durable `APPROVED`/issuer `00`; conflicting ISO `0210/91` (generic fail-closed, not distinct conflict reason); entire original DB snapshot unchanged; no false approval replay | **OPERATOR OBSERVED PASS** 2026-11-17 12:31 SAST: both Maven verifiers BUILD SUCCESS, `originalRecordUnchanged=true`, and empty port 19090 after run. Independent live downstream call count and exact-head Java CI **not verified**. |
| TC-09-013 | LIFE-09-06, 07, 09 | `bash scripts/local-atm.sh run-dispense-recovery SYN000000908`: real-service original ISO `00`; simulated dispense `FAILED`, durable reversal `PENDING`; format-only correlated `0420/DE90`; new verifier JVM reopens DB and rejects duplicate transition | Original `APPROVED`/issuer `00`; persisted `APPROVED/FAILED/PENDING`, valid DE90, no mutation after duplicate reversal attempt; no actual reversal advice/compensation | **MULTIPLE SYNTHETIC RECOVERY SLICES OPERATOR OBSERVED PASS** 2026-11-17 13:25 SAST: three verifier stages BUILD SUCCESS, `originalStateUnchanged=true`, `duplicateReversalRejected=true`. Initial Maven `-DskipTests` only compiled tests; subsequent **full local Maven payment module test suite PASSED 112/112 on 2026-11-17 at 13:46:50 SAST**, following correction of the pure-model assertion (operator supplied Maven summary; exact HEAD/CI run not supplied). Post-run port 19090 check was not provided. **OPERATOR-OBSERVED LOCAL JAVA PASS (2026-11-17 14:13:45 SAST):** real framed synthetic `0420` receives correlated `0430/91` only (unresolved, no compensation); new PostgreSQL/TCP duplicate-advice regression included in payment module **113/113 passing, 0 failures/errors/skips**. Exact checkout SHA and GitHub CI job remain unverified. **FULL TC-09-013 OPEN/PARTIAL**: later regression evidence confirms committed reversal-attempt registration, token-fenced UNKNOWN, signed *synthetic fixture* reconciliation and forced child-JVM restart; no externally authoritative reversal effect, successful live 0430 confirmation, or complete recovery-operations acceptance. |
| TC-09-014 | LIFE-09-08, 11 | Payment outbox/operability/latency under load | Committed event integrity, bounded unresolved states and reproducible p95/p99 evidence | **OPEN** |

| TC-09-015 | LIFE-09-02, 10 | `scripts/local-secrets.py` bootstrap/verify and `scripts/local-atm.sh run SYN000000904 00` | Protected stored key accepted HTTP 200; one-shot process starts, returns ISO `00`, persists approved result and cleans up listener | **OPERATOR OBSERVED PASS** 2026-11-17 (bootstrap, verify, smoke and no listener after run); independent dedicated script CI outcome **NOT YET CONFIRMED**. |

## Execution and evidence policy

- CI pass must include exact GitHub run ID, Java job, commit and non-skipped test count. A later documentation-only commit is not the tested application SHA.
- **OPERATOR OBSERVED PASS** means the user pasted an execution result from their local machine; it is not an independently captured GitHub Actions artifact.
- Neither `0210/00` nor `APPROVED` proves real cash dispense, ledger posting or issuer settlement.
- For all new local scenarios, use a **new synthetic RRN**, except intentional exact-identity replay.
- Log sanitized status only; never commit `API_KEY_PAYMENT_GATEWAY`, `SYNTHETIC_ATM_FRAUD_SYSTEM_KEY`, database passwords, card/customer identifiers or live transaction data.
- Record results in [Spec 09 Evidence](09-payment-lifecycle-test-evidence.md), and preserve outstanding blockers in [Release Audit](../release/2026-11-20-release-blockers.md).


## 17 November 2026 final acceptance reconciliation for 20 November synthetic milestone

**Source of evidence:** [Spec 09 evidence register](09-payment-lifecycle-test-evidence.md), verified CI #752–755, operator local payment Maven **117/117**, and [release gates](../release/2026-11-20-staging-gates.md). Historical rows above are retained for traceability; these reconciled classifications control the current *milestone*.

| Test | Milestone classification | Evidence and boundary |
| --- | --- | --- |
| TC-09-001–004 | **PASS for verified automated slices** | Authenticated test adapter/HTTP Spring policy/ISO persistence and replay; direct ATM policy CI #753–754; controller CI #755. A stubbed fraud server is not the operator's live fraud process. |
| TC-09-005–010 | **PASS / operator-observed where specified** | SYSTEM HTTP call, separate Java listener/ISO, durable replay, matched cross-service UUID, real country block ISO `05`. For TC-09-008 restart remains operator-reported with its earlier evidence qualification. |
| TC-09-011 | **PASS — operator-observed fault-injection slice** | Controlled fraud outage caused ISO `91`, durable UNKNOWN and successful service restoration. No independent issuer invocation counter. |
| TC-09-012 | **PASS — operator-observed conflict slice** | Same identity/different amount returned `91` and unchanged original approved row. |
| TC-09-013 | **PARTIAL / OPEN for full Spec 09** | Local JVM/payment regression evidence progressed to 117/117 and includes child-process force termination after committed PENDING reversal, restart/reopen, synthetic signed fixture reconciliation and duplicate fencing. Real listener's reversal advice remains **`0430/91`**; no independently authoritative compensation effect or live terminal reversal confirmation. **Milestone may showcase documented partial recovery as an explicit limitation; do not close full case.** |
| TC-09-014 | **OPEN / DEFERRED from local demonstration milestone** | Payment-owned outbox/operability/latency under load; no p95/p99, soak, end-to-end outbox or comprehensive operational acceptance evidence. The earlier *fraud-service Spec 05* outbox cannot by itself close *payment-owned* TC-09-014. |
| TC-09-015 | **PASS — operator-observed local credential and lifecycle smoke** | Protected credential store, SYSTEM HTTP 200, successful synthetic `0210/00`, durable record and listener cleanup. |
| ATM-V2-CONTROLLER | **PASS — Java CI #755** | Six dedicated MockMvc controller tests for 401/403/200/400, invalid correlation sanitization and valid UUID preservation at tested application SHA `352469ca7da0b97901837e0b6e31615296fc5cc6`. |

**Release interpretation:** a synthetic portfolio demonstration may be conditionally accepted with TC-09-013 and TC-09-014 explicitly *not* closed; **complete Spec 09 signoff remains pending**. Require an owner-reviewed final branch SHA and explicit release approval; draft PR #6 must not be merged automatically.


## 25 November — focused Spec 09 gap assessment

[Bounded synthetic compensation authority contract](09-synthetic-compensation-authority-contract.md) records proposed REV-01–07 (NOT RUN). TC-09-013 remains PARTIAL; TC-09-014 remains OPEN/deferred; TC-09-015 retains its operator PASS for credential/bootstrap and lifecycle smoke, not overall release signoff. No implementation or new execution; owner review required.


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

**Accepted B1 boundary:** separately authenticated authority JVM and disposable store, Ed25519-pinned signed receipt verification, correlated synthetic `0420/0430`, CONFIRMED/FAILED, fail-closed UNKNOWN after timeout/unavailable/invalid evidence, one authority effect and one local evidence pair, atomic local rollback after injected receipt persistence failure, read-only concurrent terminal inquiries and stale-token rejection. The atomic transaction diagram is retained in [authority contract](09-synthetic-compensation-authority-contract.md) (relative link applies to spec ledger; use `../../specs/` from submission matrix).

**B2 remains OPEN:** REV-05–07 require **forced payment JVM termination after independent authority commit and before payment-side reconciliation**, fresh JVM read-only inquiry using the persisted operation ID, guarded one-time reconciliation, ISO terminal replay after lost acknowledgement, and crash fencing. Earlier `PaymentReversalJvmRestartIntegrationTest` covers death **after durable intent and before HMAC fixture reconciliation**, not the independent-authority post-commit crash window; it must not be cited as B2 acceptance. TC-09-013 remains **PARTIAL** until B2 is verified. TC-09-014 remains OPEN/deferred; TC-09-015 retains operator-only PASS. No issuer settlement, real cash dispense, production key management, physical ATM device integration or retained assessor database migration is asserted.

## 26 November — Increment B2 initial post-authority-commit JVM crash test (PENDING CI)

After [PR #120](https://github.com/smtandabuzo/fraud-rule-engine/pull/120) merged at `e1ea5f9d5d00d3de2b560d7986a928a82e3db430`, bounded **B1 is CLOSED / PASS** based on [CI run 45790188520, job 139807024574](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45790188520/job/139807024574) (**135/135** payment module, **11/11** listener suite, zero failures/errors/skips).

**B2 initial implementation, NOT YET CI-VERIFIED:** A test-only payment JVM registers a durable reversal attempt, sends one authenticated submission to the independent authority JVM, verifies the Ed25519 receipt, then writes `AUTHORITY_COMMITTED_LOCAL_PENDING` and deliberately does not reconcile. The parent confirms **one committed authority row and zero local evidence rows**, force-kills the payment JVM, then launches a **new payment JVM** to inquire using the original persisted attempt ID and reconcile. A second fresh JVM replays the terminal inquiry. Expected checks: operation token stable, one authority effect, one local digest/receipt pair, original payment-side state CONFIRMED, and no duplicate submission.

This specifically targets REV-05 (post-authority-commit/pre-local-confirmation crash) and the payment-side portion of REV-06. It is **not** the existing pre-authority-intent JVM fixture. Required independent CI evidence must precede PASS status. **REV-07 still OPEN:** real framed ISO `0420/0430` after this crash and lost response, plus duplicate terminal acknowledgement, have not yet been exercised with the B2 crash probe. Do not close TC-09-013 or claim full B2 acceptance. No real issuer, physical dispense, settlement, production keys, or retained assessor database modifications.


## 26 November — REV-07 framed ISO lost-acknowledgement replay (PENDING CI)

Following [PR #121](https://github.com/smtandabuzo/fraud-rule-engine/pull/121) merge `5b18e90f4992a078f30d07ca266da56d4839bade`, the source tested at `8b802120ab01bb8bf4c55eb852ad165377da3815` passed [CI #45793692320, job 139818886433](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45793692320/job/139818886433): authority process integration 6/6 PASS, payment module 136/136 PASS. This supplies bounded REV-05/06 payment-JVM force-kill/inquiry evidence; **REV-07 remained open**.

The focused REV-07 addition is a second test path in `SyntheticAtmPaymentLoopbackListenerIntegrationTest`, using a **real independent authority JVM and independent disposable PostgreSQL database**. It sends a framed synthetic `0420` over TCP, waits until the payment database is **durably CONFIRMED**, deliberately closes the client with unread `0430` (simulated lost acknowledgement), and replays the **same** `0420` twice. Expected assertions: two correlated `0430/00` acknowledgements matching DE90/RRN/STAN, stable terminal lifecycle version, same operation token, exactly one authority record/effect and exactly one local digest/signed-receipt pair, plus two concurrent inquiry-only replays. No second authority submission is permitted by the already-persisted attempt path.

**Status: NOT RUN / PENDING CI for new REV-07 assertion.** This test exercises a lost acknowledgement after a durable authority-confirmed payment-side terminal commit, but it is not yet a **combined forced payment-JVM crash plus lost-ack** exercise. Existing PR #121 separately covers the post-authority-commit/pre-local-commit crash and fresh-JVM recovery. Do not call full TC-09-013 closed before the scope review and successful CI, and do not infer production issuer/settlement/physical dispense or retained assessor DB migration.

## 26 November 2026 — Final verified REV-05–07 integration evidence and remaining crash window

This entry **supersedes** historical B2 `PENDING CI` / `NOT RUN` notes above; those remain as audit history rather than current status.

| Requirement | Verification source | Actual result | Boundary |
| --- | --- | --- | --- |
| REV-05 — Independent authority committed; payment JVM forcibly terminated before local reconciliation | [PR #121](https://github.com/smtandabuzo/fraud-rule-engine/pull/121), merge `5b18e90f4992a078f30d07ca266da56d4839bade`; [CI #45793692320, job 139818886433](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45793692320/job/139818886433), tested head `8b802120ab01bb8bf4c55eb852ad165377da3815` | **PASS**: independently committed authority record=1, local evidence=0 before force-kill; persisted attempt remains PENDING | Disposable synthetic process and independent PostgreSQL fixture |
| REV-06 — Fresh JVM, signed inquiry, guarded once-only reconciliation | Same PR #121 CI | **PASS**: fresh JVM inquiry-only recovery to CONFIRMED, original token preserved, one authority effect, one local digest and complete signed receipt; second JVM inquiry is idempotent | No issuer settlement or physical cash operation |
| REV-07 — Framed `0420/0430`, lost response, replay after durable local confirmation | [PR #122](https://github.com/smtandabuzo/fraud-rule-engine/pull/122), merge `9bb2d5d66001187a2f706b1e4820b78fd456b75f`; [CI #45796593992, job 139828783029](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45796593992/job/139828783029), tested head `5cf883169b89f2971dd1cfcc2bc10a05baa25565` | **PASS**: payment commits CONFIRMED, original `0430` deliberately unread; two replayed `0420` requests return `0430/00`, correlate DE90/RRN/STAN, maintain lifecycle version; authority count/effect=1, local digest=1, complete receipt=1 | Client connection was dropped; **payment JVM was not force-killed at that response boundary** |

CI #45793692320 payment module **136/136 PASS**, authority-process suite **6/6 PASS**; CI #45796593992 payment module **137/137 PASS**, listener suite **12/12 PASS**. Both builds succeeded with zero payment failures/errors/skips and coverage gates passed. Skipped unrelated jobs are not passes.

**Decision — TC-09-013 remains PARTIAL / final bounded acceptance HOLD.** The [authority contract](09-synthetic-compensation-authority-contract.md) requires a second failure window: **payment JVM dies after its local terminal commit but before sending the response**. Separate tests for forced death before local commit (REV-05/06) and response loss without payment process death (REV-07) do not jointly prove this explicit crash-and-lost-acknowledgement scenario. One focused additional integration test is **REQUIRED to close that specified bounded crash/replay gate**, not an indefinite scope expansion. Expected evidence: confirm durable CONFIRMED and one local signed receipt; force-kill the response-owning payment JVM before `0430` is sent; fresh JVM accepts repeated framed `0420`, replies correlated `0430/00`, preserves payment version, attempt token, authority effect count and evidence cardinality. The test must use the same independent authenticated authority boundary and disposable stores, not an in-process simulation.

Even after that test, **full Spec 09 / production readiness is not implied**: TC-09-014 payment metrics/operability remains OPEN/deferred, and no production migration, genuine issuer settlement, cash dispense, production key management, physical ATM device protocol or end-to-end payment-switch certification is in scope. TC-09-015's earlier operator smoke PASS remains separately qualified.
