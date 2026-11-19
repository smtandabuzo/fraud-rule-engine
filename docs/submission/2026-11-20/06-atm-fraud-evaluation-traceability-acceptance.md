# ATM fraud evaluation traceability - local end-to-end acceptance

**Test:** TC-ATM-UI-EVAL-001 | **Date:** 19 November 2026, Africa/Johannesburg (SAST) | **Environment:** isolated local synthetic ATM payment demo.

**Outcome: PASS for the approved-transaction fraud-to-payment-to-UI trace.** This is one operator-observed scenario, not evidence of production banking, cash dispense, or coverage of blocked/unavailable scenarios.

## 1. Identifiers and payment lifecycle

| Field | Observed |
| --- | --- |
| RRN | `SYN000009912` |
| STAN | `123456` |
| Terminal | `ATM00001` |
| Payment UUID | `f553c4d0-dd32-3958-abcc-90c21ec68098` |
| Payment authorization | `APPROVED` |
| Actual issuer response code | `00` |
| Dispense | `NOT_STARTED` |
| Reversal | `NOT_REQUIRED` |
| Payment created / updated (SAST) | `2026-11-19 08:28:20` / `2026-11-19 08:28:21` |

The issuer outcome is *independent* of the fraud evaluation. A payment `APPROVED` or issuer code `00` never substitutes for the ATM policy verdict.

## 2. Persisted fraud assessment

| Field | Observed |
| --- | --- |
| Evidence status/source | `PERSISTED` / `payment_atm_fraud_evidence` |
| Fraud correlation UUID | `136c7e9a-11a5-4cd5-86cd-2143459088d4` |
| Policy | `ATM-V1` |
| Final fraud verdict | `APPROVED` |
| Evaluation time | `2026-11-19 08:28:20.850 +02:00` (DBeaver); same second in UI |
| `AMOUNT_THRESHOLD` | `triggered=false` |
| `COUNTRY_BLOCKLIST` | `triggered=false` |
| `TIME_OF_DAY` | `triggered=false` |

DBeaver screenshots show **one joined result row**, using the exact `payment_id` join between `payment_lifecycle` and `payment_atm_fraud_evidence`. The UI shows the same payment ID, RRN, fraud UUID, policy, verdict and all three individually non-triggered rules. UI reports `Evaluated - No rules triggered.`

## 3. Actual fraud-service log - operator supplied 19 November

Extracted through `docker compose -f docker-compose.yml logs --no-color --since="2026-11-19T08:25:00+02:00" --until="2026-11-19T08:35:00+02:00" fraud-service | grep -F '136c7e9a-11a5-4cd5-86cd-2143459088d4'`.

```json
{"@timestamp":"2026-11-19T06:28:20.850816876Z","@version":"1","message":"atmFraudAssessment=APPROVED correlationId=136c7e9a-11a5-4cd5-86cd-2143459088d4 policyVersion=ATM-V1","logger_name":"com.fraudengine.authorization.AtmRuleAssessmentController","thread_name":"tomcat-handler-10","level":"INFO","level_value":20000,"appName":"fraud-service","traceId":"1e319bbd88fac6dfe48373e8ef97895e","spanId":"a27bb9b751a3669c","clientName":"payment-gateway","service":"fraud-service"}
```

The log's `06:28:20Z` is **08:28:20 SAST**, matching the database and UI evaluation time. Log identity `clientName=payment-gateway` identifies the authenticated integration caller. `traceId` and `spanId` are telemetry identifiers, **not** the payment/evaluation correlation UUID. `level_value=20000` means INFO severity, **not** HTTP 200.

**Trace conclusion:** fraud-service verdict `APPROVED` + same exact UUID and policy -> payment-keyed durable DB assessment `APPROVED` + three `false` outcomes -> independently stored payment authorization `APPROVED` / issuer code `00` -> same details rendered in authenticated React ATM Transactions view.

## 4. Evidence register

Operator screenshots furnished in the acceptance conversation (19 November 2026, SAST), preserved in the separately generated assessor PDF rather than as repository-owned images:

1. `Screenshot from 2026-11-19 08-31-07.png` - React expanded fraud evaluation and rule outcomes.
2. `Screenshot from 2026-11-19 08-31-00.png` - React ATM live feed and selected payment lifecycle.
3. `Screenshot from 2026-11-19 08-33-00.png` - DBeaver read-only LEFT JOIN and matching payment/correlation UUID.
4. `Screenshot from 2026-11-19 08-33-12.png` - DBeaver evaluation timestamp, policy and final verdict.
5. `Screenshot from 2026-11-19 08-33-26.png` - DBeaver JSON outcomes, three `triggered:false` values.
6. Operator-supplied JSON log record above - matching UUID, verdict and policy.

