# 23 November 2026 - operator acceptance: approved and fraud-blocked synthetic ATM payment history

**Scope:** real local synthetic ATM V2 calls -> authenticated fraud-policy assessment -> payment lifecycle persistence -> independently persisted fraud evidence -> authenticated React live payment-history view. Environment: operator-owned Ubuntu development host, Cape Town/SAST. **No live ATM hardware, cash dispense, issuer bank, real customer/card data or settlement.**

**Overall status: OPERATOR TERMINAL + AUTHENTICATED REACT UI + INDEPENDENT FRAUD-SERVICE LOG + READ-ONLY POSTGRESQL JOIN: PASSED for both flows (23 Nov 2026).** All four source layers match both fresh RRNs, payment UUIDs, fraud correlation IDs and outcomes. The operator did not provide a local `git rev-parse HEAD` or workstation-original screenshot checksum; those provenance details remain separately open. The operator-provided UI shows `PERSISTED` evidence sourced from the read-model (`payment_atm_fraud_evidence`); a subsequent independent read-only SQL JOIN now confirms those exact rows. See prior 19 Nov direct DB + service-log acceptance in [06](06-atm-fraud-evaluation-traceability-acceptance.md).

## Source provenance

- **Terminal text:** operator supplied in the 23 November conversation, locally executed at 12:43 and 12:44 SAST. Original private logs remain on operator host; no secrets copied to this document.
- **React screenshots:** `Screenshot from 2026-11-23 12-47-02.png` (approved; SHA-256 `b70745e97fe44dd3846a82a2c86d2d67712eef59d433c920f159c738093a667c`) and `Screenshot from 2026-11-23 12-47-10.png` (blocked; SHA-256 `9b5b30935efc7a54e590484fd93b7e74614770055b467ea0a9623350020c635d`). SHA-256 calculated from the exact conversation-uploaded screenshot files, **not** independently verified against original workstation captures. These files are not committed as GitHub binaries; the accompanying operator-held PDF reproduces them. Authentication context and `/#atm-transactions` are visible in screenshots.
- **Code context:** PR #38 merged at `5430ab70fcfd0c00e828d06a9583e2177233af4f` (auto-scroll and semantic statuses), [post-merge CI #45151328521](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45151328521) SUCCESS for frontend selective build/tests/audit. **Checked-out operator source SHA was not supplied**, so do not label the actual local runtime as proven to be this SHA.
- **Historical comparison:** [19 Nov payment/fraud DB/log correlation](06-atm-fraud-evaluation-traceability-acceptance.md) remains independent evidence; the two RRNs below are **new**.

## Identity selection and isolation

The operator generated independent 12-character alphanumeric synthetic identities using Python `secrets.token_hex(5).upper()[:9]` with prefix `SYN`, with an equality guard. Generated values are **not credentials**:

```text
Approved transaction RRN: SYNE3DB45774
Blocked transaction RRN:  SYNB584BAA68
```

**Reproducible RRN generation commands used by operator (do not reuse recorded RRNs):**

```bash
APPROVED_RRN="SYN$(python3 -c 'import secrets; print(secrets.token_hex(5).upper()[:9])')"
BLOCKED_RRN="SYN$(python3 -c 'import secrets; print(secrets.token_hex(5).upper()[:9])')"
while [ "$BLOCKED_RRN" = "$APPROVED_RRN" ]; do
  BLOCKED_RRN="SYN$(python3 -c 'import secrets; print(secrets.token_hex(5).upper()[:9])')"
done
echo "Approved transaction RRN: $APPROVED_RRN"
echo "Blocked transaction RRN:  $BLOCKED_RRN"
```

No collision was reported in the observed runs; the generator does not query PostgreSQL to guarantee global uniqueness. No historical RRN was intentionally reused; neither flow reset or modified existing stored payment records.

## A. Fresh approved withdrawal - operator PASS

**Terminal, 23 Nov 2026 12:43:17 +02:00 (key result, faithfully excerpted):**

