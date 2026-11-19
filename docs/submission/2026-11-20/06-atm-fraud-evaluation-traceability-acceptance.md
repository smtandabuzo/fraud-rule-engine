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

## 5. Acceptance assessment and boundaries

**TC-ATM-UI-EVAL-001 = OPERATOR VERIFIED PASS** for the approved synthetic transaction, backed by UI + DB + matching fraud-service log. The evidence verifies the chain for the specified payment, not database-level *exactly once* guarantees under arbitrary failures, nor cash dispense or ledger settlement.

**Not yet demonstrated by this case:** TC-ATM-UI-EVAL-002 blocked transaction in new evidence UI; TC-ATM-UI-EVAL-003 historical missing evidence rendered `UNAVAILABLE` on this operator's machine; TC-ATM-UI-EVAL-004 negative cross-payment substitution test executed locally (Java automated test coverage exists); TC-ATM-UI-EVAL-005 forced history read failure; TC-ATM-UI-EVAL-006 full maker-checker and payment persistence regression on final integration head. No production certification is claimed.

**Change control:** PR #33 remains open and based on open PR #31; documentation PR #32 is a separate dependency. Do not mistake locally successful acceptance for approval to merge the final submission without reviewing remaining CI/security/merge gates.
