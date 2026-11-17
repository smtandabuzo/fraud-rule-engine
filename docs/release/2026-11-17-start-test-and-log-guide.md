# Local startup, automated ATM tests and fraud log interpretation

> **Status (17 November 2026):** Spec 09 synthetic local ATM approval was **operator-observed PASS** with a real authenticated fraud-service: RRN `SYN000000904`, ISO `0210/00`, payment PostgreSQL `APPROVED` / issuer `00`, matching payment/fraud-service correlation ID and listener cleanup. This guide is for repeatable local validation, **not** a real-bank or production deployment. TC-09-010 and TC-09-011 have subsequently received operator-observed local acceptance; remaining cases require verification per the [test catalogue](../specs/09-payment-lifecycle-test-cases.md) and [evidence ledger](../specs/09-payment-lifecycle-test-evidence.md) report new evidence.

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
| Fraud BLOCKED | Actual ATM-V1 country rule; `run-blocked <UNUSED_RRN>` | Real fraud-controller `BLOCKED`; ISO `0210/05`, durable `DECLINED`, issuer code `NONE` | **Operator-observed PASS** 2026-11-17 TC-09-010; independent live issuer invocation count outstanding |
| Fraud unavailable | Opt-in controlled outage with fresh RRN: `run-unavailable <UNUSED_RRN>` | ISO `0210/91`, durable `UNKNOWN`, restored fraud-service HTTP `200` | **Operator-observed PASS** 2026-11-17 TC-09-011; raw runtime excerpt not independently captured |
| Conflicting RRN | `run-conflict SYN000000907`: same terminal/RRN/STAN/DE7, changed amount 10000 → 11000 | First ISO `0210/00`, conflict fails closed `0210/91`; durable original `APPROVED`/issuer `00` remains unchanged | **OPERATOR OBSERVED PASS** 2026-11-17 TC-09-012; downstream invocation counts and exact-head Java CI remain unverified |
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

### End-to-end execution workflow (operator verified 2026-11-17)

```text
Start TC-09-010
      |
      v
Verify real fraud-service and SYSTEM credentials
      |
      v
Confirm ATM-V1 returns BLOCKED for synthetic NG fixture
      |  (read-only preflight; stop if policy does not block)
      v
Start owned payment JVM / loopback ATM listener
      |
      v
Send synthetic ISO 8583 0200 (fresh RRN)
      |
      v
Real fraud-service returns BLOCKED
      |  (same opaque correlation UUID in client and controller)
      v
Payment declines transaction (no synthetic issuer decision)
      |
      v
Persist DECLINED in isolated PostgreSQL
      |  (issuer response code NONE)
      v
Return ISO 8583 0210 / DE39 = 05
      |
      v
Run separate-process ISO + database smoke verifier
      |
      v
Stop owned payment JVM; confirm port 19090 free
```

**Observed local outcome:** the operator used `SYN000000905`, received `response=05 persistedAuthorization=DECLINED persistedIssuerCode=NONE`, and matched `atmFraudAssessment=BLOCKED` correlation UUID `6a40f449-67d1-4070-9780-eea5d73601fa` between the host payment client and real fraud-service (`ATM-V1`, authenticated `payment-gateway`). Post-run port 19090 had no listener. TC-09-010 is **OPERATOR OBSERVED PASS**; a separate live issuer invocation counter has not been captured. See [the evidence register](../specs/09-payment-lifecycle-test-evidence.md).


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

**Repeat-run acceptance evidence:** for each new RRN, provide the actual CLI result, post-run `ss -ltnp 'sport = :19090'`, matched payment `REQUEST`/`BLOCKED` and fraud-service `BLOCKED policyVersion=ATM-V1 clientName=payment-gateway` correlation UUIDs. The implementation routes non-approved fraud results back **before** calling the issuer resolver; the existing controlled HTTP/PostgreSQL test asserts the issuer call count. A separate live issuer-call counter has **not** been instrumented, so do not misrepresent a null issuer code as a fully independent runtime invocation-count proof. The original TC-09-010 local end-to-end scenario passed on 2026-11-17; independent live issuer invocation counting remains a separate evidence limitation.

## 8. TC-09-011 — controlled real fraud-service outage and automatic recovery

