# Spec 09 — Payment Lifecycle, ATM V2 and Recovery Test Evidence

This ledger maps to [Spec 09 test cases](09-payment-lifecycle-test-cases.md) and requirements in [the specification](09-payment-lifecycle-reversals-recovery.md).

**Evidence categories:** **CI VERIFIED** = independently inspected GitHub Actions job and Maven result. **OPERATOR OBSERVED** = operator pasted local console output; not a captured CI artifact. **OPEN** = not yet proven. Scope is synthetic, diagnostic only; no actual issuer, funds posting, ATM hardware or dispensing.

## CI evidence — exact tested commits

| Run | Tested source | Job / result | Supported cases |
| --- | --- | --- | --- |
| [#691](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43925988849) | `3a3faa9722391b8ac42f5cd0243f3d97f032b559` | Java `133505771390`, **SUCCESS**, payment module **109/109**, 0 failures/errors/skips; full Maven BUILD SUCCESS | TC-09-001, 002, 003. Authenticated HTTP transport is a **controlled stub**. |
| [#694](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44015383320) | `c0e650e81b644cec1924696c27bc44ea9d7487cd` | Java `133812011095`, **SUCCESS**, `FraudServiceIntegrationTest` **17/17**, payment module **109/109**, 0 failures/errors/skips; full Maven BUILD SUCCESS | TC-09-001 through 004, including actual Spring ATM V2 API-key role enforcement. |

In #694: `FraudServiceIntegrationTest.atmV2RealSpringControllerEnforcesSystemKeyAndNoMerchantFields` checks missing/invalid key **401**, non-SYSTEM RISK_MANAGER key **403**, valid SYSTEM key **200**, invalid trusted country **400**. It starts Spring in an isolated CI integration environment; it is **not** evidence that the user's payment JVM reached a deployed fraud-service.

## Local execution — operator-reported on 17 November 2026

| Case | Observed evidence | Result | Limitations |
| --- | --- | --- | --- |
| Environment prerequisite | `fraud-payment-demo-payment-demo-db-1` healthy on `127.0.0.1:5434`; original named volume `fraud-rule-engine_payment-demo-data` mounted; `psql` showed `payment_demo / payment_demo`. Root fraud-service and API Gateway healthy, gateway health `{"status":"UP"}`. | **PASS — OPERATOR OBSERVED** | Runtime health only, not end-to-end policy provenance. |
| TC-09-005 | Authorized `POST /api/v2/atm/assessments` returned HTTP `200` and `{"policyVersion":"ATM-V1","verdict":"APPROVED"}`. | **PASS — OPERATOR OBSERVED** | A separate direct API probe; not correlated to the subsequent ISO request. |
| TC-09-006 | Persistent process reported `syntheticPaymentMode=AUTHENTICATED_ATM_V2_LOCAL startup=LOOPBACK_ONLY port=19090 paymentReadiness=NOT_PRODUCTION`; separate smoke verifier reported `mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE`. Synthetic RRN `SYN000000901`. | **PASS — OPERATOR OBSERVED** | Separate JVM TCP, wire result and PostgreSQL assertion verified. Exact fraud-service call provenance still **OPEN**. |
| TC-09-007 | The operator reran the **same** verifier against the running listener, repeating `response=00 persistedAuthorization=APPROVED persistedIssuerCode=00`. | **PASS — OPERATOR OBSERVED** | Deterministic replay response/persistence demonstrated; no independent fraud or issuer invocation counters captured. |
| TC-09-008 | Following the instruction to stop/restart only the payment listener JVM, the operator supplied another `SyntheticAtmLiveSmokeMain` result for the same configured RRN `SYN000000901`: `mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE`. | **OPERATOR REPORTED PASS — response and persistent authorization** | The operator did not separately paste a restarted listener startup log or process identifier. Treat the restart as reported by the sequence, not independently proven; fraud/issuer call counts and fraud trace linkage remain OPEN. |
| TC-09-009 through 014 | No subsequent local evidence supplied. | **OPEN** | CI tests using test doubles do not close these live gates. |

## Procedure for the next execution: TC-09-008

1. Stop only the **persistent payment listener JVM** on port 19090 using Ctrl+C; leave PostgreSQL (5434), fraud-service and gateway running.
2. Restart `com.fraudengine.payment.lifecycle.SyntheticAtmLocalServerMain` from the same payment configuration and SYSTEM key.
3. Rerun `com.fraudengine.payment.lifecycle.SyntheticAtmLiveSmokeMain` with `SYNTHETIC_ATM_LIVE_RRN=SYN000000901` and `SYNTHETIC_ATM_EXPECTED_CODE=00`.
4. The verifier should report `response=00 persistedAuthorization=APPROVED persistedIssuerCode=00`. Record the actual result *after execution*. An identical wire/DB outcome supports persisted replay across restart; it does not, by itself, prove zero repeated fraud/issuer invocations.

## Evidence hygiene and limitations

- Never commit or paste actual API keys, passwords, customer/account identifiers, PAN/PIN or raw card-related ISO fields.
- Capture sanitized request correlation and source fraud-service tracing separately for **TC-09-009**; avoid assuming that an earlier direct API probe proves the origin of the later payment decision.
- Do not claim complete Spec 09: reversal/reconciliation, operator live BLOCKED/UNAVAILABLE, crash/restart proof, and staging remain open.
- Full release audit, including earlier failures and superseded runs: [Release Blocker Audit](../release/2026-11-20-release-blockers.md).


## TC-09-009 — sanitized ATM V2 trace correlation (pending CI and local execution)

- **Implementation committed, not runtime proven:** `AuthenticatedAtmFraudHttpClient` generates a fresh opaque UUID for each *new assessment* and sends `X-Correlation-ID`, logging only request UUID and resulting verdict/status (commit `07fee0f`). `AtmRuleAssessmentController` logs the same validated UUID and ATM-V1 verdict without the account, customer, amount, terminal, API key or raw ISO message; malformed supplied correlation IDs are replaced by a fresh UUID (commit `598f8dd`). `AuthenticatedAtmFraudHttpClientTest` asserts canonical UUID transport (commit `1b446dd`).
- **No direct transaction identity in logs:** Because correlation IDs are random and emitted only when a new assessment is made, read-only replay of the previously committed RRN does not establish new fraud-service provenance.
- **Owner acceptance procedure:** after exact-head CI succeeds and both the host payment JVM and fraud-service image are rebuilt/restarted with the committed code, use a **fresh** synthetic RRN (e.g. `SYN000000902`) with `SYNTHETIC_ATM_EXPECTED_CODE=00` only if the ATM policy still approves. Run the separate-process verifier. Compare the exact UUID in the payment JVM log line `atmFraudAssessment=REQUEST correlationId=<uuid>` with fraud-service logs from `docker compose -f docker-compose.yml logs --since=10m fraud-service` containing `atmFraudAssessment=APPROVED correlationId=<same-uuid> policyVersion=ATM-V1`. The payment client should also log `atmFraudAssessment=APPROVED correlationId=<same-uuid>`.
- **Do not upload raw logs** containing credentials or customer fields. Record only matching UUID (UUID itself can be omitted or redacted when summarizing), verdict, environment, source commits and sanitized verifier result. A matching identifier supports request/decision provenance but does not prove downstream issuer exactly-once execution.
- **Current status: OPEN** pending CI on updated code and operator's new-RRN cross-service trace. No existing historical smoke run is retroactively considered traced.

## CI #699 — opaque ATM V2 correlation verified (17 November 2026)

- [Run #699](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44033040824), Java job `133869320194`, code commit `1b446dd46c68ab2ba1d5bf26ac8208d56f9016e5`: **SUCCESS**; full Maven reactor **BUILD SUCCESS**.
- `FraudServiceIntegrationTest`: **17/17**, 0 failures/errors/skips. `AuthenticatedAtmFraudHttpClientTest`: **3/3**, 0 failures/errors/skips. `payment-integration-service`: **109/109**, 0 failures/errors/skips.
- Covered: payment client sends canonical opaque UUID via `X-Correlation-ID`; Spring ATM V2 controller compiles and runs alongside existing authentication and policy tests. **Not covered by this CI:** actual log matching between separately running payment JVM and fraud-service for a new ISO 0200 request.
- **TC-09-009 status:** CI VERIFIED for header transport; LOCAL CORRELATION PENDING. The owner must rebuild the fraud-service image and restart the payment JVM with the latest code and use an unused synthetic RRN; the persisted RRN `SYN000000901` does not cause another fraud assessment on replay.


## TC-09-009 local mismatch investigation — 17 November 2026

- Owner attempted **new** synthetic RRN `SYN000000902` with expected `00`; `SyntheticAtmLiveSmokeMain` failed at the response comparison with `IllegalStateException: Live ATM response differs from expected code`. The old verifier version did not print the actual DE39, so **actual code remains UNKNOWN**, not presumptively `91` or `05`.
- Owner confirmed a listener on `[::ffff:127.0.0.1]:19090`, both `fraud-service` (recreated recently) and `api-gateway` healthy, requested `RRN=SYN000000902` and expected `00`; no matching `atmFraudAssessment=` lines in fraud-service logs within the preceding 15 minutes and no matching gateway ERROR/WARN/429/500/503 lines. These facts alone **do not prove** that no HTTP request occurred or that the payment client was rebuilt.
- **Diagnosis priority:** inspect actual issuer DE39 and durable row; because pending/declined/unknown outcomes are committed, do **not** use this RRN as a new-transaction probe again. After obtaining actual DE39, use a fresh unused RRN and correlate only when both services' new code is confirmed loaded.
- Diagnostic improvement committed as `6d1f4ac`: failure exception now prints the **actual** returned synthetic ISO response code alongside expected code. **CI pending** for this new commit; no retrospective verification of the failed run.
- **Status TC-09-009: OPEN** pending actual response capture and new-RRN correlated trace; do not mark the unobserved case as PASS.


## TC-09-009 actual ISO DE39 confirmed — 17 November 2026

Following diagnostic code commit `6d1f4acc2d2a0044d6e7962733b1988d97cb57fb`, the owner reran the synthetic live smoke verifier for the already-used RRN `SYN000000902` with expected `00`. The operator-observed failure explicitly reported:

```text
java.lang.IllegalStateException: Live ATM response differs from expected code: expected=00 actual=91 (synthetic test; inspect persisted result and payment/fraud logs)
```

- **Observed:** ISO `0210` response field DE39 was `91` rather than the expected `00`. ATM TCP was reachable. This is an **unresolved/fail-closed** outcome for the intended approval test, not a successful TC-09-009 correlation test.
- **Not yet known:** exact persisted authorization for this payment, whether fraud HTTP was invoked on its *first* submission, whether the payment JVM actually loaded the updated UUID logger, and whether the live SYSTEM credential still authenticates after fraud-service container recreation. Replays can return the same stored `91` without re-assessment.
- **Next diagnostic gate:** query persisted authorization using `SYNTHETIC_ATM_EXPECTED_CODE=91` only as a **diagnostic assertion** if appropriate; inspect payment runtime's `atmFraudAssessment=` logs; validate live fraud endpoint with the same SYSTEM key via status-only curl; verify fresh-run process loaded correlation code. Then use a new unused synthetic RRN for live end-to-end trace.
- **Status:** TC-09-009 remains OPEN; original payment approval TC-09-006 and replay TC-09-007/008 evidence unchanged.


## TC-09-009 payment HTTP 401 root-cause evidence — 17 November 2026

The operator supplied additional sanitized payment JVM logs from 08:58:36 local time, confirming that the new payment HTTP client was actually running and had attempted a fraud assessment for a new ISO request:

```text
atmFraudAssessment=REQUEST correlationId=1817d8dc-1c96-43b8-92a8-233488e3be99
atmFraudAssessment=UNAVAILABLE correlationId=1817d8dc-1c96-43b8-92a8-233488e3be99 httpStatus=401
```

This directly diagnoses the previously observed RRN `SYN000000902` `0210/91`, durable `UNKNOWN`, issuer `NONE` as consistent with failure of authenticated HTTP assessment: the fraud endpoint or gateway returned **HTTP 401**. No successful fraud policy decision was returned; no approval should have been granted. The payment client had the new UUID correlation code loaded. **Exact source of the 401** (gateway vs fraud-service) and precise credential mismatch have not yet been independently demonstrated; a stale/mismatched SYSTEM key after fraud-service recreation is the main hypothesis. The seeded `payment-gateway` API key is not rotated automatically merely by changing the environment variable or recreating the container.

**Required next evidence:** make a status-only authenticated POST with the *same key exported in the payment JVM*; determine whether this is accepted. Provision the existing registered key or rotate it using the project's supported secure mechanism; do not expose a key in GitHub or logs. Restart payment JVM with correct exported key and use a new unused RRN (e.g. `SYN000000903`) to record a successful UUID-match between the payment and fraud-service logs. Retain RRN `SYN000000902` as an intentional negative-path observation; replay cannot heal its persisted `UNKNOWN` outcome. TC-09-009 remains **OPEN** until positive correlation.


## TC-09-009 RRN SYN000000903 approval attempt — 17 November 2026

After an operator reported a successful direct authenticated fraud-assessment probe (HTTP 200) using a corrected `SYNTHETIC_ATM_FRAUD_SYSTEM_KEY` in a shell, a new synthetic ISO test using `SYNTHETIC_ATM_LIVE_RRN=SYN000000903`, `SYNTHETIC_ATM_EXPECTED_CODE=00` failed at local time **09:34:05 +02:00**:

```text
java.lang.IllegalStateException: Live ATM response differs from expected code: expected=00 actual=91 (synthetic test; inspect persisted result and payment/fraud logs)
```

**Operator observed:** ATM listener returned ISO `91`; Maven exec goal exited with `BUILD FAILURE` because test expected `00`. The unrelated JVM `sun.misc.Unsafe` warning is not a payment failure. **Not established yet:** whether RRN `SYN000000903` is durably `UNKNOWN`, whether the running payment JVM actually restarted with the verified credential, or the matching payment/fraud service correlation logs. A direct curl HTTP 200 from a shell cannot establish the credential already held by a running JVM. **Keep TC-09-009 OPEN.** Investigate the runtime's `atmFraudAssessment=` lines before a fresh RRN `SYN000000904`; avoid retrying `903` for approval, as its result may already be durable.


## TC-09-009 RRN 903 correlated client-side HTTP 401 — 17 November 2026

The owner provided payment runtime logs from the fresh RRN `SYN000000903` test at **09:34:05 (+02:00)**:

```text
atmFraudAssessment=REQUEST correlationId=75228b28-70a6-4e6c-b687-8434a3857ce5
atmFraudAssessment=UNAVAILABLE correlationId=75228b28-70a6-4e6c-b687-8434a3857ce5 httpStatus=401
```

These logs demonstrate that the **updated** payment-side HTTP correlation code executed and that the HTTP destination rejected the payment runtime request with `401 Unauthorized`. That explains the `0210/91` wire result from `SYN000000903` and is consistent with fail-closed ATM authorization. A direct probe from a shell had returned `200` after the SYSTEM credential was corrected. **Hypothesis:** the persistent payment JVM was started earlier with a stale/different key. The currently running JVM environment has not been inspected or verified, so credential mismatch remains the leading hypothesis rather than an independently proven fact. No matching fraud-service log is expected for unauthorized traffic, as API-key filter rejects before controller execution; precise rejecting component (gateway vs fraud-service) has not been verified.

**Next action:** stop only the persistent payment JVM, validate HTTP `200` from the **exact same shell** using the exported `SYNTHETIC_ATM_FRAUD_SYSTEM_KEY`, then immediately start the persistent payment JVM in that shell. Do not overwrite the verified value from `API_KEY_PAYMENT_GATEWAY` again. Use new unused `SYN000000904` for the next live trace; `902` is durably UNKNOWN, `903` already received `91` and may also be persisted. The local positive fraud-service UUID match for TC-09-009 remains OPEN.


## TC-09-015 local credential bootstrap and automated smoke — implementation

- **Implemented** (NOT YET runtime accepted): `scripts/local-secrets.py` generates a non-production SYSTEM key for an explicitly confirmed empty API-key database, or adopts and validates a registered existing key via HTTP 200. It writes one protected, gitignored `.local/atm-secrets.env` file holding payment SYSTEM key and the existing payment-demo DB password; will not silently overwrite/rotate a persisted registered client. `adopt-system-key` validates a working replacement before swapping the local file.
- **Implemented**: `scripts/local-atm.sh` uses the same store for Compose fraud-service and JVM payment runtime, refuses startup if the actual registered SYSTEM key is rejected, and supplies separate `start`, `smoke` and one-shot `run <RRN> <ISO_CODE>` commands. `run` starts an owned listener, performs a bounded port-readiness check, invokes the existing separate-process ISO/PostgreSQL smoke verifier, and stops only the listener it started. Private logs stay under gitignored `.local/`, mode 0600.
- **Tests added**: `scripts/test_local_secrets.py` (existing-key adoption, permissions, no overwrite, invalid credential rejection) and dedicated lightweight workflow `.github/workflows/local-credential-check.yml` for `bash -n`, Python compile and unittest, separate from the main full Maven CI.
- **Acceptance status: OPEN** until the dedicated workflow has an independently inspected PASS and operator confirms `bootstrap`, `verify`, `run` with a NEW synthetic RRN and successful client-side + server-side matching UUID log correlation. No keys or database rows were mutated by the GitHub commits, and NO operator local scripts were executed by the assistant.
- **Manual gate**: first bootstrap requires the **actual existing** SYSTEM key already registered by fraud-service, plus the current payment-demo DB password. Key rotation of existing API principals must use `ApiKeyAdminService` and authorized ADMIN, not a new random env var. Do not reuse `SYN000000902` or `SYN000000903` to prove a new assessment.
- Runbook: [Local credential and automated ATM smoke](../../docs/release/2026-11-17-local-atm-credentials.md).


## TC-09-015 operator bootstrap and shell startup blocker — 17 November 2026

- Owner ran `python3 scripts/local-secrets.py bootstrap` and reported `Stored credentials in .local/atm-secrets.env (mode 0600); no credentials printed.` **OPERATOR OBSERVED PASS** for initial file creation, not yet HTTP validation of stored credential via the `verify` command.
- Next `bash scripts/local-atm.sh verify` failed immediately: `: invalid option name line 4: set: pipefail`. This is consistent with a carriage-return character on the Bash `set -euo pipefail` line in the owner's working tree; repository GitHub text appeared LF, so checkout/editor line-ending transformation is the leading cause, **not yet independently inspected on the host**.
- Added `.gitattributes` enforcing LF line endings for `*.sh` and `*.py` (commit `6538ae2`) and a CI LF guard in the dedicated credential workflow (commit `b824331`). Recommended targeted local normalization: `sed -i 's/\\r$//' scripts/local-atm.sh`, then `bash -n scripts/local-atm.sh` and `bash scripts/local-atm.sh verify`. Do not regenerate secrets or run bootstrap again.
- **TC-09-015 still OPEN** for verified check + running automated smoke. No code or CI success is implied solely by these changes.


## TC-09-015 local stored-key verification passed — 17 November 2026

After resolving the Bash line-ending issue locally, the owner executed:

```text
bash scripts/local-atm.sh verify
SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.
```

**OPERATOR OBSERVED PASS for local stored-credential verification:** `.local/atm-secrets.env` was previously provisioned with a 0600 file; the script successfully loaded the stored SYSTEM key and the real ATM V2 endpoint accepted it over the local gateway. No credential values were displayed or committed.

**Still OPEN for TC-09-015 full acceptance:** `bash scripts/local-atm.sh run SYN000000904 00` has not yet been operator executed and reported, so successful owned JVM startup, separate-process ISO 0200/0210, PostgreSQL decision and process cleanup via the wrapper remain unverified. TC-09-009 source-to-destination fraud trace matching remains OPEN independently. Existing port 19090 listener must be stopped before the one-shot run.


## TC-09-015 one-command ATM smoke — 17 November 2026

The operator executed the automated `bash scripts/local-atm.sh run SYN000000904 00` sequence after successfully verifying the stored SYSTEM credential via `bash scripts/local-atm.sh verify` (HTTP `200`) and reported the following output from the separate-process ATM verifier:

```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

**OPERATOR OBSERVED PASS:** automated local synthetic ATM ISO 0200/0210 transaction returned DE39 `00`; the separate-process verifier confirmed the matching `APPROVED` payment record and issuer response `00` in PostgreSQL using a fresh RRN `SYN000000904`. This supports successful provisioning reuse and the wrapper's invocation of the verifier. This **does not independently verify** the `run` wrapper's JVM termination/port cleanup after successful exit, or the exact fraud-service UUID provenance for the assessment. These remain separate evidence gates.

**Next evidence:** `ss -ltnp 'sport = :19090'` should show no listening process after the wrapper has returned; read the most recent protected `.local/atm-runtime.*.log` and match its `atmFraudAssessment=REQUEST` and `atmFraudAssessment=APPROVED` UUID with the same UUID in `docker compose -f docker-compose.yml logs --since=15m fraud-service`. Never paste or commit full log files or credentials. TC-09-009 remains OPEN until both sides match.


## TC-09-009 + TC-09-015 positive end-to-end correlated evidence — 17 November 2026

**Operator-observed positive acceptance, superseding earlier pending/failed attempts:** Following automated credential bootstrap/verification (HTTP 200), the operator executed one-shot `bash scripts/local-atm.sh run SYN000000904 00`, which returned `mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE`. The operator subsequently verified process cleanup with `ss -ltnp 'sport = :19090'` returning only the header line (no listener). Protected per-run payment-JVM log contained:

```text
atmFraudAssessment=REQUEST correlationId=53d9d377-61f4-4424-9b4f-d9139408e90c
atmFraudAssessment=APPROVED correlationId=53d9d377-61f4-4424-9b4f-d9139408e90c
```

Fraud-service Docker container logs independently showed a **matching exact UUID** with genuine authenticated SYSTEM client and ATM policy:

```text
atmFraudAssessment=APPROVED correlationId=53d9d377-61f4-4424-9b4f-d9139408e90c policyVersion=ATM-V1
clientName=payment-gateway
service=fraud-service
```

- **TC-09-009 OPERATOR OBSERVED PASS:** exact payment fraud-client request and approved response UUID appears on the real fraud-service controller decision, `ATM-V1`, client `payment-gateway`. No test double; no credential or synthetic account/customer identifiers copied into evidence. The smoke verifier's hard-coded `sourceFraudVerification=REQUIRES_SERVICE_TRACE` remains technically accurate by itself—the *independent log comparison* above completes the provenance check.
- **TC-09-015 OPERATOR OBSERVED PASS:** stored credential HTTP 200, one-shot external ATM `0210/00`, matching PostgreSQL `APPROVED`/`00`, and listener cleanup/no process listening on `19090` after completion.
- **Automation CI caveat:** independent dedicated credential-script workflow result not yet inspected here; keep **CI status unverified** even though operator acceptance passes. Historical `SYN000000902` and `SYN000000903` 401/fail-closed `91` runs remain recorded as diagnostic evidence and are not overwritten or silently converted to passes.
- **Scope limitations:** local synthetic-only proof. No real issuer posting, cash device dispensing, externally deployed payment service, production authorization readiness or exactly-once network side effects.


## TC-09-010 real-policy BLOCKED executable — implementation checkpoint

**2026-11-17 — implementation, not observed end-to-end PASS:**
- Inspected `AtmRuleAssessmentService`, `CountryBlocklistRule`, `RuleConfigSeeder`, `SyntheticAtmLocalServerMain`, `SyntheticPaymentAuthorizationOrchestrator`, `SyntheticAtmPaymentLoopbackListener`, and `AuthenticatedAtmFraudPaymentIntegrationTest`. The default enabled ATM-eligible `COUNTRY_BLOCKLIST` includes synthetic fixture country `NG`; the positive test context uses `ZA`. Actual database configuration takes precedence and can differ.
- Added `scripts/local-secrets.py verify-blocked`: non-mutating, authenticated live `POST /api/v2/atm/assessments` with an `NG` synthetic context; **requires** HTTP `200` with exact `{"policyVersion":"ATM-V1","verdict":"BLOCKED"}` before continuing. A mismatch aborts; no rule configuration, key or payment DB is changed. Added `scripts/local-atm.sh run-blocked <unused-rrn>`: preflights real policy, sets **trusted server-owned** synthetic ATM country to `NG`, and delegates to one-command `run <RRN> 05`. This uses live fraud-service, not an injected verdict.
- Added a hermetic Python unit test verifying outgoing `NG` fixture and fail-closed response mismatch. The dedicated `local-credential-check.yml` workflow already covers the script. **CI result for new commits remains uninspected; do not mark it passed.**
- The existing `AuthenticatedAtmFraudPaymentIntegrationTest` uses a controlled authenticated HTTP **stub** for BLOCKED and asserts `issuerCalls==1` across APPROVED/BLOCKED/UNAVAILABLE; this proves the implementation bypasses issuer resolution for blocked/unavailable *in that test*. `SyntheticPaymentAuthorizationOrchestrator` returns early on non-approved fraud. For **live** evidence, `persistedIssuerCode=NONE` is necessary but not by itself independent proof of zero issuer invocations.
- **Operator execution OPEN**: update checkout, keep root gateway/fraud and payment demo DB running, stop old listener, run `bash scripts/local-atm.sh verify-blocked` then `bash scripts/local-atm.sh run-blocked SYN000000905` **only if unused**; preserve separate process ISO `0210/05`, PostgreSQL `DECLINED`, no issuer response, listener cleanup and matching `BLOCKED` correlation UUIDs in payment/fraud-service logs. **TC-09-010 remains OPEN.**
- Runbook: [Local start/test/log guide §7](../release/2026-11-17-start-test-and-log-guide.md#7-tc-09-010--authenticated-real-policy-blocked-test). Nothing in this implementation authorises physical ATM or live financial execution.


## TC-09-010 operator blocked run — 17 November 2026 11:56 SAST

The operator independently executed a new real-policy synthetic ATM scenario with RRN `SYN000000905`, reporting:

```text
bash scripts/local-atm.sh verify-blocked
Real ATM-V1 fraud preflight: BLOCKED (synthetic country NG).
ss -ltnp 'sport = :19090'
State  Recv-Q  Send-Q  Local Address:Port  Peer Address:Port  Process
bash scripts/local-atm.sh run-blocked SYN000000905
Real ATM-V1 fraud preflight: BLOCKED (synthetic country NG).
SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.
Starting synthetic ATM listener; private runtime log: .local/atm-runtime.qtCNpkEA.log
Synthetic ATM listener ready; submitting new RRN=SYN000000905 expected=05
mode=SEPARATE_ATM_RUNTIME response=05 persistedAuthorization=DECLINED persistedIssuerCode=NONE sourceFraudVerification=REQUIRES_SERVICE_TRACE
BUILD SUCCESS
Finished at: 2026-11-17T11:56:51+02:00
```

The operator inspected the actual payment JVM log and reported:

```text
atmFraudAssessment=REQUEST correlationId=6a40f449-67d1-4070-9780-eea5d73601fa
atmFraudAssessment=BLOCKED correlationId=6a40f449-67d1-4070-9780-eea5d73601fa
```

**Operator-observed PASS (partial acceptance):** actual authenticated ATM-V1 `NG` synthetic fraud policy preflight returns `BLOCKED`, automated one-shot listener sends real synthetic `0200` and returns ISO `0210/05`, verifier reads durable `DECLINED` payment record and `NONE` issuer response, and the payment fraud client reports `BLOCKED` with matching request UUID. Java/Maven finished successfully; the JDK `sun.misc.Unsafe` deprecation warning is unrelated.

**TC-09-010 still OPEN for two independent evidence requirements:** (1) inspect fraud-service's actual `atmFraudAssessment=BLOCKED` controller log with exact UUID `6a40f449-67d1-4070-9780-eea5d73601fa`, policyVersion `ATM-V1` and authenticated client `payment-gateway`; (2) post-run `ss -ltnp 'sport = :19090'` must show no listener. The pre-run port check was empty, **not yet a post-run cleanup check**. No live independent issuer-invocation count has been captured; `NONE` issuer response and the controlled CI test's no-issuer assertion must not be portrayed as runtime call-count proof. Await these two outputs before closing operator acceptance. Script CI remains unverified for this change until inspected.


## TC-09-010 final matching fraud-controller trace and JVM cleanup — 17 November 2026

**Operator-observed local PASS (supersedes the prior pending final two gates):** the operator searched the actual `fraud-service` Compose logs for payment-side correlation UUID `6a40f449-67d1-4070-9780-eea5d73601fa`. The real service emitted:

```text
@timestamp=2026-11-17T09:56:51.461182831Z
message=atmFraudAssessment=BLOCKED correlationId=6a40f449-67d1-4070-9780-eea5d73601fa policyVersion=ATM-V1
logger_name=com.fraudengine.authorization.AtmRuleAssessmentController
clientName=payment-gateway
service=fraud-service
traceId=3f7c9b6b8a67a2ddb214a022d0eeca08
spanId=38eb3a399a3320c8
```

This exactly matches the **same request and BLOCKED UUID** already observed in the payment client's private `.local/atm-runtime.qtCNpkEA.log` in the preceding section. The prior `run-blocked SYN000000905` output recorded real-policy preflight `BLOCKED` (synthetic `NG` context), SYSTEM credential HTTP `200`, ISO response `05`, durable `DECLINED`, issuer code `NONE` and Maven `BUILD SUCCESS`. The operator's post-run `ss -ltnp 'sport = :19090'` showed a header only, **no remaining listener**. `09:56:51Z` corresponds to `11:56:51` SAST.

**TC-09-010: OPERATOR OBSERVED PASS for real fraud-service BLOCKED → synthetic ISO `0210/05` → durable DECLINED + cross-service UUID provenance + owned JVM cleanup.** Existing controlled HTTP + PostgreSQL integration test asserts issuer resolver was only called for an APPROVED outcome; `persistedIssuerCode=NONE` in this local run is **not** independently counted evidence of zero live issuer invocations. Dedicated script CI for this final head remains **not verified here**. This is not real issuer authorization, cash dispensing, or a production transaction.


## TC-09-011 controlled fraud-service outage runner — implementation checkpoint

**2026-11-17 — implementation, not yet operator-observed PASS:**
- Added `scripts/local-atm-unavailable.sh` and `bash scripts/local-atm.sh run-unavailable <UNUSED_RRN>`. The script requires `SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES` because the test **temporarily stops the real root-Compose fraud-service** and may affect other local fraud workflows. It acquires an exclusive local `flock`, refuses a previously stopped/nonexistent fraud-service or occupied port 19090, and validates stored SYSTEM credentials with a real preflight.
- Starts a new owned `SyntheticAtmLocalServerMain` while fraud-service is healthy and waits for loopback readiness; then uses `docker compose -f docker-compose.yml stop -t 10 fraud-service`, checks that the original fraud-service container actually stopped, and only then invokes `SyntheticAtmLiveSmokeMain` for a **fresh** synthetic RRN and expected ISO `91`. The verifier checks payment database `UNKNOWN` and **null issuer response**.
- A shell EXIT/INT/TERM cleanup handler attempts `docker compose -f docker-compose.yml start fraud-service` even when smoke fails, then waits for real authenticated HTTP `200` from the restored ATM V2 endpoint; it terminates only its own host listener and checks that port 19090 is free. It never runs `down`, `down -v`, volume pruning or database mutation. Restoration cannot be guaranteed after SIGKILL, host loss or daemon failure; user must manually inspect/recover in those cases.
- Dedicated `.github/workflows/local-credential-check.yml` has Bash syntax and line-ending checks covering new script. **No CI job outcome for these exact commits verified yet**, and no local outage/restore run was executed by the assistant.
- **TC-09-011 remains OPEN** pending real operator `run-unavailable` command outcome, wire `0210/91`, persisted `UNKNOWN`/issuer `NONE`, evidence of stopped original service, private payment runtime assessment correlation, clean loopback listener termination and authenticated fraud-service recovery. Unlike TC-09-009/010, a successfully stopped fraud-service should not produce an actual fraud-controller assessment for the same UUID during the outage.
- Previous `401` API-key diagnostic attempts (RRNs `SYN000000902`/`903`) are not a controlled dependency outage. Existing controlled HTTP stub/PostgreSQL integration tests assert issuer bypass for UNAVAILABLE but do not prove the live issuer invocation count.
- Runbook: [Local start/test/log guide §8](../release/2026-11-17-start-test-and-log-guide.md#8-tc-09-011--controlled-real-fraud-service-outage-and-automatic-recovery).


## TC-09-011 isolated script CI verification — run 44062422356

- [GitHub Actions local credential bootstrap checks run #44062422356](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44062422356), commit `07e1b81e16973e37a3fd9fa53201b73e3cd90c35`, **completed SUCCESS**; job `Credential scripts lint and unit tests` / ID `133967424328` **SUCCESS**.
- Independently inspected job steps: checkout PASS, `Syntax-check local shell and Python` PASS (includes `bash -n scripts/local-atm-unavailable.sh` and LF guard), and `Verify credential bootstrap failure and permissions logic` PASS. This is a dedicated lightweight script check, not a Java reactor verification.
- **Boundary:** passing CI validates syntax and the existing isolated credential-script tests only. It **does not simulate Docker container failure**, demonstrate that stopped fraud-service returns actual ISO `91`, prove durable `UNKNOWN`, or confirm cleanup/recovery on the operator's machine. **TC-09-011 remains OPEN for live local operator verification.**


## TC-09-011 operator controlled outage and recovery — 17 November 2026

**OPERATOR OBSERVED PASS; retains independent-evidence limitations.** After running the documented `run-unavailable` flow (using a fresh synthetic RRN as instructed), the operator pasted the final output from the runner:

```text
ISO 91 and durable UNKNOWN confirmed by independent payment smoke verifier; issuer code must be NONE.
Fraud-service restoration and authenticated recovery check will run in cleanup.
Restoring existing fraud-service container (no rebuild, no volume changes)...
[+] Running 6/6
Container fraud-rule-engine-kafka-1            Healthy
Container fraud-rule-engine-kafka-init-1       Exited
Container fraud-rule-engine-postgres-1         Healthy
Container fraud-rule-engine-redis-1            Healthy
Container fraud-rule-engine-schema-registry-1  Healthy
Container fraud-rule-engine-fraud-service-1    Started
Recovery verified: authenticated fraud-service ATM V2 endpoint HTTP 200.
```

The operator independently ran:

```text
bash scripts/local-atm.sh verify
ss -ltnp 'sport = :19090'
SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.
State  Recv-Q  Send-Q  Local Address:Port  Peer Address:Port  Process
```

**Supported conclusions:** the dedicated fault-injection runner advanced through its fail-closed ISO `91` / durable `UNKNOWN` payment smoke verification and cleanup; it restarted only fraud-service via Compose; core dependencies were reported healthy; both the runner and subsequent separate verify command reported a real authenticated HTTP `200`; no post-run ATM listener remained on port `19090`. This verifies the operator-local controlled service-outage/recovery workflow and its desired fail-closed outcome; unlike earlier credential `401` incidents, the runner intentionally stops fraud-service before sending ISO.

**Evidence limits:** the pasted excerpt begins after the initial `mode=SEPARATE_ATM_RUNTIME response=91 persistedAuthorization=UNKNOWN persistedIssuerCode=NONE` summary; that exact line, the private JVM `atmFraudAssessment=UNAVAILABLE` request log and a direct original-container stop-state diagnostic were not supplied independently. Those assertions are supported through the runner's control flow and its success messages, **not independently captured logs**. The operator did not provide the actual RRN from the command invocation in this message, so do not assert which RRN was executed based only on earlier suggested `SYN000000906`. Independent live issuer-invocation counting remains unavailable. CI #44062422356 validated script syntax and isolated tests but not a Docker outage. No funds, issuer integration or cash dispense involved.


## TC-09-012 one-command ISO changed-amount conflict — implementation checkpoint

**2026-11-17 — implementation only, local and latest Java CI acceptance pending:**

- Confirmed `SyntheticPaymentCommand.paymentId()` derives stable identity from `(terminalId, RRN, STAN, DE7)`, while `requestFingerprint()` adds amount/currency/processing code. `JdbcPaymentLifecycleRepository.createOrReplay()` rejects existing identities with differing fingerprints via `ConflictingRequestException`. The loopback adapter catches runtime conflicts and returns generic fail-closed ISO `0210/91`, **not a dedicated conflict reason code**. It must not replay an earlier `00` approval for changed amount.
- Added `SyntheticAtmConflictSmokeMain` for a separately running payment listener and **real PostgreSQL**. It requires an already-committed `APPROVED`/issuer `00` original for the chosen RRN (amount 10000), verifies the same `paymentId` and different fingerprint for amount 11000, submits a second synthetic `0200` with identical external identity and changed amount, expects `0210/91`, rereads the original DB snapshot, and asserts no change.
- Added `bash scripts/local-atm.sh run-conflict <UNUSED_RRN>`. The established one-shot runner first verifies the actual SYSTEM key, starts an owned localhost JVM listener, runs the standard approval smoke (`0210/00` + PostgreSQL `APPROVED`/issuer `00`) on fresh RRN, then invokes `SyntheticAtmConflictSmokeMain` **before stopping the same listener**. It retains private runtime logs, and its cleanup must leave port 19090 free.
- Added `SyntheticPaymentConflictIdentityTest` verifying same identity/different fingerprint for changed amount, and distinct payment ID for new RRN. Updated lightweight script CI to check `run-conflict` existence/syntax, but the Java tests still require exact-head Java CI. All tests use synthetic fixtures and retain existing volumes.
- **Local execution still OPEN**: use a genuinely unused 12-character RRN (example `SYN000000907` only if unused), run `bash scripts/local-atm.sh run-conflict SYN000000907`, and verify both CLI summaries plus empty post-run `ss -ltnp 'sport = :19090'`. Inspect the payment/fraud-service logs for unexpected extra fraud assessments; a generic `91` alone is insufficient evidence of identity conflict, so the immutable DB snapshot and distinct fingerprint are required.
- **Evidence boundaries:** The verifier's `reason=CONFLICT_INFERRED_FROM_PRESERVED_IDENTITY_AND_FINGERPRINT` is an inference from identity/fingerprint and immutable DB checks; it is not a dedicated HTTP/ISO conflict reason. No independent live downstream-call count was captured and no real issuer/ATM cash/settlement is involved.
- Runbook: [TC-09-012 conflict procedure](../release/2026-11-17-start-test-and-log-guide.md#9-tc-09-012--same-identity-changed-amount-conflict-automated).


## TC-09-012 actual same-identity conflict — operator result 2026-11-17

**OPERATOR OBSERVED PASS:** the operator ran `bash scripts/local-atm.sh run-conflict SYN000000907` against the existing running local fraud stack and an initially unoccupied synthetic ATM listener port `19090`. The script reported the shared SYSTEM credential accepted by the actual fraud-service with HTTP `200`, then started the owned ATM listener, tested both requests in the same listener process, and stopped it on exit.

**Original approval:**
```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
BUILD SUCCESS
Finished at: 2026-11-17T12:31:40+02:00
```

**Conflicting request (same terminal, RRN, STAN, DE7; different synthetic amount):**
```text
mode=SEPARATE_ATM_CONFLICT conflictResponse=91 originalAuthorization=APPROVED originalIssuerCode=00 originalAmountMinor=10000 conflictingAmountMinor=11000 originalRecordUnchanged=true reason=CONFLICT_INFERRED_FROM_PRESERVED_IDENTITY_AND_FINGERPRINT
BUILD SUCCESS
Finished at: 2026-11-17T12:31:41+02:00
```

**Process cleanup:** operator ran `ss -ltnp 'sport = :19090'` after completion and only the column headings appeared (no listening process). Both Maven invocations completed `BUILD SUCCESS`. The JDK Guava/Unsafe warnings are deprecation warnings, not test assertion failures.

**Supported conclusion:** the second synthetic ISO attempt with identical stable payment identity and altered amount failed closed with `0210/91` rather than replaying the initial `0210/00` approval. The dedicated Java verifier checked equal stable payment IDs, different request fingerprints, and exact unchanged original `RecordedAuthorization` snapshot in real PostgreSQL. This proves the local transaction's durable original was not overwritten.

**Limits:** `91` is generic fail-closed from the listener, not a distinct ISO conflict result; the dedicated reason string states an inference rather than a logged server-side conflict exception. The operator did not provide independently matched fraud-service controller logs or counted fraud/issuer invocation deltas for the second attempt. The lightweight shell workflow may pass but the **exact-head Java CI is not yet established here**. No real banking transaction, clearing, cash dispense or settlement was performed.


## TC-09-013 durable failed dispense / reversal intent — first integration slice

**2026-11-17: source implemented, local execution and exact-source Java CI initially pending.** The running Spec 09 ATM local TCP listener processes synthetic `0200/0210`; it does **not** yet execute `0420/0430` reversal advice or financial compensation. Earlier Spec 08 `AtmSimulationReversalFactory` and `AtmDispenseFailureReversalClient` implement format and acknowledgement-verification behavior only. **An `0430/00` is not durable reversal completion.**

- Added `SyntheticAtmDispenseRecoverySmokeMain` with `stage` and `verify` modes. Uses the previously confirmed real-fraud-service `0210/00` approved original from a new RRN; reads the isolated payment PostgreSQL record and refuses non-`APPROVED` or incorrect issuer code.
- `stage` models **simulated** dispense `NOT_STARTED→PENDING→FAILED` and durable reversal intent `NOT_REQUIRED→PENDING`, using the existing CAS-checked `SyntheticPaymentCommandService`. It separately validates original synthetic reversal advice `0420` / DE90 constructed from original MTI, STAN, DE7, and explicitly provided trusted synthetic acquiring/forwarding institution identifiers. **No advice is transmitted and no funds are compensated.**
- `verify` runs in a **separate Maven Java verifier JVM** using a new `JdbcPaymentLifecycleRepository` instance and new database connection(s), reopens the committed `APPROVED/FAILED/PENDING` record, rejects a duplicate `beginReversal` transition and confirms the row did not change. This establishes **restart-read persistence** if it passes, **not actual host ATM JVM termination/restart or process crash recovery**.
- Added `bash scripts/local-atm.sh run-dispense-recovery <UNUSED_RRN>` to reuse protected SYSTEM credentials, start an owned local ATM server JVM, verify real-service ISO approval, run two separate Java verifier stages, and clean up the listener. `SyntheticPaymentLifecycleTest.tc09013PendingReversalSurvivesModelReconstructionAndForbidsDoubleCompensationIntent` is a focused state-machine unit regression.
- **Operator and exact-head Java CI pending**; neither a passing legacy CI nor original approval smoke is evidence of this new code. Expected operator command `bash scripts/local-atm.sh run-dispense-recovery SYN000000908` **only if unused**. Report all three result lines, the private log's original fraud-service UUID if useful, and post-run no listener at 19090.
- Remaining full TC-09-013 acceptance: authenticated `0420/0430` business path, atomic original-message/DE90 correlation with retained trusted route, persistent reversal attempt/deduplication, concurrent duplicate fencing, failure/timeout/reconciliation and actual restart/crash recovery. **Full TC-09-013 remains OPEN/PARTIAL even after this narrow slice passes.**
- Detailed guide: [TC-09-013 operator workflow](../release/2026-11-17-start-test-and-log-guide.md#10-tc-09-013--durable-simulated-dispense-failure-and-reversal-intent-recovery-partial).


## TC-09-013 lightweight script CI — run 44068078268

- [Local credential bootstrap checks #44068078268](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44068078268) completed **SUCCESS** on commit `9a9e8699b58e1129c838ab35c70302830571456e`. This verifies the lightweight Bash/script check as configured, not a successful Java compiler run or live synthetic dispense/reversal execution.
- **Still required:** compile and test the new `SyntheticAtmDispenseRecoverySmokeMain` against the Java reactor, run the local `run-dispense-recovery` integration flow, capture all three distinct summaries and post-run loopback cleanup. Even if those pass, full TC-09-013 remains partial until actual synthetic reversal advice, response, durable effects and recovery are implemented and verified.


## TC-09-013 first slice — operator 2026-11-17 13:25 SAST

**OPERATOR OBSERVED PASS FOR FIRST DURABLE DISPENSE/REVERSAL-INTENT SLICE, NOT FULL TC-09-013 ACCEPTANCE.** Operator pasted local terminal output from `git pull --ff-only`, Java 25/Maven build, and `bash scripts/local-atm.sh run-dispense-recovery SYN000000908`.

- Checkout advanced `7c5b850..0a3d759`. Local Maven reactor `mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress` **BUILD SUCCESS** at 2026-11-17 13:25:19 SAST; payment module **21 source files compiled and 24 test source files compiled**, but **unit tests were SKIPPED** (`-DskipTests`). The JDK `sun.misc.Unsafe` warnings are nonfatal deprecations.
- Runner reported authenticated SYSTEM HTTP `200`, owned ATM listener ready, private log `.local/atm-runtime.yLHtAewh.log`, and original RRN `SYN000000908`:
  ```text
  mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
  BUILD SUCCESS (2026-11-17T13:25:54+02:00)
  ```
- Stage verifier observed durable failed simulated dispense and reversal intent, validating format-only `0420/DE90`:
  ```text
  mode=DISPENSE_REVERSAL_STAGE authorization=APPROVED dispense=FAILED reversal=PENDING de90Correlation=VALID reversalAdvice=FORMAT_ONLY financialEffect=NONE
  BUILD SUCCESS (2026-11-17T13:25:55+02:00)
  ```
- Separate Java verifier JVM reopened PostgreSQL and reported persisted unresolved reversal intent, unchanged source state and duplicate reversal-intent rejection:
  ```text
  mode=DISPENSE_REVERSAL_RESTART_READ authorization=APPROVED dispense=FAILED reversal=PENDING originalStateUnchanged=true duplicateReversalRejected=true de90Correlation=VALID reversalAdvice=NOT_SENT compensation=NOT_EXECUTED
  BUILD SUCCESS (2026-11-17T13:25:56+02:00)
  ```
- The operator showed port `19090` **empty before** the run; the pasted output did not include a separate **post-run** `ss -ltnp` check or fraud-service UUID comparison. The `Completed` runner line indicates the script reached its end, but no independent post-run listener diagnostic was supplied. No separate Java unit test/CI outcome for this source was verified. User's untracked `.venv/`, `node_modules/`, `package.json` and `package-lock.json` were visible in `git status`; they were **not committed by this work**.
- **Scoped conclusion:** real-fraud-service-original ISO `0210/00`, durable `APPROVED`, simulated dispense `FAILED`, durable reversal `PENDING`, correct **format-only** DE90, separate-JVM read-back and duplicate domain-transition rejection observed PASS. **No reversal advice was transmitted; no `0430` was processed; no financial compensation or physical cash dispense occurred.** A separate JVM verifier is not proof of crash-restart recovery of the payment listener.
- Full TC-09-013 remains **OPEN/PARTIAL**: implement authenticated `0420/0430` live business path, trusted persisted routing/DE90 correlation, durable once-only compensation/duplicate fencing, controlled failures/reconciliation and genuine process crash/restart acceptance.


## TC-09-013 full local Maven test run — failing assertion and correction (2026-11-17)

Operator supplied complete local output for `mvn -pl payment-integration-service -am test -B --no-transfer-progress` on 17 November 2026, finishing **13:35:39 SAST**:

- `transaction-service`: **80 tests, 0 failures/errors, 1 skipped**.
- `payment-integration-service`: **112 tests, 1 failure, 0 errors, 0 skipped**; Docker/Testcontainers initialized successfully and PostgreSQL-backed suites ran. Maven reactor **BUILD FAILURE**.
- The single failed assertion was `SyntheticPaymentLifecycleTest.tc09013PendingReversalSurvivesModelReconstructionAndForbidsDoubleCompensationIntent` at line 77: `Expected java.lang.IllegalStateException to be thrown, but nothing was thrown.`
- Root cause: test incorrectly demanded that `reversal=PENDING` `resolveReversal(CONFIRMED)` throw. Existing `SyntheticPaymentLifecycle.resolveReversal` **permits** the transition `PENDING→CONFIRMED` as a pure state-machine operation; earlier `tc09006FailedDispenseCanBeginOneReversalAndKeepsUnknownUnresolved` already exercises that permitted transition. **No evidence of an observed reversal compensation event**.
- Corrected test in commit `a085286bbb39f6d774add7bff1eb5c6aaa688434`: assert duplicate `beginReversal` rejection, assert `PENDING→CONFIRMED` is a valid *pure model* transition while the original immutable PENDING record remains unchanged, and assert a second confirmation/intent after CONFIRMED is rejected. **This does not authorize application code to infer financially confirmed reversal from an untrusted `0430`**.
- **New exact-head Maven/Java test rerun required** before declaring the corrected suite PASS. The previously observed successful operator `run-dispense-recovery SYN000000908` only verifies the narrower durable `APPROVED/FAILED/PENDING` intent slice; full TC-09-013 reversal integration remains **OPEN/PARTIAL**. No live financial reversal was attempted.


## TC-09-013 corrected full local Java regression — operator confirmed PASS (2026-11-17 13:46:50 SAST)

The operator supplied the completed Maven reactor output after the incorrect pure-model assertion was corrected in commit `a085286bbb39f6d774add7bff1eb5c6aaa688434`:

- Command context: local full payment reactor test execution (prior command: `mvn -pl payment-integration-service -am test -B --no-transfer-progress`).
- `SyntheticOwnedRoutingAuthorizationIntegrationTest`: **4 tests, 0 failures/errors/skips** (5.537 s).
- `payment-integration-service` module: **112 tests, 0 failures, 0 errors, 0 skipped**.
- Reactor modules `fraud-common`, `transaction-service`, and `payment-integration-service`: **SUCCESS**; reactor **BUILD SUCCESS**; elapsed 02:22 min; completion **2026-11-17T13:46:50+02:00**.
- **Evidence classification: OPERATOR OBSERVED LOCAL PASS**. The pasted excerpt does not identify the exact checkout HEAD SHA or a GitHub Actions run/job, and does not reproduce the complete transaction-service test summary. Do not reclassify this as exact-head CI VERIFIED or infer a full production deployment.
- This result **resolves the 112-test regression failure** documented above. It **does not** close full TC-09-013: actual authenticated `0420/0430` exchange, trusted original-message lookup and durable once-only synthetic compensation, concurrent duplicate/recovery fencing, unresolved outcome reconciliation and real payment listener process crash/restart acceptance remain OPEN/PARTIAL.

## TC-09-013 incremental live reversal ingress — SOURCE COMMITTED, TEST EXECUTION PENDING

- Implementation commit `044d06f` introduces a loopback `0420` branch in `SyntheticAtmPaymentLoopbackListener`. It validates original identity and the preserved trusted routing snapshot and replies with correlated synthetic `0430/91` (unresolved). It neither records a new reversal attempt nor performs compensation.
- Test commit `8aa36e0` adds `tc09013ReversalAdviceReturnsUnresolved0430WithoutChangingDurableIntent`: real TCP framing with PostgreSQL/Testcontainers; after approved original and durable dispense FAILED / reversal PENDING, sends the same 0420 twice, expects 0430/91 and no change to the committed pending intent or repeat fraud/issuer calls.
- **NOT VERIFIED:** CI and local Maven have not yet executed this new test. Expected payment-module count is **113** if all prior 112 execute and the new test runs; exact-head source and test result must be observed.
- **Not TC-09-013 closure:** the response is deliberately UNKNOWN/91, not a successful 0430 compensation acknowledgement. A durable reversal-attempt ledger, authenticated institution provenance, once-only simulated compensation, failure reconciliation, crash/restart and operational proof remain outstanding. Do not present an unresolved 0430/91 as reversal success.


## TC-09-013 local 113-test verification — 17 November 2026 14:13:45 SAST

Operator pasted the local Maven reactor result after the fail-closed reversal ingress and TCP/PostgreSQL regression commits (`044d06f`, `8aa36e0`):

- `payment-integration-service`: **113 tests, 0 failures, 0 errors, 0 skipped**.
- `fraud-common`, `transaction-service`, `payment-integration-service`: **SUCCESS**; Maven reactor **BUILD SUCCESS**.
- Elapsed: **02:17 min**; finished `2026-11-17T14:13:45+02:00`.
- **Classification: OPERATOR OBSERVED LOCAL PASS.** Operator excerpt omitted exact HEAD SHA and a matching GitHub Actions workflow/job ID; the report confirms the Maven summary, not a production deployment or independent CI certification.
- **Coverage boundary:** the added regression exercises repeated framed `0420` / correlated `0430/91`, confirms committed `reversal=PENDING` is not mutated, and guards against extra synthetic fraud/issuer calls in an isolated integration fixture. The code deliberately does not acknowledge successful reversal. Durable reversal attempt ownership, compensation state/once-only semantics, authoritative reconciliation, genuine process termination/restart, and Spec 10 security remain incomplete. TC-09-013 **PARTIAL**.


## LIFE-09-07 — durable reversal-attempt registration foundation (new code, verification pending)

- Review/test PostgreSQL schema adds `payment_reversal_attempt`, keyed by `payment_id` with unique attempt token, immutable request fingerprint, original DE90 and status PENDING; not a deployed migration.
- New `JdbcPaymentReversalAttemptRepository.register` locks the committed approved payment, requires dispense FAILED and reversal PENDING, matches original payment fields and request fingerprint, and requires caller-provided trusted acquiring/forwarding identifiers to match DE90. The single transaction inserts or returns the existing once-only attempt; conflicting identities/DE90 fail closed.
- Extended `tc09013ReversalAdviceReturnsUnresolved0430WithoutChangingDurableIntent` with first registration, exact replay, concurrent registration, institution-ID mismatch and unchanged state assertions. The listener's `0420` branch is **not yet wired** to this repository: it still returns unresolved `0430/91` with no compensation. This test exercises repository registration directly after staging, not complete wire-to-DB orchestration.
- **NEW CODE UNVERIFIED**. Prior operator-observed payment-module result was 113/113 on 2026-11-17 14:13:45 SAST, before these commits. Expected payment module remains 113 tests (existing method expanded), subject to full Maven/Testcontainers execution.
- No CONFIRMED write API, external compensation call, outcome-reconciliation authority, restart takeover or production database migration. Full TC-09-013 and P0-04 remain **OPEN/PARTIAL**.


## LIFE-09-07 local test compilation failure and correction — 2026-11-17 14:22 SAST

- Operator updated branch through `4c8599e` and ran `mvn -pl payment-integration-service -am test -B --no-transfer-progress`. `transaction-service` completed **80 tests, 0 failures/errors, 1 skipped** (the skipped case is `TransactionReceivedBrokerVerificationTest`).
- The payment module compiled **22 main Java files**, but `testCompile` **FAILED** before executing payment tests. Java compiler reported `SyntheticAtmPaymentLoopbackListenerIntegrationTest.java:245`: last `attempts.register(command, advice.fields().get(90))` call had only two arguments, while the API now requires a third `SyntheticInstitutionIds` argument.
- Corrected the final replay assertion in commit `f9014ec2163a3fb9a7805ab013da5e389914e25b` to pass `trustedInstitutions`. This is a test-compilation correction only; no payment runtime behavior changed.
- **VERIFICATION PENDING**: no claim of 113 passing payment tests on the new reversal-attempt implementation until a subsequent full Maven run executes successfully. Retain previous 113/113 local PASS as the prior baseline only.


## LIFE-09-07 corrected local Maven regression PASS — 2026-11-17 14:31:06 SAST

- Operator reported successful rerun of the payment reactor after correcting the missing trusted institution argument (`f9014ec`).
- `payment-integration-service`: **113 tests, 0 failures, 0 errors, 0 skipped**. Full Maven reactor `fraud-rule-engine`, `fraud-common`, `transaction-service`, `payment-integration-service`: **SUCCESS / BUILD SUCCESS**.
- Total elapsed **03:15 min**; Maven finished `2026-11-17T14:31:06+02:00`.
- **Classification: OPERATOR OBSERVED LOCAL PASS**, not an independently inspected GitHub Actions job. Supplied summary does not contain exact checked-out commit SHA or per-test output, so do not infer exact-head CI verification. This resolves the prior testCompile error; new reversal-attempt repository changes now compile and the payment-module test suite reports green.
- **Full TC-09-013 stays OPEN/PARTIAL**: registration is exercised by PostgreSQL regression but not wired to live 0420 ingress; 0430 response remains fail-closed 91; no executed/confirmed synthetic compensation, source-of-truth reconciliation, genuine process-restart recovery or production schema migration.


## TC-09-013 — live 0420 to durable attempt registration (source committed; verification pending)

- Opt-in `SyntheticAtmPaymentLoopbackListener` constructor now accepts `JdbcPaymentReversalAttemptRepository` and trusted server-side synthetic institution lookup. On strictly correlated `0420`, verifies captured original route and registers the once-only attempt transactionally. It **still always returns `0430/91`**: registration is not compensation.
- The owned `SyntheticAtmLocalServerMain` now enables this constructor for configured loopback ATM V2; synthetic acquiring/forwarding 11-digit identifiers can be set by `SYNTHETIC_ATM_ACQUIRING_ID` / `SYNTHETIC_ATM_FORWARDING_ID` (defaults `00000000001` / `00000000002` for the demo). This server configuration is not proof of peer authentication or a production migration.
- Updated the existing PostgreSQL/real-TCP test to assert **no attempt before first wire `0420`**, then one PENDING attempt created via listener, identical token on repeated wire `0420`, unchanged lifecycle, no repeated fraud/issuer calls, and concurrency/DE90 conflict safety. Read-only `find` added to attempt repository; listener dependency fields immutable and partial wiring rejected.
- Source commits: `f46bd34`, `606fba2`, `3c6d8fb`, `15b9e6d`, `b41e9cd`. **NEW CODE NOT YET COMPILED/TESTED.** The 113/113 operator PASS at 14:31 SAST predates these changes. Expected payment module count remains 113 if existing tests execute; exact-head source/CI verification required.
- **Runtime schema gate:** Existing local payment PostgreSQL deployments created before `payment_reversal_attempt` was added must receive the reviewed `CREATE TABLE` change before the wire scenario; automated CI/Testcontainers initializes review DDL from scratch. No live money movement, successful compensation, UNKNOWN reconciliation or real switch/device support.


## TC-09-013 live TCP-to-JDBC reversal registration — local regression PASS (2026-11-17 14:40:58 SAST)

The operator provided the completed local Maven reactor summary after the live `0420` → durable attempt registration integration changes (source commits `f46bd34`, `606fba2`, `3c6d8fb`, `15b9e6d`, `b41e9cd`):

- `payment-integration-service`: **113 tests, 0 failures, 0 errors, 0 skipped**.
- Reactor modules `fraud-rule-engine`, `fraud-common`, `transaction-service` and `payment-integration-service`: **SUCCESS**, with final **BUILD SUCCESS**.
- Total elapsed **03:18 min**, completed **2026-11-17T14:40:58+02:00**.
- **Evidence classification: OPERATOR-OBSERVED LOCAL PASS**. Provided Maven summary does not show the exact local checkout SHA, individual test execution lines or a corresponding GitHub Actions run/job; do not claim independently verified exact-head CI execution.
- **Acceptance interpretation:** the existing integration regression exercises valid synthetic `0420` input through the listener, first durable reversal attempt registered by the listener, repeat advice maintaining the same token, independent trusted institution checks, direct concurrent duplicate registration, and no synthetic fraud/issuer repeat. The listener returns correlated **`0430/91`** and does not execute or confirm compensation.
- Full TC-09-013 remains **PARTIAL/OPEN**: implement authoritative synthetic reversal outcome, atomic confirmation/compensation semantics, UNKNOWN reconciliation and real crash/restart acceptance. The separate operator-local PostgreSQL schema migration is still not demonstrated.


## TC-09-013 — atomic UNKNOWN reversal recovery foundation (source committed; tests pending)

- Added `JdbcPaymentReversalAttemptRepository.markUnknown(paymentId, attemptToken)`: lock payment first then attempt, reject wrong token/status, transactionally update `payment_lifecycle.reversal_status` and `payment_reversal_attempt.status` from `PENDING` to `UNKNOWN`. Repeat with same token and both states already UNKNOWN is read-only/idempotent; conflicting partial states fail closed. **No reversal send, compensation, CONFIRMED write or authoritative reconciliation is implemented.**
- Fenced generic `JdbcPaymentLifecycleRepository.saveTransition`: once a reversal attempt exists, an ordinary lifecycle update cannot change reversal state independently and fabricate a CONFIRMED result while leaving the ledger behind.
- Expanded `tc09013ReversalAdviceReturnsUnresolved0430WithoutChangingDurableIntent` to assert generic fake-confirm rejection, wrong-token rejection, atomic UNKNOWN state consistency, no version bump on repeated same-token recovery, and refusal to create a replacement attempt after UNKNOWN. Test count expected to remain **113** because existing test expanded.
- Source commits `68e2dad`, `4343a47`, `5a53a88`, `e105d71`. **UNVERIFIED**: the last operator-reported 113/113 passing local suite finished 2026-11-17 14:40:58 SAST, before these changes. Require fresh Maven/CI results.
- **Scope:** this is durable fail-closed uncertainty handling, **not authoritative compensation verification**. Remaining: authenticated source-of-truth synthetic outcome, bounded reconciliation and restart test, migration verification, complete TC-09-013 acceptance and Spec 10.


## TC-09-013 guarded UNKNOWN recovery — operator local Maven PASS (2026-11-17 14:49:32 SAST)

- Operator pasted complete Maven reactor result after token-fenced unknown recovery and lifecycle bypass protection commits (`68e2dad`, `4343a47`, `5a53a88`, `e105d71`): `payment-integration-service` **113 tests, 0 failures, 0 errors, 0 skipped**; all four selected reactor projects SUCCESS and reactor **BUILD SUCCESS**.
- Total elapsed **03:16 min**, completed **2026-11-17T14:49:32+02:00**.
- **Evidence classification: OPERATOR-OBSERVED LOCAL PASS.** The supplied Maven summary does not identify the exact local checkout SHA or independent GitHub Actions workflow/job; do not claim CI verification or production deployment.
- The suite includes assertions for atomically persisting reversal UNKNOWN in both payment lifecycle and attempt ledger, duplicate same-token read-only recovery, stale-token rejection and blocking generic CONFIRMED transition after a durable reversal attempt exists. The source is not a genuine crash/restart verification, nor proof of an actual compensation operation.
- **TC-09-013 OPEN/PARTIAL / REL-P0-04 BLOCKED:** authoritative signed outcome validation, safe CONFIRMED decision, unresolved compensation reconciliation, process termination/restart acceptance and production schema migration remain outstanding. Wire remains `0430/91`.


## TC-09-013 synthetic signed outcome reconciliation foundation — source committed, NOT YET VERIFIED

- New `SyntheticReversalOutcomeEvidence` defines a domain-separated length-prefixed HMAC-SHA256 *synthetic fixture* observation over payment UUID, reversal attempt UUID, request fingerprint, DE90, source reference, terminal outcome and observation time. The configured 32+-byte key is held by an explicit verifier, not accepted from an ISO frame. The test-only signer is a demo facility. The MAC authenticates synthetic fixture provenance **only**; this is not real issuer, clearing, cash-dispense or funds-movement evidence.
- New review-only `payment_reversal_outcome_evidence` table stores one append-once source reference, outcome, MAC and timestamp per attempt/payment, with unique source reference; no raw card or signing secret data.
- `JdbcPaymentReversalAttemptRepository.reconcile(Verified)` locks the original payment and reversal attempt, checks exact payment ID, attempt token, fingerprint and DE90, and transactionally commits the evidence row and both `CONFIRMED`/`FAILED` statuses. Only matching `PENDING` or `UNKNOWN` attempts are eligible. Exact same signed observation is replayable read-only; a conflicting signature, token, source reference or terminal outcome is rejected. `markUnknown` continues to fail after terminal confirmation.
- Added `tc09013SignedFixtureReconciliationCommitsOnceAndRejectsConflict` with PostgreSQL/Testcontainers, invalid-key rejection, altered attempt token, UNKNOWN→CONFIRMED, exact replay and conflicting later FAILED receipt; **expected payment-module test count increases from 113 to 114** if new test runs.
- **NOT VERIFIED:** source commits `c6f7582`, `cfda58c`, `ac2a678`, `455dd94` have not been checked by the user's Maven run or GitHub CI. The last proven local regression was **113/113** at **2026-11-17 14:49:32 SAST** and predates these changes.
- **NOT full TC-09-013 acceptance:** no authenticated live issuer inquiry adapter, independently authoritative real compensation effect, wire `0430/00` authorization, audited secret distribution/rotation, genuine process termination/restart reconciliation, or release environment migration. The TCP listener still replies **`0430/91`** for pending/unknown advice. This synthetic fixture model cannot justify a real financial reversal confirmation.


## TC-09-013 signed synthetic reversal reconciliation — operator local Maven PASS (2026-11-17 15:01:34 SAST)

- After the signed synthetic observation/reconciliation source changes (commits `c6f7582`, `cfda58c`, `ac2a678`, `455dd94`), the operator supplied the full Maven reactor summary: `payment-integration-service` **114 tests, 0 failures, 0 errors, 0 skipped**; all four reactor projects SUCCESS; **BUILD SUCCESS**.
- Total elapsed **03:18 min**; completed at `2026-11-17T15:01:34+02:00`.
- **Evidence classification: OPERATOR-OBSERVED LOCAL PASS.** Summary does not contain checkout HEAD or GitHub Actions run/job ID, so do not claim independently confirmed exact-head CI.
- The additional regression exercises configured-key HMAC fixture verification, attempt-token/original-transaction correlation, transactionally committing synthetic evidence and reversal statuses, idempotent exact-evidence replay, and conflict rejection. This is **synthetic fixture evidence**, not authoritative issuer settlement or actual funds compensation.
- **TC-09-013 OPEN/PARTIAL:** no external compensation effect, no authenticated source-of-truth issuer inquiry, genuine process termination/restart reconciliation, successful live `0430/00` path, or release-environment database migration. TCP remains `0430/91` pending safe end-to-end outcome semantics.


## TC-09-013 signed synthetic reconciliation — operator local Maven PASS (2026-11-17 15:01:34 SAST)

- Operator supplied Maven reactor output after signed synthetic outcome commits (`c6f7582`, `cfda58c`, `ac2a678`, `455dd94`): `payment-integration-service` **114 tests, 0 failures, 0 errors, 0 skipped**. Maven reactor modules Fraud Rule Engine, Fraud Common, Transaction Service and payment-integration-service all **SUCCESS**; **BUILD SUCCESS**.
- Total elapsed **03:18 min**; completion **2026-11-17T15:01:34+02:00**.
- **Evidence type: OPERATOR-OBSERVED LOCAL PASS**, not independently verified GitHub Actions. The pasted Maven summary does not include the precise tested checkout SHA, CI run/job identifiers or individual test report contents.
- The new regression tests fixture HMAC verification, payment/attempt correlation, one-transaction synthetic outcome/evidence persistence, identical signed replay and conflicting outcome rejection. A signed synthetic fixture is **not an issuer-authenticated reversal or proof of financial effect**. TCP advice is still acknowledged as unresolved **`0430/91`**.
- **TC-09-013 OPEN/PARTIAL**: real process termination/restart test, independently established synthetic compensation effect/authoritative inquiry beyond self-signed fixture, live end-to-end reversal acceptance, migration, security and final CI evidence remain outstanding.


## TC-09-013 real child JVM termination/restart — source committed, NOT YET VERIFIED

- Added `PaymentReversalJvmCrashProbeMain` (test-only child-JVM runner) and `PaymentReversalJvmRestartIntegrationTest.tc09013ReversalIntentSurvivesForcedProcessDeathAndReconcilesOnce`, following the established Spec 09 authorization crash-probe harness.
- First child JVM creates a synthetic approved authorization and FAILED dispense, begins reversal, registers a **committed PENDING reversal attempt**, writes a marker, then blocks. Parent confirms the row exists in disposable PostgreSQL, forcibly destroys the first process and verifies process termination.
- A **second new JVM** reopens the same PostgreSQL and checks original authorization/payment fields and reversal attempt fingerprint, DE90 and token; verifies exact-registration retry cannot create another attempt; marks UNKNOWN; applies independently configured (test-only) HMAC-verified synthetic fixture reconciliation and repeats the same verified evidence idempotently.
- Parent verifies stable reversal-attempt UUID and fingerprint across process death, CONFIRMED synthetic fixture status, and **exactly one** append-once evidence receipt in PostgreSQL. There is **no real issuer, switch, cash dispenser, ledger or compensation effect**, and this is not a crash occurring while an external effect is in-flight.
- New sources: `50b2ad8` (child probe), `8d3fbc1` (JVM restart integration test). **NOT YET TESTED.** Expected payment module count **115** if all prior 114 tests and the new test execute. Do not claim PASS until completed Maven output confirms.
- Local existing payment database migration and full Spec 10 security/readiness checks remain open. TCP continues `0430/91` absent separately sourced authoritative outcome.


## TC-09-013 child JVM termination/restart acceptance — operator local Maven PASS (2026-11-17 15:13:32 SAST)

- Operator supplied full Maven reactor summary after adding `PaymentReversalJvmCrashProbeMain` and `PaymentReversalJvmRestartIntegrationTest`: `payment-integration-service` **115 tests, 0 failures, 0 errors, 0 skipped**; all four selected reactor projects SUCCESS; final **BUILD SUCCESS**. Elapsed **03:24 min**; completed **2026-11-17T15:13:32+02:00**.
- **Evidence type: OPERATOR-OBSERVED LOCAL PASS**. The supplied summary does not contain exact tested Git HEAD or independent GitHub Actions run/job details, and does not include individual test-case log lines; classification is limited accordingly.
- The added regression exercises **actual child-process force termination after committed PENDING reversal intent**, then launches a fresh JVM connected to the same disposable PostgreSQL, checks unchanged payment/attempt identity, replays registration without minting an additional token, marks UNKNOWN, applies HMAC-verified *synthetic fixture* outcome, replays that observation read-only, and checks a single append-once evidence receipt.
- **Acceptance statement:** focused *synthetic* process-termination/restart scenario has a passing local regression. This does **not** prove crash timing around an actual issuer/processor side effect, true funds compensation, physical cash dispense, real signed issuer evidence, production credential lifecycle, or an end-to-end deployed payment switch. TCP reversal response remains **0430/91** by design.
- **Release action:** stop expanding TC-09-013 for the 20 November synthetic demonstration; explicitly carry these boundaries as documented limitations. Shift to minimum Spec 10 security, reproducible local runtime/DB schema readiness, final exact-head CI and release GO/NO-GO. Full real-world reversal functionality remains outside accepted scope and must not be marked production-complete.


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

## 26 November — TC-09-013 final combined post-commit crash/replay gate (historical pre-CI checkpoint)

Following [PR #122](https://github.com/smtandabuzo/fraud-rule-engine/pull/122) (merge `9bb2d5d66001187a2f706b1e4820b78fd456b75f`, [CI #45796593992](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45796593992/job/139828783029): **137/137 payment tests PASS**), REV-05/06/07 are separately verified. The remaining [authority contract](09-synthetic-compensation-authority-contract.md) gate is payment-JVM **forced death after local terminal COMMIT but before ISO `0430` is written**, followed by replay in a separate new payment JVM.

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


## OA-01B operational instrumentation checkpoint

[OA-01B evidence ledger](../testing/oa01b-authority-lifecycle-metrics.md): initial PR #129 CI #1229 passed 141/141 payment tests at head `30dfdd3d907e472ca729c1c6744cb8f6a5f26b1d`. Additional negative-path assertions and diagrams pending CI. TC-09-013 closure unchanged; TC-09-014 OPEN. No retained database changes.


### OA-01B CI #1230 reconciliation

Exact head `dfe64a125a71c48ba1ded25962c194b6cd4c38f6` passed [CI #1230](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45834643707): 142/142 payment tests. Negative-path assertions passed; new authorization/replay telemetry failure injection pending CI. See [OA-01B ledger](../testing/oa01b-authority-lifecycle-metrics.md). TC-09-014 remains OPEN.


## 27 November — OA-01B bounded closure

**OA-01B CLOSED/PASS — bounded synthetic process-local instrumentation (27 November 2026).** [PR #129](https://github.com/smtandabuzo/fraud-rule-engine/pull/129) merged at `4081ba164c7d1a796e6987f8eb92c707415f030d`; tested head `66e7e1b9767ac2f9634b36b66955c5dcb09d6ab3`, [CI #1231](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45837806276/job/139971318072): 143/143 payment tests, 15/15 listener tests, 7/7 independent authority tests, 2/2 metrics tests, 1/1 authority client test. The new authorization/replay fault-injection test asserts actual registry exceptions, ISO 00, unchanged durable outcome/version, one fraud and one issuer invocation. Authority-path telemetry failure remains helper-level coverage. No payment exporter, durable counters or TC-09-014 closure.

[Instrumentation ledger](../testing/oa01b-authority-lifecycle-metrics.md). Functional scope frozen; remaining operational requirements deferred, not waived.