**CI:** [#860](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44470945305) frontend build/tests **SUCCESS** (other selective jobs skipped); [#861](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44471121403) Java build/test/coverage **SUCCESS** (other selective jobs skipped). CI #861 tested feature head `c246729263e1745e2def783355c1623e0b825426` as observed on the PR. CI is not an operator transaction replay and does not establish all test cases.

## 5. Blocked-country acceptance — TC-ATM-UI-EVAL-002 (19 November 2026)

**Outcome: OPERATOR VERIFIED PASS** for the blocked synthetic ATM path. This is a second, separate transaction; it is not an inference from the approved transaction.

| Field | Observed |
| --- | --- |
| RRN | `SYN000009913` |
| STAN / terminal | `123456` / `ATM00001` |
| Payment UUID | `8ace7947-1a11-3392-ad45-2a234cfbcfef` |
| Payment authorization | `DECLINED` |
| Persisted issuer response | SQL `NULL` (not an issuer decision) |
| Synthetic ATM ISO response | `05` |
| Dispense / reversal | `NOT_STARTED` / `NOT_REQUIRED` |
| Evidence source | `payment_atm_fraud_evidence` |
| Fraud correlation UUID | `1fd518a4-3c5d-4191-8eb5-ff009683e736` |
| Fraud policy / decision | `ATM-V1` / `BLOCKED` |
| Evaluated | `2026-11-19 10:49:27.338 +02:00` |
| `AMOUNT_THRESHOLD` | NOT TRIGGERED |
| `COUNTRY_BLOCKLIST` | TRIGGERED |

**Execution evidence:** The operator's terminal showed seven Python regression tests PASS, `verify-blocked` confirming a country-triggered NG block, and `run-blocked SYN000009913` returning `response=05 persistedAuthorization=DECLINED persistedIssuerCode=NONE` with Maven BUILD SUCCESS. React screenshots captured approximately 10:50–10:51 SAST show the same RRN, payment UUID, separate payment/fraud panels, persisted fraud decision and triggered `COUNTRY_BLOCKLIST`. DBeaver screenshots at 11:00–11:01 SAST show one row from the read-only payment/evidence LEFT JOIN, the same payment and fraud UUID, SQL null issuer code, `ATM-V1` and `BLOCKED`. Only two rule outcomes appear because the policy short-circuits on a triggered rule.

**Actual fraud-service log — operator supplied (UTC timestamp):**

```json
{"@timestamp":"2026-11-19T08:49:27.338842784Z","@version":"1","message":"atmFraudAssessment=BLOCKED correlationId=1fd518a4-3c5d-4191-8eb5-ff009683e736 policyVersion=ATM-V1","logger_name":"com.fraudengine.authorization.AtmRuleAssessmentController","thread_name":"tomcat-handler-282","level":"INFO","level_value":20000,"appName":"fraud-service","traceId":"540e586c8ec458ae50e911de7cf4ca86","spanId":"74317c3082f9c0f6","clientName":"payment-gateway","service":"fraud-service"}
```

The log time 08:49:27Z equals 10:49:27 SAST and matches the persisted evaluation time. The exact fraud UUID, policy and verdict match between the fraud-service, PostgreSQL and React. The log's `traceId` is distributed tracing metadata, not the payment UUID.

**Screenshots furnished in the acceptance conversation:**
- `Screenshot from 2026-11-19 10-50-58.png` — React live feed and declined payment.
- `Screenshot from 2026-11-19 10-51-05.png` — React BLOCKED evaluation with country rule triggered.
- `Screenshot from 2026-11-19 11-01-01.png` — DBeaver payment/evidence join and NULL issuer code.
- `Screenshot from 2026-11-19 11-01-16.png` — DBeaver matching correlation, evaluation timestamp and final verdict.

**Acceptance boundary:** This confirms one locally executed blocked-country transaction and accurate payment/fraud separation. It does not prove broad concurrency/recovery scenarios, actual issuer settlement or production readiness.

## 6. Historical payment lacking fraud evidence — TC-ATM-UI-EVAL-003 (19 November 2026)

**Outcome: OPERATOR VERIFIED PASS.** Read-only test against retained synthetic data; no modification to the payment, fraud policy, database volume or credentials.

| Field | Observed |
| --- | --- |
| Historical RRN | `SYN000009901` |
| Payment ID | `adf400b7-3f5c-3a08-9e71-8a8500bc3057` |
| Payment created (SAST) | `2026-11-18 19:32:20.578 +02:00` |
| Payment authorization / issuer response | `APPROVED` / `00` |
| Fraud-evidence correlation ID | SQL `NULL` |
| Fraud policy / verdict / rule outcomes | SQL `NULL` / `NULL` / `NULL` |
| React fraud evaluation | `Evaluation unavailable — no persisted ATM assessment evidence for this payment.` |

**Database proof:** DBeaver read-only `payment_lifecycle p LEFT JOIN payment_atm_fraud_evidence e ON p.payment_id = e.payment_id WHERE p.rrn = 'SYN000009901'` returns a payment row with no joined fraud evidence. The operator also inspected historical rows without evidence. **UI proof:** Authenticated React ATM Transactions view filtered to the same RRN; payment lifecycle remains approved with issuer code 00 but displays the explicit `Evaluation unavailable` message, not fraud `APPROVED`, a zero-trigger evaluation or invented rules.

**Screenshots furnished in the acceptance conversation:**
- `Screenshot from 2026-11-19 11-05-54.png` — payment LEFT JOIN: approved transaction with null correlation.
- `Screenshot from 2026-11-19 11-06-02.png` — SQL null policy, decision and rule outcomes.
- `Screenshot from 2026-11-19 11-07-59.png` — retained historical data inspection.
- `Screenshot from 2026-11-19 11-09-01.png` — React filtered RRN.
- `Screenshot from 2026-11-19 11-09-10.png` — expanded payment details and unavailable fraud evidence.

**Acceptance boundary:** The result verifies honest representation of absent historical evidence, not reconstruction of old fraud evaluations. No fraud-service assessment log is expected for a historical payment without an associated assessment.

## 7. Cross-payment integrity acceptance — TC-ATM-UI-EVAL-004 (19 November 2026)

**Scope:** Isolated PostgreSQL/JDBC and authenticated read-API regression. No write to the retained local assessor `payment_demo` database, no direct mutation of existing transaction evidence.

**Existing controls reviewed:**
- The migrated `payment_atm_fraud_evidence.payment_id` is a **PRIMARY KEY and FOREIGN KEY** to `payment_lifecycle(payment_id)`.
- `correlation_id` has a **UNIQUE NOT NULL** constraint.
- `JdbcAtmFraudEvidenceRepository.record` is insert-only and fails when a duplicate payment ID is inserted; rejects repeated UUID correlations and invalid rule-verdict combinations.
- `SyntheticAtmPaymentHistoryApi` reads evidence via `LEFT JOIN ... ON e.payment_id = p.payment_id`, not by RRN/STAN alone.

**19 November additions (PR #33):** 
1. `JdbcAtmFraudEvidenceRepositoryTest` now explicitly attempts an evidence insert for a random payment UUID **not present** in `payment_lifecycle`; requires PostgreSQL FK rejection.
2. `SyntheticAtmPaymentHistoryApiTest` creates payment A and payment B in a disposable PostgreSQL Testcontainer; persists evaluation evidence exclusively for A; queries B by RRN through the authenticated read API; requires B's own payment ID, `UNAVAILABLE` fraud evidence and **absence** of A's fraud correlation UUID.

**Acceptance boundary:** These tests establish scoped repository insertion and read-path identity integrity. They do not establish that arbitrary privileged direct SQL UPDATE/DELETE is impossible; DB role-based UPDATE/DELETE restrictions, audit and authorization hardening remain future productionisation requirements. Nor can a foreign key alone validate whether a forged but valid payment ID is semantically the original payment: that must be protected at the trusted payment-processing boundary.

**Status: CI VERIFIED PASSED.** [Java CI #865](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44494554471) completed `Build, Test & Coverage` with SUCCESS on the implementation/test commit `b1e65e083f6e98e7fd2e9177d18e30b895a7000e`. The actual Maven logs confirm `JdbcAtmFraudEvidenceRepositoryTest` **1 test, 0 failures, 0 errors** and `SyntheticAtmPaymentHistoryApiTest` **2 tests, 0 failures, 0 errors**. Subsequent changes are documentation only. No operator database mutation was required.

## 8. Acceptance assessment and remaining boundaries

**TC-ATM-UI-EVAL-001, -002 and -003 = OPERATOR VERIFIED PASS.** Approved and blocked new synthetic transactions have UI + DB + matching fraud-service log correlation. The historical approved transaction has UI + DB evidence of absent assessment and appropriate `UNAVAILABLE` presentation. None proves general exactly-once guarantees, real issuer activity, cash dispense or settlement.

**Remaining distinct acceptance gates:** TC-ATM-UI-EVAL-005 forced history read failure; TC-ATM-UI-EVAL-006 full maker-checker and payment persistence regression on final integration head. No production certification is claimed.

**Change control:** PR #33 remains open and based on open PR #31; documentation PR #32 is a separate dependency. Do not mistake locally successful acceptance for approval to merge the final submission without reviewing remaining CI/security/merge gates.