**Destructive to availability, not to data:** this test intentionally stops the `fraud-service` container in the **current root Compose project**, so other local fraud requests may fail temporarily. Execute **only on an isolated local development stack with no real users or concurrent merchant tests**, never in production/shared environments. Do **not** remove volumes or alter persistent API keys. The command refuses to run unless the operator explicitly opts in.

The one-shot `run` command always verifies fraud-service before starting the payment JVM; therefore stopping fraud-service *before* calling `run` would only test that preflight. The dedicated runner instead starts an owned ATM listener *while fraud is healthy*, stops only the previously running fraud-service, confirms it stopped, and then sends a fresh synthetic ISO `0200` directly to the already-running listener. It verifies the wire and PostgreSQL state through `SyntheticAtmLiveSmokeMain` and uses shell exit/signal traps to restart fraud-service even if the smoke fails.

```bash
# At repository root. Check the correct local Compose context first.
docker compose -f docker-compose.yml ps fraud-service api-gateway
docker compose -f docker-compose.payment-demo.yml ps payment-demo-db
ss -ltnp 'sport = :19090'  # Should show no listener.

# After pulling the branch and, if needed, rebuilding the Java modules:
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress

# Explicit operator approval: temporarily stop local fraud-service.
# RRN SYN000000906 is just an example; use ONLY if still unused locally.
SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES \
  bash scripts/local-atm.sh run-unavailable SYN000000906
```

Expected verifier output **only if the current fraud-service is truly unavailable during the ISO request**:

```text
mode=SEPARATE_ATM_RUNTIME response=91 persistedAuthorization=UNKNOWN persistedIssuerCode=NONE sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

The wrapper should then print:

```text
Restoring existing fraud-service container (no rebuild, no volume changes)...
Recovery verified: authenticated fraud-service ATM V2 endpoint HTTP 200.
```

The safety mechanisms are: explicit `SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES` opt-in; `flock` to prevent simultaneous outage runners; prerequisite already-running fraud-service and gateway; no occupied listener port; stored SYSTEM credential preflight before outage; bounded listener readiness; `docker compose stop -t 10 fraud-service` (no `down`, no `-v`, no database changes); verify original container actually stopped before ISO request; and `docker compose start fraud-service` plus an authenticated recovery probe on normal completion, script error, or handled interrupt. The runner keeps private logs in ignored `.local/atm-outage.*.log`, mode 0600, and checks port 19090 is closed at the end.

**Important interruption limitation:** no shell trap can guarantee restoration after `SIGKILL`, host failure, terminal power-off or Docker daemon failure. If recovery confirmation fails, immediately check `docker compose -f docker-compose.yml ps fraud-service`, restore with `docker compose -f docker-compose.yml start fraud-service`, and inspect sanitized logs. The script will report failure rather than silently claim a successful restore.

**Evidence requirements for TC-09-011:** report the exact command exit/result, ISO `0210/91`, payment DB `UNKNOWN` and issuer `NONE`, payment runtime `atmFraudAssessment=UNAVAILABLE` (or error evidence showing unavailable dependency), the fact the fraud-service was intentionally stopped (so there will be **no successful controller assessment for that same UUID** during outage), post-run no listener on 19090, and independent recovery HTTP `200`. A prior HTTP `401` credential failure is **not** controlled backend unavailability and cannot close this case. Issuer resolver bypass is asserted in the controlled stub-backed integration test; it has not yet been independently counted in the live local scenario.

```bash
ss -ltnp 'sport = :19090'
docker compose -f docker-compose.yml ps fraud-service api-gateway
grep 'atmFraudAssessment=' "$(ls -t .local/atm-outage.*.log | head -1)"
bash scripts/local-atm.sh verify
```

**Current status:** **operator-observed PASS** (2026-11-17) for controlled outage + recovery, and the dedicated script CI was independently verified PASS ([run #44062422356](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44062422356)). The operator shared the runner's final success lines and a separate HTTP `200`/no-listener check; the complete original ISO verifier line and private JVM trace were not separately provided. See [TC-09-011 evidence](../specs/09-payment-lifecycle-test-evidence.md).

## 9. TC-09-012 — same-identity, changed-amount conflict (automated)

The payment command's stable identity is `(terminalId, RRN, STAN, DE7)`, while its SHA-256 request fingerprint **also includes amount, currency and processing code**. Therefore changing only the synthetic amount while retaining the external identity must **not** replay the original `APPROVED` result for the changed request.

```text
TC-09-012
    |
    v
