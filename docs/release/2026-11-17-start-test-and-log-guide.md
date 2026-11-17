# Local startup, automated ATM tests and fraud log interpretation

> **Status (17 November 2026):** Spec 09 synthetic local ATM approval was **operator-observed PASS** with a real authenticated fraud-service: RRN `SYN000000904`, ISO `0210/00`, payment PostgreSQL `APPROVED` / issuer `00`, matching payment/fraud-service correlation ID and listener cleanup. This guide is for repeatable local validation, **not** a real-bank or production deployment. TC-09-010 onward remain unverified unless the [test catalogue](../specs/09-payment-lifecycle-test-cases.md) and [evidence ledger](../specs/09-payment-lifecycle-test-evidence.md) report new evidence.

## 1. Architecture and boundaries

```text
Synthetic ATM TCP client
        | ISO 8583 0200 (synthetic, no PAN/PIN/track data)
        v
Host-JVM SyntheticAtmLocalServerMain (127.0.0.1:19090)
        | HTTP POST /api/v2/atm/assessments + X-API-Key + X-Correlation-ID
        v
Root Compose api-gateway (127.0.0.1:8080)
        v
Root Compose fraud-service (internal only)
        | Authenticated SYSTEM principal: payment-gateway
        | ATM-V1 rules: AMOUNT_THRESHOLD, TIME_OF_DAY, COUNTRY_BLOCKLIST
        v
APPROVED / BLOCKED / UNAVAILABLE fraud outcome
        |
        v
Payment simulation (synthetic issuer; not real funds/dispense)
        |
        +--> Isolated payment-demo PostgreSQL (127.0.0.1:5434)
        |
        v
Synthetic ISO 0210 response (DE39)
```

There are **two independent Compose projects**: root `docker-compose.yml` (fraud-service + gateway and dependencies), and `docker-compose.payment-demo.yml` (payment demo PostgreSQL, separate network, stable retained data volume). The host JVM connects them through loopback. Do **not** remove their volumes, run `down -v`, switch between unrelated container engines, or point this fixture at live customer/payment data. The merchant admin/BFF is separate and is not part of this ATM-only run.

The original [fixture-only smoke](2026-11-20-local-smoke-runbook.md) can inject `SYNTHETIC_DEMO_FRAUD_VERDICT`. **That does not test the real fraud-service.** This guide uses the authenticated `run` workflow.

## 2. Prerequisites

- Linux/Ubuntu or equivalent Bash, Python 3, `ss` (iproute2), Java **25**, Maven, Docker-compatible Compose, `grep`, `jq` (optional).
- Repository checked out on `spec/09-payment-lifecycle-recovery` or a branch containing the scripts; check `git status` before `git pull --ff-only`. Pulling changes does **not** alter local secrets.
- The root fraud stack may need Kafka, schema registry, Redis and PostgreSQL healthy before fraud-service/gateway start. Existing frontend/Keycloak need not be started for the ATM-only test.
- The isolated payment database must be initialized using the **existing** password (its SQL init scripts run only on first initialization). Do not invent a new password if the data volume already exists.
- Avoid `set -x`, printing secrets, `docker compose config` in public logs, or copying full log files.

## 3. Start the running services

From the repository root:

```bash
# Confirm the same Docker/Podman-compatible engine/context as before.
docker compose -f docker-compose.yml ps
docker compose -f docker-compose.payment-demo.yml ps

# Inspect existing service status; only start missing services.
docker compose -f docker-compose.yml up -d fraud-service api-gateway
```

The root Compose starts dependencies according to `depends_on`; some can take time to become healthy. If the payment DB is not running, the demo Compose needs `SYNTHETIC_PAYMENT_DB_PASSWORD` from your **existing protected local store** (see next section):

```bash
# Requires .local/atm-secrets.env previously created by bootstrap.
# This file is locally generated, restricted to 0600, and gitignored.
set -a
source .local/atm-secrets.env
set +a
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
unset API_KEY_PAYMENT_GATEWAY SYNTHETIC_PAYMENT_DB_PASSWORD
```

The variable `API_KEY_PAYMENT_GATEWAY` is used by fraud-service at **initial client creation only**. Its API key is stored as a hash in fraud PostgreSQL; changing the environment variable **does not rotate** the existing identity. To recreate fraud-service with the protected key after bootstrap, `bash scripts/local-atm.sh compose-up` is an opt-in command (and requires its dependencies already healthy).

Verify services:

```bash
docker compose -f docker-compose.yml ps fraud-service api-gateway
docker compose -f docker-compose.payment-demo.yml ps payment-demo-db
curl -fsS http://127.0.0.1:8080/actuator/health
```