```text
bash scripts/local-atm.sh run "$APPROVED_RRN" 00
SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.
Starting synthetic ATM listener; private runtime log: .local/atm-runtime.X9mwnjlj.log
Synthetic ATM listener ready; submitting new RRN=SYNE3DB45774 expected=00
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
[INFO] BUILD SUCCESS
[INFO] Finished at: 2026-11-23T12:43:17+02:00
```

| Field | Observed in React expanded payment detail |
| --- | --- |
| RRN / terminal / STAN | `SYNE3DB45774` / `ATM00001` / `123456` |
| Payment UUID | `2d60cfb9-034d-380f-9215-a7b6833a1f67` |
| Payment authorization / issuer response | `APPROVED` / persisted `00` |
| Dispense / reversal | `NOT_STARTED` / `NOT_REQUIRED` |
| Payment created / updated | `2026/11/23 12:43:16` / `12:43:17` |
| Fraud evidence | `PERSISTED` from `payment_atm_fraud_evidence` |
| Fraud correlation UUID | `d9355be7-1993-45bd-8b88-2eb319607f21` |
| Fraud timestamp / policy / decision | `2026/11/23 12:43:16` / `ATM-V1` / `APPROVED` |
| Actually evaluated rules | `AMOUNT_THRESHOLD`: NOT TRIGGERED; `COUNTRY_BLOCKLIST`: NOT TRIGGERED; `TIME_OF_DAY`: NOT TRIGGERED |
| Rule summary | `Evaluated - No rules triggered.` |

**Conclusion:** terminal ISO response code `00` agrees with persisted payment authorization, while the independently reported fraud decision `APPROVED` has all three actual rule outcomes. Browser evidence confirms UUID-labelled association for this RRN. `NOT_STARTED` is **not** a cash-dispense success claim.

## B. Fresh fraud-blocked withdrawal - operator PASS

**Terminal, 23 Nov 2026 12:44:06 +02:00 (key result, faithfully excerpted):**

```text
bash scripts/local-atm.sh run-blocked "$BLOCKED_RRN"
Real ATM-V1 fraud preflight: BLOCKED by COUNTRY_BLOCKLIST (synthetic NG).
SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.
Starting synthetic ATM listener; private runtime log: .local/atm-runtime.Adt38sxE.log
Synthetic ATM listener ready; submitting new RRN=SYNB584BAA68 expected=05
mode=SEPARATE_ATM_RUNTIME response=05 persistedAuthorization=DECLINED persistedIssuerCode=NONE sourceFraudVerification=REQUIRES_SERVICE_TRACE
[INFO] BUILD SUCCESS
[INFO] Finished at: 2026-11-23T12:44:06+02:00
```

| Field | Observed in React expanded payment detail |
| --- | --- |
| RRN / terminal / STAN | `SYNB584BAA68` / `ATM00001` / `123456` |
| Payment UUID | `9cc610f4-d2e4-37c8-a613-0d44d8b9dae5` |
| Payment authorization / issuer response | `DECLINED` / `Not persisted` (SQL NULL implied by read projection, not separately queried) |
| Dispense / reversal | `NOT_STARTED` / `NOT_REQUIRED` |
| Payment created / updated | `2026/11/23 12:44:05` / `12:44:06` |
| Fraud evidence | `PERSISTED` from `payment_atm_fraud_evidence` |
| Fraud correlation UUID | `faee8275-dfb3-4a51-b3d7-c481a24319a4` |
| Fraud timestamp / policy / decision | `2026/11/23 12:44:06` / `ATM-V1` / `BLOCKED` |
| Actually evaluated rules | `AMOUNT_THRESHOLD`: NOT TRIGGERED; `COUNTRY_BLOCKLIST`: **TRIGGERED** |
| Unevaluated rules | `TIME_OF_DAY` **not shown**; do not infer it passed or failed. |