Verify live ATM-V1 SYSTEM key (HTTP 200)
    |
    v
Start owned loopback JVM
    |
    v
Send original synthetic 0200 / amountMinor=10000 / fresh RRN
    |
    v
Assert original ISO 0210/00, PostgreSQL APPROVED + issuer 00
    |
    v
Capture immutable original payment snapshot
    |
    v
Send second 0200 / SAME terminal, RRN, STAN, DE7
                 DIFFERENT amountMinor=11000
    |
    v
Expect fail-closed ISO 0210/91 (NOT a replayed 00)
    |
    v
Re-read PostgreSQL; assert original snapshot unchanged
    |
    v
Stop owned JVM and verify port 19090 is free
```

The `91` code is a **generic fail-closed response** from the loopback listener after catching a repository identity conflict or another runtime failure; it is *not* a dedicated ISO conflict reason code. We therefore test both the response and unchanged original record, and do not infer a distinct logged exception from `91` alone. The conflict verifier uses the existing real PostgreSQL backend, not a mocked repository, and does not delete/update earlier transaction records. It rejects RRNs with an already-persisted original before the scenario starts.

```bash
# Live fraud-service, gateway and isolated payment DB must be up.
# Stop an existing ATM listener, and rebuild after source changes:
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
ss -ltnp 'sport = :19090'

# EXAMPLE ONLY: SYN000000907 must be UNUSED in this payment-demo DB.
bash scripts/local-atm.sh run-conflict SYN000000907
```

The wrapper starts `SyntheticAtmLocalServerMain`, runs the normal `SyntheticAtmLiveSmokeMain` approval verifier first, invokes `SyntheticAtmConflictSmokeMain` for the changed amount in the **same server process**, then cleans up its listener. The latter compares the original database record immediately before and after the conflicting request.

**Expected output (not yet observed locally):**

```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
mode=SEPARATE_ATM_CONFLICT conflictResponse=91 originalAuthorization=APPROVED originalIssuerCode=00 originalAmountMinor=10000 conflictingAmountMinor=11000 originalRecordUnchanged=true reason=CONFLICT_INFERRED_FROM_PRESERVED_IDENTITY_AND_FINGERPRINT
```

Then confirm `ss -ltnp 'sport = :19090'` is empty and inspect the most recent protected payment-runtime log for exactly **one** actual fraud assessment on the original RRN; an absence of a second assessment would support (but not independently instrument) the no-extra-call claim. Only the original approval should have a fraud-service correlation UUID. Any code path that returns `00` for the changed amount or changes the durable original state is an acceptance failure.

**Status: OPERATOR OBSERVED PASS (2026-11-17, RRN `SYN000000907`).** Original ISO `00` and approved PostgreSQL record; changed-amount ISO `91` with `originalRecordUnchanged=true`; both Maven runs successful and post-run port 19090 free. Independent downstream invocation counts and exact-head Java CI remain unverified. See [TC-09-012 catalogue](../specs/09-payment-lifecycle-test-cases.md) and [evidence ledger](../specs/09-payment-lifecycle-test-evidence.md).

## 10. TC-09-013 — durable simulated dispense failure and reversal-intent recovery (partial)

This first increment intentionally **does not** claim that a real or synthetic network reversal was processed. Existing `AtmSimulationReversalFactory` can build `0420` and validate `0430` message correlation, and `SyntheticPaymentLifecycle` already separates authorization, dispense and reversal statuses. But the current running payment loopback listener handles `0200/0210` only; there is **no authenticated 0420/0430 reversal business endpoint, durable compensation ledger or authoritative reversal reconciliation**.

The new verifier tests a narrower, independently useful **durable reversal intent** lifecycle on the isolated payment PostgreSQL database:

```text
Verify real fraud-service SYSTEM key (HTTP 200)
  → start owned ATM payment JVM (loopback 19090)
  → send original synthetic ISO 0200 with an UNUSED RRN
  → verify ISO 0210/00 and persisted authorization APPROVED, issuer 00
  → simulate dispense start: NOT_STARTED → PENDING
  → simulate failed dispense: PENDING → FAILED
  → record reversal intent: NOT_REQUIRED → PENDING (durable CAS transitions)
  → validate 0420 FORMAT and DE90 original MTI/STAN/DE7 and trusted IDs
  → exit stage verifier JVM; launch separate verifier JVM
  → reopen PostgreSQL, confirm APPROVED / FAILED / PENDING
  → attempt duplicate beginReversal: reject; verify identical durable row
  → stop owned ATM payment JVM and release port 19090