The root stack does **not** publish fraud-service directly to the host. API tests use the gateway at `127.0.0.1:8080`. The payment DB publishes only on host loopback port `5434`.

### First-time credential adoption (once)

Use your **existing registered SYSTEM key**, not a new random key in an already-initialized fraud database:

```bash
python3 scripts/local-secrets.py bootstrap
```

The command adopts `SYNTHETIC_ATM_FRAUD_SYSTEM_KEY` and `SYNTHETIC_PAYMENT_DB_PASSWORD` from the caller's environment, or securely prompts for missing inputs. It verifies the SYSTEM key with a real authenticated HTTP request **before** storing it in `.local/atm-secrets.env` (0600; parent directory 0700). It refuses to overwrite existing secrets.

**Normal subsequent starts do not run bootstrap again:**

```bash
bash scripts/local-atm.sh verify
# Expected: SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.
```

For an existing stored key that no longer works, see [credential recovery and authorised rotation](2026-11-17-local-atm-credentials.md); do not regenerate keys automatically or delete database records. The manual `bootstrap --fresh-system-key` path is ONLY for a confirmed empty fraud API-key database.

## 4. Build and run an automated actual-fraud ATM smoke

```bash
# Build current classes after source changes:
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress

# Check there is no old persistent JVM on the ATM loopback port:
ss -ltnp 'sport = :19090'

# Use a NEW 12-character synthetic RRN every time for a fresh assessment.
# SYN000000901–904 have been used; SYN000000905 is an example, only if unused.
bash scripts/local-atm.sh run SYN000000905 00
```

The one-shot `run` operation automatically: loads the protected credentials; verifies actual fraud-service HTTP 200; refuses to replace an existing TCP listener; starts `SyntheticAtmLocalServerMain` as a **separate JVM**; polls for loopback port 19090; runs `SyntheticAtmLiveSmokeMain`; checks the ISO reply and persisted payment row; terminates only its own listener; leaves a protected `.local/atm-runtime.*.log` for diagnostics.

Expected **approval-path** summary:

```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

Interpretation: `response=00` = ATM's ISO 0210 DE39 approval; `persistedAuthorization=APPROVED` = durable application payment state; `persistedIssuerCode=00` = synthetic issuer result; `sourceFraudVerification=REQUIRES_SERVICE_TRACE` is an intentional **static reminder** to inspect the real fraud-service separately. It is **not** a failed verification and is not proof of the source by itself.

Check JVM cleanup after command exits:

```bash
ss -ltnp 'sport = :19090'
# Expect header only: no process LISTENing on 19090.
```

For deliberate same-process and process-restart replay experiments, use `bash scripts/local-atm.sh start` in one terminal, `bash scripts/local-atm.sh smoke <RRN> <ISO_CODE>` in another, and explicitly manage restart. **Do not rerun an existing RRN to test a different fraud decision**: the stored authorization can be replayed without reassessment.

## 5. Read actual payment and fraud-service logs

### Payment host JVM

```bash
# Reads only sanitized request/decision messages from the newest private log.
grep 'atmFraudAssessment=' "$(ls -t .local/atm-runtime.*.log | head -1)"
```

Example observed for RRN `SYN000000904`:

```text
atmFraudAssessment=REQUEST correlationId=53d9d377-61f4-4424-9b4f-d9139408e90c
atmFraudAssessment=APPROVED correlationId=53d9d377-61f4-4424-9b4f-d9139408e90c
```

### Real fraud-service controller

```bash
docker compose -f docker-compose.yml logs --since=15m fraud-service \
  | grep 'atmFraudAssessment='