**Conclusion:** synthetic ISO response code `05` is independently observed in the terminal; issuer response code is **not persisted**, and should **not** be represented as issuer `05`. The React fraud decision `BLOCKED` agrees with genuine `COUNTRY_BLOCKLIST` trigger, as verified by the separate NG preflight. Short-circuiting means no invented results for unexecuted controls.

## Acceptance matrix and remaining independent checks

| Acceptance | Result 23 November | Evidence boundary |
| --- | --- | --- |
| Live payment-history BFF/API connected | **OPERATOR PASS** | Earlier 11:44 SAST React screenshot shows real historical rows and `Live feed connected`; 12:47 screenshots show expanded new rows. |
| Fresh approved payment history + associated fraud evidence | **OPERATOR UI PASS** | Terminal response `00`, new RRN, payment UUID, real persisted evidence projection, all three non-triggered rules. |
| Fresh blocked-country payment history + evidence | **OPERATOR UI PASS** | Preflight `NG` BLOCKED; terminal response `05`; new RRN, payment UUID, 2 actually evaluated rules; null issuer projection. |
| Coloured statuses & expanded lifecycle/fraud sections | **OPERATOR UI PASS** | Screenshots show green approval, red decline/blocked/triggered, distinct nontriggered badges. Automatic scrolling transition itself **not independently captured**. |
| Direct PostgreSQL payment/evidence JOIN for these two RRNs | **OPERATOR VERIFIED PASS (23 Nov)** | Two returned rows, exactly one per RRN, matching both payment UUIDs, policy, verdict and actual JSON rule outcomes; issuer code `00` for approved and SQL `NULL` for blocked. See independent proof below. |
| Fraud-service log matching each new correlation UUID | **OPERATOR VERIFIED PASS (23 Nov)** | Both UUIDs appear in `AtmRuleAssessmentController` INFO logs, with the expected `APPROVED` and `BLOCKED` decisions and `ATM-V1` policy at matching UTC times. See proof below. |
| Local checked-out Git commit + screenshot provenance/checksum | **PARTIAL** | User screenshots/terminal captured; local `git rev-parse HEAD` and operator-held screenshot hashes not supplied. |
| Real issuer, hardware dispense, settlement, production/PCI certification | **OUT OF SCOPE** | Synthetic fixture only. |

## C. Independent log and database corroboration - both checks CLOSED (23 Nov 2026)

**Source:** user-supplied output of `docker compose ... logs --no-color fraud-service` filtered by the exact correlation IDs, and a separately executed **read-only** `psql` payment/evidence LEFT JOIN on the **existing** `payment_demo` database. These observations followed the terminal transactions and authenticated React screenshots. **Result: VERIFIED PASS for both checks.** The following are short, verbatim data fields from the provided output; no secrets or raw card/ISO payloads are recorded.

### C1. Actual fraud-service application logs (UTC)

| RRN | Fraud controller log timestamp | Correlation UUID (exact match) | Log decision | Policy |
| --- | --- | --- | --- | --- |
| `SYNE3DB45774` | `2026-11-23T10:43:16.878799492Z` | `d9355be7-1993-45bd-8b88-2eb319607f21` | `atmFraudAssessment=APPROVED` | `ATM-V1` |
| `SYNB584BAA68` | `2026-11-23T10:44:06.299194215Z` | `faee8275-dfb3-4a51-b3d7-c481a24319a4` | `atmFraudAssessment=BLOCKED` | `ATM-V1` |

Both entries originate from `com.fraudengine.authorization.AtmRuleAssessmentController` with `level=INFO`, `clientName=payment-gateway` and `service=fraud-service`. The approved record includes `traceId=c87663d693d56631ff1978d8b135764a`; the blocked record includes `traceId=245da0329a5feafb5c962716339ace04`. Each timestamp is consistent with the SAST terminal and UI time (UTC+02:00). **This closes the original `sourceFraudVerification=REQUIRES_SERVICE_TRACE` follow-up for these two transactions only**; the message printed by the historical script remains a correct reminder that its own run does not internally establish source log correlation.