```

**Synthetic only.** No cash, funds debit or credit, reversal advice is sent or `0430` acknowledged; `reversal=PENDING` means an unresolved **intent**, not financial compensation. The separate verifier is a new JVM and DB connection, **not a forced crash/restart of the ATM listener**. It provides restart-read durability evidence, not outage/crash recovery or exactly-once financial effects.

From the repository root with running fraud-service/gateway and payment-demo DB:

```bash
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
ss -ltnp 'sport = :19090'    # Must have no listener
# Use SYN000000908 only if completely unused in the payment demo DB:
bash scripts/local-atm.sh run-dispense-recovery SYN000000908
ss -ltnp 'sport = :19090'
```

Expected *if locally accepted*:

```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
mode=DISPENSE_REVERSAL_STAGE authorization=APPROVED dispense=FAILED reversal=PENDING de90Correlation=VALID reversalAdvice=FORMAT_ONLY financialEffect=NONE
mode=DISPENSE_REVERSAL_RESTART_READ authorization=APPROVED dispense=FAILED reversal=PENDING originalStateUnchanged=true duplicateReversalRejected=true de90Correlation=VALID reversalAdvice=NOT_SENT compensation=NOT_EXECUTED
```

The test is intentionally one-shot and uses the existing `.local/atm-secrets.env` with permission restrictions, the running real fraud-service for the original authorization and the isolated existing PostgreSQL database. It **does not delete volumes**. A fresh RRN is necessary: it refuses to stage a second dispense/reversal intent once its row has left the initial state.

**Evidence and closure boundaries:** preserve the exact printed outputs and empty post-run port. CI must execute the new Java assertions. To close full TC-09-013, still implement and independently test **trusted original-data correlation before a reversal request, real simulated `0420/0430` handling and durable business acknowledgement, duplicate/concurrent advice fencing, timeout/UNKNOWN reconciliation, and recovery after genuine process termination**. Do not mark all of TC-09-013 PASS merely because this first slice succeeds.

## 11. Troubleshooting

| Symptom | Likely cause and action |
| --- | --- |
| `set: pipefail: invalid option name` | CRLF checkout of shell file. `sed -i 's/\\r$//' scripts/local-atm.sh`, then `bash -n scripts/local-atm.sh`. `.gitattributes` enforces LF for future checkouts. |
| HTTP `401` / synthetic ISO `91` | Service rejects SYSTEM key. `bash scripts/local-atm.sh verify`; use protected **registered** key. `ApiKeyDataSeeder` skips existing clients. Stop old host JVM before retry, use unused RRN. |
| `19090` already listening | Existing JVM was not stopped; inspect `ss -ltnp 'sport = :19090'`, stop only the owning payment listener. |
| `response=91` on repeated RRN | Earlier `UNKNOWN` may have been durably persisted. Use a **fresh** RRN for new assessment rather than overwriting database records. |
| Payment database authentication failure | Existing DB volume retains initialized password; bootstrap must store the original valid payment DB credential. Do not delete volume. |
| No matching fraud UUID | Inspect freshest private payment log, exact timestamp/UUID and server log window; preflight `verify` requests use separate IDs and are not ISO transactions. |
| No logs in `--since=15m` | Test may be outside window; widen date range, but avoid exporting unredacted logs. |

## 12. Maintenance and security

Do not put raw API keys, `.local/` files, customer identifiers, ISO PAN/PIN/track fields, or personal transaction data into PRs, screenshots, tickets or GitHub CI output. Keep synthetic examples and sanitized UUIDs only. Attach results to [Spec 09 test cases](../specs/09-payment-lifecycle-test-cases.md) and [evidence](../specs/09-payment-lifecycle-test-evidence.md). Document *what ran, date/time, RRN, observed ISO/DB outcomes, correlated UUID and process/CI status* while distinguishing pending tests from passing ones.

For additional low-level setup and credential rotation details: [credential runbook](2026-11-17-local-atm-credentials.md), [ATM V2 adapter runbook](2026-11-20-local-atm-v2-integration.md), and [Spec 09](../specs/09-payment-lifecycle-reversals-recovery.md).