```

Each JSON record is a **fraud assessment event**, not necessarily a distinct financial transaction. Some may be direct verification probes from `bootstrap` or `verify`. To identify your actual payment test, **match the exact `correlationId`**, not merely `APPROVED` or timestamp. One verified operator example:

```text
@timestamp=2026-11-17T08:04:01.95245262Z
message=atmFraudAssessment=APPROVED correlationId=53d9d377-61f4-4424-9b4f-d9139408e90c policyVersion=ATM-V1
clientName=payment-gateway
traceId=264fb92d0092cad09de2446fd6b03047
spanId=7657b0a841aa9c29
```

`08:04:01Z` is **UTC**, corresponding to **10:04:01 South Africa time (SAST, UTC+02:00)**. The ID shared with the host payment log proves the fraud client/controller request correlation for that attempt.

### Structured log field reference

| Field | Meaning / evidence |
| --- | --- |
| `@timestamp` | Event UTC time (trailing `Z`); convert to local time when comparing shell events. |
| `message` / `atmFraudAssessment=APPROVED` | Actual controller decision reported by fraud service; fraud approval permits the later *synthetic* issuer stage, **not** cash dispense or settlement. |
| `correlationId` | Opaque UUID from payment client's `X-Correlation-ID`; match to host runtime `REQUEST` and decision. |
| `policyVersion=ATM-V1` | Applicable channel-specific policy version; not evidence that all broader fraud rules ran. |
| `clientName=payment-gateway` | Validated SYSTEM API client, not an individual human or PAN. |
| `logger_name` | Emitting Java class, e.g. `AtmRuleAssessmentController`. |
| `thread_name` | Request handler thread, e.g. `tomcat-handler-160`; **not** a transaction ID. |
| `level=INFO` / `level_value=20000` | Routine log severity; **20000 is not an HTTP status code**. |
| `traceId` and `spanId` | OpenTelemetry trace/span identities within the fraud-service; independently verify cross-service distributed trace propagation before claiming it. |
| `appName` / `service` | The component producing the log entry. |

Use `jq` to make JSON logs readable when installed:

```bash
docker compose -f docker-compose.yml logs --no-log-prefix --since=15m fraud-service \
  | jq -Rr 'fromjson? | select(.message | contains("atmFraudAssessment=")) | [.["@timestamp"], .message, .clientName, .traceId] | @tsv'
```

To narrow a specific matched UUID:

```bash
docker compose -f docker-compose.yml logs --since=30m fraud-service \
  | grep '53d9d377-61f4-4424-9b4f-d9139408e90c'
```

**Important:** A matching `correlationId` validates application request correlation. It does not, by itself, establish distributed OpenTelemetry parent/child spans through the gateway. Also, five fraud-controller `APPROVED` lines may include credential health probes; do not claim five ATM withdrawals.

## 6. What to test and how to record it

| Scenario | Command or prerequisite | Expected acceptance | Evidence status on 2026-11-17 |
| --- | --- | --- | --- |
| Normal approval | `bash scripts/local-atm.sh run <UNUSED_RRN> 00` | ISO `0210/00`, durable `APPROVED`, synthetic issuer `00`; matching fraud-service `APPROVED` UUID | **Operator-observed PASS** for `SYN000000904`; TC-09-009, 015 |
| Same-identity replay | Persistent `start` + repeated `smoke` with *same* identity | Same durable response, no new assessment/issuer side effects | Prior local replay observed; downstream counts still not independently proven |
| Fraud BLOCKED | First configure a **real ATM-eligible blocking rule**, then NEW RRN, expected `05` | Real fraud-controller `BLOCKED`; durable `DECLINED`; no synthetic issuer invoked | **OPEN**, TC-09-010. `05` alone is not enough |
| Fraud unavailable | Controlled outage/timeout with new RRN, expected `91`; requires an outage-safe harness (current `run` preflight requires HTTP 200) | Durable `UNKNOWN`; no synthetic issuer invocation | **OPEN**, TC-09-011. Historical HTTP 401s are not a controlled outage |
| Conflicting RRN | Controlled change in payload for previously used transaction identity | Reject conflict instead of replaying unrelated success | **OPEN**, TC-09-012 |
| Reversal/dispense recovery | Use dedicated Spec 09 scenarios/tests | Correct `0420/0430` original linkage and recovery without duplicated compensation | **OPEN/PARTIAL**, TC-09-013 |
| Outbox/load and latency | Dedicated tests and instrumentation | Durable event integrity, measured p95/p99, controlled failures | **OPEN**, TC-09-014 |

There is **no safe claim** that a local `run <RRN> 05` by itself causes BLOCKED: it merely changes the verifier's expected code and will fail unless the real ATM rule policy actually returns BLOCKED.

Local observations must be marked **OPERATOR OBSERVED**, not GitHub Actions CI-verified. For Java/CI verification use:

```bash
# Full reactor build + tests locally (needs appropriate container runtime):
mvn verify -B --no-transfer-progress

