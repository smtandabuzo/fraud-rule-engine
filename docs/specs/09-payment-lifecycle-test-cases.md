# Spec 09 — Payment Lifecycle, ATM V2 and Recovery Test Catalogue

**Scope:** Synthetic-only payment service. No real ATM, switch, issuer, ledger posting or cash dispensing. Requirements map to [Spec 09](09-payment-lifecycle-reversals-recovery.md). This catalogue distinguishes automated CI evidence from manually reported local executions.

| Test ID | Requirements | Scenario / executable | Expected acceptance | Latest status |
| --- | --- | --- | --- | --- |
| TC-09-001 | LIFE-09-02, 04, 10 | `AuthenticatedAtmFraudPaymentIntegrationTest.authenticatedHttpFraudOutcomeControlsDurableIsoResponsesAndReplay` | Framed ISO `0200/0210` + authenticated V2 HTTP **stub** + PostgreSQL; approved `00`, blocked `05`, unavailable `91`, persisted outcomes, replay without repeated stub/issuer calls | **CI VERIFIED** #691/#694; endpoint is a local test stub, not live fraud-service |
| TC-09-002 | LIFE-09-02, 10 | `AuthenticatedAtmFraudHttpClientTest` (3 cases) | Dedicated ATM V2 endpoint, trusted context and SYSTEM header; refuse merchant API, insecure nonlocal HTTP; unavailable transport is UNKNOWN | **CI VERIFIED** #691/#694 |
| TC-09-003 | LIFE-09-02 | `AtmRuleAssessmentServiceTest` (4 cases) | ATM-specific rule selection and fail-closed validation; no merchant-only fields | **CI VERIFIED** #691/#694 |
| TC-09-004 | LIFE-09-02, 10 | `FraudServiceIntegrationTest.atmV2RealSpringControllerEnforcesSystemKeyAndNoMerchantFields` | Real Spring filters, V2 controller, role enforcement: no/invalid key `401`, RISK_MANAGER `403`, SYSTEM `200` with `ATM-V1`, bad country `400` | **CI VERIFIED** #694 |
| TC-09-005 | LIFE-09-02, 04 | Operator local: real fraud-service `POST /api/v2/atm/assessments` | Valid SYSTEM principal returns HTTP `200` and `ATM-V1` assessment; inspect verdict rather than assuming approval | **OPERATOR OBSERVED PASS** 2026-11-17, `APPROVED` |
| TC-09-006 | LIFE-09-01, 02, 04 | Operator local: persistent `SyntheticAtmLocalServerMain` + `SyntheticAtmLiveSmokeMain`; RRN `SYN000000901` | Separate process loopback `0200/0210`; `00`, durable `APPROVED` and issuer `00` in payment PostgreSQL | **OPERATOR OBSERVED PASS** 2026-11-17; fraud trace linkage NOT YET PROVEN |
| TC-09-007 | LIFE-09-05 | Operator local: rerun `SyntheticAtmLiveSmokeMain` with same RRN/STAN/terminal/amount while listener still running | Exact response `00` and stored result unchanged | **OPERATOR OBSERVED PASS** 2026-11-17; downstream call counts NOT independently proven |
| TC-09-008 | LIFE-09-04, 05, 09 | Operator local: stop and restart payment listener JVM, retain PostgreSQL; replay same `SYN000000901` | Previously committed response and issuer code recovered unchanged; downstream effects require separate evidence | **OPERATOR REPORTED PASS (response and persistence)** 2026-11-17, following instructed JVM restart; restart event and duplicate downstream-effect counts not independently logged |
| TC-09-009 | LIFE-09-02, 10 | Payment client sends opaque `X-Correlation-ID` UUID and fraud V2 controller logs UUID + verdict; execute fresh synthetic RRN `SYN000000904` and match both sides | Payment REQUEST and APPROVED plus fraud-service ATM-V1 APPROVED share identical UUID; no sensitive identifiers or key in published evidence | **CI VERIFIED (header transport)** #699; **OPERATOR OBSERVED PASS** 2026-11-17, exact correlation UUID matching and `payment-gateway` SYSTEM client; see evidence ledger. Smoke CLI's static `sourceFraudVerification=REQUIRES_SERVICE_TRACE` remains unchanged. |
| TC-09-010 | LIFE-09-02, 04 | New RRN, real ATM-V1 rule **BLOCKED**; `bash scripts/local-atm.sh verify-blocked` + `run-blocked <UNUSED_RRN>` | Read-only preflight confirms actual fraud-service BLOCKED for synthetic NG context, then ISO `0210/05`, durable `DECLINED`, no issuer invocation, matching SYSTEM-authenticated UUID | **IMPLEMENTED / LOCAL OPERATOR EXECUTION OPEN**; stub-backed HTTP/PostgreSQL integration test separately asserts zero issuer calls for blocked outcome; independent live invocation counting not yet instrumented. |
| TC-09-011 | LIFE-09-02, 04 | New RRN, real fraud unavailable or timeout | `0210/91`, durable `UNKNOWN`, no issuer invocation | **OPEN for operator local integration**; covered with HTTP stub under TC-09-001 |
| TC-09-012 | LIFE-09-05 | Conflicting payload for the same original external identity | Reject conflict; do not replay success for different amount/identity | **OPEN for operator local integration** |
| TC-09-013 | LIFE-09-06, 07, 09 | Durable dispense/reversal failure, `0420/0430`, restart/recovery | Correct original correlation/DE90; no duplicate compensation | **OPEN / PARTIAL**; protocol-only Spec 08 cases are not durable financial proof |
| TC-09-014 | LIFE-09-08, 11 | Payment outbox/operability/latency under load | Committed event integrity, bounded unresolved states and reproducible p95/p99 evidence | **OPEN** |

| TC-09-015 | LIFE-09-02, 10 | `scripts/local-secrets.py` bootstrap/verify and `scripts/local-atm.sh run SYN000000904 00` | Protected stored key accepted HTTP 200; one-shot process starts, returns ISO `00`, persists approved result and cleans up listener | **OPERATOR OBSERVED PASS** 2026-11-17 (bootstrap, verify, smoke and no listener after run); independent dedicated script CI outcome **NOT YET CONFIRMED**. |

## Execution and evidence policy

- CI pass must include exact GitHub run ID, Java job, commit and non-skipped test count. A later documentation-only commit is not the tested application SHA.
- **OPERATOR OBSERVED PASS** means the user pasted an execution result from their local machine; it is not an independently captured GitHub Actions artifact.
- Neither `0210/00` nor `APPROVED` proves real cash dispense, ledger posting or issuer settlement.
- For all new local scenarios, use a **new synthetic RRN**, except intentional exact-identity replay.
- Log sanitized status only; never commit `API_KEY_PAYMENT_GATEWAY`, `SYNTHETIC_ATM_FRAUD_SYSTEM_KEY`, database passwords, card/customer identifiers or live transaction data.
- Record results in [Spec 09 Evidence](09-payment-lifecycle-test-evidence.md), and preserve outstanding blockers in [Release Audit](../release/2026-11-20-release-blockers.md).