### C2. Independent read-only payment/evidence SQL join

The operator's `LEFT JOIN payment_atm_fraud_evidence e ON e.payment_id = p.payment_id`, constrained by both RRNs, returned exactly **`(2 rows)`**:

| RRN | Payment UUID | Authorization | Issuer code | Joined fraud UUID | Policy | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| `SYNE3DB45774` | `2d60cfb9-034d-380f-9215-a7b6833a1f67` | `APPROVED` | `00` | `d9355be7-1993-45bd-8b88-2eb319607f21` | `ATM-V1` | `APPROVED` |
| `SYNB584BAA68` | `9cc610f4-d2e4-37c8-a613-0d44d8b9dae5` | `DECLINED` | SQL `NULL` | `faee8275-dfb3-4a51-b3d7-c481a24319a4` | `ATM-V1` | `BLOCKED` |

Actual joined `rule_outcomes` JSONB:

```json
{
  "approved": [
    {"ruleName":"AMOUNT_THRESHOLD","triggered":false},
    {"ruleName":"COUNTRY_BLOCKLIST","triggered":false},
    {"ruleName":"TIME_OF_DAY","triggered":false}
  ],
  "blocked": [
    {"ruleName":"AMOUNT_THRESHOLD","triggered":false},
    {"ruleName":"COUNTRY_BLOCKLIST","triggered":true}
  ]
}
```

The `approved` and `blocked` wrapper keys above are **presentation labels** grouping the two independent JSONB arrays; they are not a claim about the database schema or a literal SQL result. The blocked transaction has **no `TIME_OF_DAY` rule result**: early blocking is not misrepresented as an evaluation. The blocked **terminal ISO `05` is not the issuer code**; the database confirms issuer response `NULL`.

**Cross-layer equality:** both RRNs, both payment UUIDs, both fraud correlation UUIDs, both `ATM-V1` decisions and actual evaluated-rule results match the previous terminal and authenticated React evidence. No database write, service restart, new synthetic ATM payment or secret rotation was required.

**Remaining provenance caveat:** local `git rev-parse HEAD` and independently checked original workstation screenshot SHA-256 were not furnished. This does not invalidate the transaction-specific runtime checks but prevents asserting that the operator's executing checkout SHA was proven. Production issuer, cash dispense, settlement, live device protocol/certification and other acceptance tests remain out of scope or independently open.

## Reproduction commands - historical verified evidence, read-only

These checks are **read-only**; do not generate more transactions or rotate credentials.

```bash
# Local operator: identify the actual checked-out revision.
git rev-parse HEAD

# Inspect only matching preexisting fraud decisions; do not upload unfiltered logs.
docker compose -f docker-compose.yml logs --since=2026-11-23T12:42:00+02:00 --no-color fraud-service \
  | grep -E 'd9355be7-1993-45bd-8b88-2eb319607f21|faee8275-dfb3-4a51-b3d7-c481a24319a4' \
  | cut -c 1-350

# Requires existing payment-demo database; read-only join, no schema changes.
(
  set -a
  source .local/atm-secrets.env
  set +a
  docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db \
    psql -U payment_demo -d payment_demo -c \
    "SELECT p.rrn, p.payment_id, p.authorization_status, p.issuer_response_code,
            e.correlation_id, e.policy_version, e.final_verdict
       FROM payment_lifecycle p
       LEFT JOIN payment_atm_fraud_evidence e ON e.payment_id = p.payment_id
      WHERE p.rrn IN ('SYNE3DB45774','SYNB584BAA68')
      ORDER BY p.rrn;"
)
```

The above log matches and SQL JOIN were **observed and verified on 23 November**. If repeating on another machine yields no matching old logs, treat missing local log retention as an evidence-reproduction limitation rather than retroactively invalidating the recorded operator output. Secrets, raw ISO/card fields and private configuration must remain excluded from shared evidence. Preserve payment/demo and main PostgreSQL volumes.