# Fast credential script tests (no services required):
bash -n scripts/local-atm.sh
python3 -m unittest discover -s scripts -p 'test_local_secrets.py' -v
```

Corresponding workflows: [full selective CI](../../.github/workflows/ci.yml) and [local credentials](../../.github/workflows/local-credential-check.yml). Only label CI passing after checking actual job/test results for the exact commit.

## 7. TC-09-010 — authenticated real-policy BLOCKED test

A reproducible **actual fraud-service**, not injected HTTP stub, decline can be exercised using a *server-owned synthetic terminal-country fixture*. The default country-blocklist configuration contains `NG,KP,IR`; `ZA` remains the original approval context. This is **test-only synthetic data**, not a statement about a real customer's jurisdiction or risk.

The new scripts require the **current** running ATM-V1 policy itself to confirm that synthetic `NG` is BLOCKED *before* an ISO request is sent. If administrators have changed the fraud rule configuration, the preflight fails and no transaction is submitted. No shared fraud-rule/database configuration is mutated. The configured terminal context comes from the operator's trusted test fixture, **not** an ISO user-supplied country field.

```bash
# Update branch after checking local changes. Keep fraud-service/gateway and
# payment-demo PostgreSQL running, and stop the old ATM listener on port 19090.
bash scripts/local-atm.sh verify-blocked
# Expected: Real ATM-V1 fraud preflight: BLOCKED (synthetic country NG).

# Optional after source changes:
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress

# New 12-character RRN only. Use 905 only if it has never been processed locally.
bash scripts/local-atm.sh run-blocked SYN000000905
```

`run-blocked` sets `SYNTHETIC_ATM_COUNTRY=NG` **only for its new host payment runtime** and automatically delegates to the existing one-shot `run <RRN> 05` workflow, including credential verification, readiness, durable DB assertions and owned JVM cleanup. The real controller should log `atmFraudAssessment=BLOCKED` with the **same correlation UUID** as the payment client; the synthetic ATM should receive `0210/05`, with `persistedAuthorization=DECLINED` and `persistedIssuerCode=NONE` (no issuer response). If the real rule is not blocking, the script fails before ISO submission.

```text
mode=SEPARATE_ATM_RUNTIME response=05 persistedAuthorization=DECLINED persistedIssuerCode=NONE sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

**Acceptance evidence still required:** provide the actual CLI result, post-run `ss -ltnp 'sport = :19090'`, matched payment `REQUEST`/`BLOCKED` and fraud-service `BLOCKED policyVersion=ATM-V1 clientName=payment-gateway` correlation UUIDs. The implementation routes non-approved fraud results back **before** calling the issuer resolver; the existing controlled HTTP/PostgreSQL test asserts the issuer call count. A separate live issuer-call counter has **not** been instrumented, so do not misrepresent a null issuer code as a fully independent runtime invocation-count proof. TC-09-010 remains OPEN until operator test results and sufficient issuer-bypass evidence are recorded.

## 8. Troubleshooting

| Symptom | Likely cause and action |
| --- | --- |
| `set: pipefail: invalid option name` | CRLF checkout of shell file. `sed -i 's/\\r$//' scripts/local-atm.sh`, then `bash -n scripts/local-atm.sh`. `.gitattributes` enforces LF for future checkouts. |
| HTTP `401` / synthetic ISO `91` | Service rejects SYSTEM key. `bash scripts/local-atm.sh verify`; use protected **registered** key. `ApiKeyDataSeeder` skips existing clients. Stop old host JVM before retry, use unused RRN. |
| `19090` already listening | Existing JVM was not stopped; inspect `ss -ltnp 'sport = :19090'`, stop only the owning payment listener. |
| `response=91` on repeated RRN | Earlier `UNKNOWN` may have been durably persisted. Use a **fresh** RRN for new assessment rather than overwriting database records. |
| Payment database authentication failure | Existing DB volume retains initialized password; bootstrap must store the original valid payment DB credential. Do not delete volume. |
| No matching fraud UUID | Inspect freshest private payment log, exact timestamp/UUID and server log window; preflight `verify` requests use separate IDs and are not ISO transactions. |
| No logs in `--since=15m` | Test may be outside window; widen date range, but avoid exporting unredacted logs. |

## 9. Maintenance and security

Do not put raw API keys, `.local/` files, customer identifiers, ISO PAN/PIN/track fields, or personal transaction data into PRs, screenshots, tickets or GitHub CI output. Keep synthetic examples and sanitized UUIDs only. Attach results to [Spec 09 test cases](../specs/09-payment-lifecycle-test-cases.md) and [evidence](../specs/09-payment-lifecycle-test-evidence.md). Document *what ran, date/time, RRN, observed ISO/DB outcomes, correlated UUID and process/CI status* while distinguishing pending tests from passing ones.

For additional low-level setup and credential rotation details: [credential runbook](2026-11-17-local-atm-credentials.md), [ATM V2 adapter runbook](2026-11-20-local-atm-v2-integration.md), and [Spec 09](../specs/09-payment-lifecycle-reversals-recovery.md).
