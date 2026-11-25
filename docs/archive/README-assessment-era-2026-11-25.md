# Fraud Rule Engine Service — Java Backend Engineering Assessment

![Java CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/ci.yml/badge.svg)
![Local credential checks](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/local-credential-check.yml/badge.svg)

> **Assessor entry point (22 November 2026):** [Project brief, Cash Devices relevance, live demonstration and architecture defence](docs/submission/2026-11-20/08-role-alignment-demo-and-architecture-defense.md). [Consolidated evidence pack](docs/submission/2026-11-20/README.md) records tested revisions, historical operator observations and remaining acceptance boundaries. PRs #31, #33, #34 and #35 are merged into `main` at `769c89a3`; a fresh local terminal → PostgreSQL → browser demonstration on final `main` is still an operator gate. Do not interpret this as a certified banking/physical ATM implementation.\n

**Selected assessment: Software Engineer III (Backend), Project 2 — Fraud Rule Engine Service.** Target position: **Capitec Software Engineer: Back-End III (Cash Devices)**. The required product processes *categorized transaction events*, applies fraud rules, **persists results**, and exposes **authenticated retrieval APIs**. The synthetic ATM/ISO 8583 lab in this repository is a **role-relevant extension**, not a substitute for these capabilities.

> **Focused assessor reproducibility update (24 November 2026):** For one non-destructive path from synthetic ATM requests through **React payment/fraud evidence → durable access audit → visual Prometheus → visual Grafana**, follow [Assessor demonstration, section E](docs/submission/2026-11-20/05-assessor-demonstration.md#e-one-path-assessor-reproduction--atm-audit-prometheus-and-grafana-24-november-2026). [Spec 12 local evidence](docs/specs/12-maker-checker-iso-policy-acceptance.md#operator-local-audit-and-payment-evidence--2324-november-2026) and [Spec 13 local evidence](docs/specs/13-atm-prometheus-grafana-acceptance.md#operator-local-reconciliation--24-november-2026-non-destructive) distinguish actual operator observations from disposable CI. Policy-changing security tests remain confined to disposable CI; the **comprehensive documentation re-review is deferred until all seven workstreams are finished**. The historical 22 November status above remains a dated snapshot, not the current local acceptance position.

> **Workstream 4 replay:** To view an actual gateway→fraud-service ATM span in Jaeger and run a synthetic-only **live gateway JSON-log privacy** check without customer data, follow [assessor demonstration section F](docs/submission/2026-11-20/05-assessor-demonstration.md#f-spec-14--opentelemetryjaeger-and-synthetic-only-structured-log-privacy) and the [Spec 14 acceptance register](docs/specs/14-opentelemetry-structured-logging-acceptance.md). The gateway traces successful requests but does not emit an application INFO event for each successful HTTP request. Live gateway privacy acceptance must be separately operator-observed after a rebuilt local gateway.

> **Assessor performance quick start — THREE options (24 November 2026):** [One-page ATM functional/performance demo guide](docs/submission/2026-11-20/10-assessor-atm-locust-quickstart.md) separates **local synthetic ISO payment → React evidence** from **ATM fraud-preflight HTTP Locust**. For performance evidence, the assessor may **(1) review permanently versioned historical CSV results with original run and checksums (no fork, no setup, no write access)** via [recorded performance evidence](docs/submission/2026-11-20/10-spec15-recorded-performance-evidence.md), **(2) manually run the dedicated disposable GitHub workflow if authorized**, or **(3) fork and execute the same workflow independently**. The strongest prior 10-user run had **0 HTTP failures but p95 1,200 ms (FAIL against 750 ms)**; the 20-user exploration also failed. **No performance-acceptance PASS is claimed.** Older GitHub artifact ZIPs are temporary; original synthetic Locust stage CSVs are versioned in the evidence directory.\n\n> **Workstream 5 — safe performance demonstration:** A separate [Spec 15 ATM Locust benchmark](docs/specs/15-atm-locust-performance-acceptance.md) runs **only via an opt-in, empty GitHub-hosted CI runner** and captures actual gateway preflight RPS, p95/p99, error rate and Prometheus resource samples. Follow [assessor demonstration, section G](docs/submission/2026-11-20/05-assessor-demonstration.md#g-spec-15--repeatable-atm-preflight-performance-demonstration-isolated-ci). **Never run load on retained assessor volumes; general fraud Locust stress reports are not ATM measurements.** No performance PASS is claimed without a successful independent operational benchmark.\n\n### Start here — satisfy the selected backend brief

| Requirement | Implemented module / API |
| --- | --- |
| Categorized inputs | MCC-validated REST `POST /api/v1/evaluations/assess`, Avro Kafka `TransactionReceived` consumer |
| Rule evaluation | `FraudRuleEngine` and configurable `engine/rules/`; individual rule results and APPROVED / FLAGGED / BLOCKED scoring |
| Durable result | PostgreSQL `fraud_evaluations` and transactionally persisted outbox event |
| Retrieval | `GET /api/v1/evaluations/{evaluationId}`, paginated/filterable `GET /api/v1/evaluations`, and restricted `GET /api/v1/evaluations/stats` |
| Runnable image | [fraud-service/Dockerfile](fraud-service/Dockerfile) — multi-stage Java 25, non-root runtime; dependent stack in [docker-compose.yml](docker-compose.yml) |
| Build / test | `docker compose build fraud-service`, `docker compose up -d fraud-service api-gateway`, `mvn verify -B --no-transfer-progress` (requires Docker/Testcontainers) |

**Assessor guide and production hardening:** [Software Engineer III submission readiness](docs/SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md) maps each brief requirement to code, records **what is genuinely verified**, provides a review path, and details the security, deployment, data-integrity, observability and operational work needed for production. **Verification (18 November 2026):** local operator-reported Docker image build, healthy fraud-service/gateway and authenticated categorized POST→persist→GET smoke **PASS** on an **existing development environment**; new-host/empty-database bootstrap and production deployment are **not** verified. See the [operator evidence and limitations](docs/SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md#18-november-2026--operator-verified-local-docker-and-live-fraud-assessment).

### Fresh assessor setup — no existing database or credentials required

On a **new isolated developer machine, dedicated Docker context or clean checkout with no existing Compose project/volumes**, you can bootstrap an entirely new local fraud engine. Prerequisites: Git, Python 3, Docker Engine + Docker Compose v2 and access to the container/Maven registries. **No host Java or Maven is required to run the containerized application**; Java 25 and Maven are needed only for host-side `mvn verify`.

```bash
git clone https://github.com/smtandabuzo/fraud-rule-engine.git
cd fraud-rule-engine
# This MUST be a fresh environment; never use this against the existing ATM lab.
test ! -e .env
python3 scripts/assessor-bootstrap.py
docker compose -f docker-compose.yml config --quiet
docker compose -f docker-compose.yml up -d --build --wait fraud-service api-gateway
curl -fsS http://127.0.0.1:8080/actuator/health
# Generated .env is local, mode 0600, gitignored; no API key is printed.
set -a
. ./.env
set +a
python3 scripts/submission-fraud-smoke.py
```

The bootstrap generates a fresh `API_KEY_RISK_MANAGEMENT` and PostgreSQL/Kafka/Schema Registry passwords; the real service's `ApiKeyDataSeeder` hashes and registers the RISK_MANAGER key and `RuleConfigSeeder` seeds baseline rules in the **new** database. It refuses to overwrite an existing `.env`; **rerunning it does not rotate existing database identities**. This is a local demonstration, not production secret management: the root Compose stack contains additional development-only configuration, published ports, static networking and `DDL_AUTO=update`. **Never run `docker compose down -v` against your existing project**, reset a shared database, commit `.env` or print its contents.

For independent evidence, [Assessor fresh bootstrap CI](.github/workflows/assessor-fresh-bootstrap.yml) starts this same Docker/Compose path on a **disposable GitHub runner** with an empty project, runs the full synthetic REST acceptance and removes only its ephemeral volumes. **Fresh-run evidence verified:** [isolated bootstrap run #2](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296944796) and [run #3](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296969809) both **PASS**, with newly created credentials and empty PostgreSQL, healthy services, seven successful fraud API checks and cleanup of only the ephemeral CI volumes. [Run #1](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44295978864) failed its initial fraud POST with HTTP 503 despite healthy containers; startup reliability remains an explicit caveat. These isolated CI runs verify first-time installation behavior but **do not imply production deployment readiness**. [Full reproducibility and limitations](docs/SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md).

### Core fraud API — repeatable synthetic acceptance smoke

The core service requires its **actual running** PostgreSQL, Redis, Kafka and schema registry dependencies. From a clean, isolated local environment, build and start using the command above (or run from the repository root):

```bash
docker compose -f docker-compose.yml build fraud-service
docker compose -f docker-compose.yml up -d fraud-service api-gateway
curl -fsS http://127.0.0.1:8080/actuator/health

# Use a RISK_MANAGER key that has already been provisioned for this local database.
# Do not commit or paste its value. Setting a NEW key does not rotate an existing hash.
# Supply API_KEY_RISK_MANAGEMENT securely through the environment.
python3 scripts/submission-fraud-smoke.py
```

**What this actually checks:** A new *synthetic* transaction with MCC `5411` is submitted to the authenticated fraud API, receives a decision and per-rule results, is retrieved by ID and customer-filtered listing, rejects a duplicate transaction (`409`), rejects unauthenticated retrieval (`401`) and rejects malformed MCC (`400`). On success the script also prints synthetic evaluation and transaction IDs for exact UI correlation, but never an API key or account/customer identifier; it exits nonzero on failure. **Operator-verified PASS (18 November 2026)** against existing Docker services: gateway `200`, assessment `201`, retrieval `200`, filtered list `200`, unauthenticated `401`, duplicate `409` and invalid MCC `400`. The owner reported a successful smoke without printing secrets. Fresh-host bootstrap and independent runtime SHA capture remain separate evidence gaps. To run the smoke, ensure `API_KEY_RISK_MANAGEMENT` matches the provisioned risk-management client. Never reset an existing DB merely to adopt a new key.

For full automation, run `mvn verify -B --no-transfer-progress` with Docker/Testcontainers available. Distinguish this live REST acceptance from the separate ATM demonstration and fixture-only Compose checks. Production readiness still requires hardened credentials/configuration and independent security review; see the submission guide.

### Assessor demonstration: core fraud evaluation **and** ATM payment history (two distinct views)

**First — the original Project 2 fraud engine:** after the core smoke completes, it prints safe `ASSESSOR_EVALUATION_ID=<UUID>` and `ASSESSOR_TRANSACTION_ID=SUBMISSION-...`. Open the authenticated React **Evaluations** view (`http://localhost:5173/#evaluations`), choose **Refresh core results**, paste the UUID into **Find a core synthetic evaluation by ID** and open the exact persisted decision/weighted rule results. This uses `fraud_evaluations` through the existing authenticated `/bff/evaluations/:id` route and does **not** use ATM ISO payments.

**Second — the Cash Devices/payments-engineering demonstration:** open the already-implemented **ATM transactions (live)** view (`http://localhost:5173/#atm-transactions`). Generate fresh approved and blocked synthetic ISO `0200/0210` transactions using `scripts/local-atm.sh` and unique **12-character RRNs**. Filter by RRN, expand payment details, and correlate persisted authorization, issuer response (if actually present), reversal/dispense state, payment UUID, separate ATM-V1 fraud verdict, correlation UUID and *actually evaluated* rule explanations. The source of truth is `payment_demo.payment_lifecycle` joined to `payment_atm_fraud_evidence` by payment UUID, served through the private read API and authenticated BFF; ATM payments do **not** appear in core `fraud_evaluations`.

**Both workflows are necessary evidence, not interchangeable records.** The core evaluation UUID is not an ATM RRN. Fraud approval is not issuer approval or physical dispensing. A missing historical ATM fraud record displays `UNAVAILABLE` rather than a fabricated clean outcome. Preserve retained DB volumes/credentials and use the [assessor reproduction guide](docs/submission/2026-11-20/05-assessor-demonstration.md) and [role-alignment presentation](docs/submission/2026-11-20/08-role-alignment-demo-and-architecture-defense.md). The fresh final-head two-workflow operator demonstration remains a separate acceptance gate.

### ATM Fraud Detection Extension — applying fraud rules to banking transactions

The ATM functionality **extends this Fraud Rule Engine Service**, applying fraud screening to synthetic ISO 8583 ATM transaction flows to demonstrate relevance to the Capitec Cash Devices role. The trusted payment integration calls the authenticated fraud-service ATM V2 policy and evaluates **AMOUNT_THRESHOLD**, **TIME_OF_DAY** and **COUNTRY_BLOCKLIST** before the simulated issuer outcome is persisted and represented as an ISO `0210` response. These ATM-specific rules currently use **any-trigger-blocks** semantics, distinct from the general categorized-transaction weighted-scoring `FraudRuleEngine`; this difference is an intentional policy boundary, not evidence that the ATM path invokes the general MCC/weighted scoring engine. Rule governance and effective-policy UI acceptance remain separately tracked. The ATM extension also demonstrates Java integration, idempotency, duplicate/conflict protection and recovery safeguards.

This is a **restricted synthetic integration**, **not Postilion SDK integration, NCR NDC/Diebold 912 driver implementation, real cash dispensing or issuer settlement**. Unresolved reversal advice remains `0430/91`, not successful compensation. See the [20 November acceptance](docs/release/2026-11-20-milestone-acceptance.md) for precisely verified and open scenarios.

---
## ATM fraud detection extension — synthetic ISO 8583 engineering lab

**Deployment and operations:** [Authoritative ATM lab deployment guide](docs/DEPLOYMENT.md) covers full local startup, environment isolation, credential protection, live versus fixture smoke, health, failure handling and non-destructive rollback. The older date-specific runbooks are retained as detailed historical/test evidence.

## What this solution demonstrates

| Capability | Current implementation / boundary |
| --- | --- |
| ATM protocol | Synthetic ISO 8583 `0200` request / `0210` response on a loopback TCP listener; structured fields and ISO DE39 result. Earlier specifications also cover reversal message format `0420/0430`; format support does **not** equal reversal business completion. |
| Fraud integration | Real `POST /api/v2/atm/assessments` through the gateway; `payment-gateway` SYSTEM API key, ATM-specific `ATM-V1` policy and opaque `X-Correlation-ID`. |
| ATM-applicable controls | `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST`. Merchant-specific rules do not automatically apply to ATM requests. |
| Payment decision | Separate fraud verdict and **simulated** issuer response; approved outcome records persisted in isolated PostgreSQL. |
| Durable behavior | Stored payment outcome and replay behavior, with additional conflict, restart, reconciliation and downstream-effect verification tracked in test cases. |
| Local automation | Protected, stable local credential store; one-command script starts the JVM listener, waits for readiness, runs a real-service smoke test and cleans up. |
| Observability | Structured fraud-service JSON logs, application UUID correlation, OpenTelemetry trace/span IDs. A matching UUID does not by itself prove cross-service tracing propagation. |

## Architecture — tested local ATM approval route

```text
        Synthetic ATM / headless test client
                      |
                      | ISO 8583 0200
                      v
       Payment Integration Service (host JVM)
          127.0.0.1:19090, loopback-only
                      |
                      | HTTP POST /api/v2/atm/assessments
                      | SYSTEM API key + X-Correlation-ID
                      v
            API Gateway :8080 (Compose)
                      |
                      v
             Fraud Service (Compose)
          ATM-V1 fraud decision / policy
                      |
                 APPROVED / BLOCKED /
                    UNAVAILABLE
                      |
                      v
       Payment lifecycle / synthetic issuer
                      |
                +-----+------------------+
                |                        |
                v                        v
        Payment PostgreSQL          ISO 8583 0210
          localhost:5434            (DE39: 00/05/91)
```

The root `docker-compose.yml` runs the fraud-service, gateway and their dependencies. The separate `docker-compose.payment-demo.yml` owns the isolated payment-demo PostgreSQL database and its retained volume. The ATM listener runs as a **host Java process**, not as a publicly reachable service. The broader merchant admin/BFF, Keycloak and Kafka use cases belong to the wider fraud-engine project, not to the verified ATM approval trace.

**Protocol distinction:** `0200` is a financial message, not a renamed `0100`. Earlier Spec 06 `0100/0110` authorization work and Spec 07 `0200/0210` transport have separate contracts. Approval does not imply settlement or cash dispense.

## Quick start — actual fraud-service integration

**Prerequisites:** Java 25, Maven, Python 3, Bash, `ss`, and a working Docker-compatible Compose engine. Use the same Docker/Podman context that owns your existing database volumes. These commands are for a **local synthetic environment**; never supply real PAN, PIN, card-track or customer data.

### 1. Build and start the supporting services

From the repository root:

```bash
git status  # inspect local changes before updating the branch

# Bring up fraud-service, gateway and the required root-stack dependencies.
docker compose -f docker-compose.yml up -d fraud-service api-gateway

# For a previously initialized payment-demo database, the existing password
# must be available in SYNTHETIC_PAYMENT_DB_PASSWORD.
# If .local/atm-secrets.env already exists, use its stored values locally:
set -a
source .local/atm-secrets.env
set +a
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
unset API_KEY_PAYMENT_GATEWAY SYNTHETIC_PAYMENT_DB_PASSWORD

docker compose -f docker-compose.yml ps fraud-service api-gateway
docker compose -f docker-compose.payment-demo.yml ps payment-demo-db
curl -fsS http://127.0.0.1:8080/actuator/health
```

If `.local/atm-secrets.env` does **not** exist yet, **do not source it**. See [first-time credential and payment database setup](docs/release/2026-11-17-start-test-and-log-guide.md#3-start-the-running-services) and the [credential bootstrap guide](docs/release/2026-11-17-local-atm-credentials.md). On an existing database, supply the already-registered `payment-gateway` SYSTEM key and the actual initialized payment-demo DB password; generating a replacement environment value does **not** rotate the stored API-key hash. Do not delete volumes to fix credential mismatches.

### 2. Verify credentials and build the payment module

```bash
# ONE TIME ONLY, if the protected local credential store does not exist:
# python3 scripts/local-secrets.py bootstrap

# Every run: ensure the stored SYSTEM key is accepted by the live fraud-service.
bash scripts/local-atm.sh verify
# Expected: SYSTEM credential accepted by live ATM V2 endpoint: HTTP 200.

# Build the current source classes when needed:
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
```

The locally generated `.local/atm-secrets.env` is gitignored and permission-restricted; **never print it, commit it, or paste its values into an issue**. The scripts adopt an already-registered key rather than silently rotating it.

### 3. Run the two Java programs with one command

```bash
# An already running payment listener must be stopped first.
ss -ltnp 'sport = :19090'

# Supply a NEW 12-character synthetic RRN for every fresh assessment.
# SYN000000901–904 were used in prior tests. 905 is an example if unused.
bash scripts/local-atm.sh run SYN000000905 00
```

This single command runs credential verification, starts `SyntheticAtmLocalServerMain`, waits for the loopback listener, invokes `SyntheticAtmLiveSmokeMain`, validates the ISO response and persisted database state, and terminates the listener it started. It retains a restricted diagnostic log at `.local/atm-runtime.*.log`.

Expected **approval-path** summary:

```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

The final `REQUIRES_SERVICE_TRACE` field is a deliberate reminder: **the smoke verifier does not itself prove the source of the fraud verdict**. Compare payment and fraud-service logs as shown below. After `run` exits, `ss -ltnp 'sport = :19090'` should show no listener.

For deliberate same-identity replay or listener restart experiments, run `bash scripts/local-atm.sh start` in one terminal and `bash scripts/local-atm.sh smoke <RRN> <EXPECTED_CODE>` in another. Do not use a previously processed RRN to test a *different* decision: the persisted result can be replayed.

### Real fraud-blocked test — TC-09-010 (operator-verified PASS)

After updating the branch, with the live fraud-service/gateway and demo PostgreSQL running and the previous ATM listener stopped:

```bash
# Read-only actual fraud policy preflight using synthetic NG fixture:
bash scripts/local-atm.sh verify-blocked

# Only if SYN000000905 has never been used in the payment-demo database:
bash scripts/local-atm.sh run-blocked SYN000000905
```

This uses the configured **ATM-V1 COUNTRY_BLOCKLIST** rule, not a mock verdict or a database-rule modification. The preflight requires the real controller to return `BLOCKED` before launching a fresh ISO `0200` transaction. Expected: ISO `0210/05`, durable `DECLINED`, issuer result `NONE` and matching `BLOCKED` UUID in payment and fraud-service logs. **Operator-verified PASS on 17 November 2026:** RRN `SYN000000905` returned `0210/05`, durable `DECLINED` and issuer result `NONE`; identical `BLOCKED` UUID appeared in payment runtime and real fraud-service, and port 19090 was free after cleanup. An independent live issuer-call count has not been measured. See the [detailed TC-09-010 runbook](docs/release/2026-11-17-start-test-and-log-guide.md#7-tc-09-010--authenticated-real-policy-blocked-test).

### Controlled fraud-service unavailability — TC-09-011 (pending acceptance)

The normal `run` script verifies the real fraud-service **before** starting the payment JVM; stopping fraud before `run` would not test actual runtime failure handling. The dedicated **fault-injection** runner starts a healthy ATM listener first, temporarily stops only the root Compose `fraud-service` container, submits a new synthetic ISO request expecting `0210/91`, then attempts to restore the fraud-service and recheck authentication. **Only use this on an isolated development stack**—other local fraud-service users will experience an outage.

```bash
# ONLY after verifying the service and payment-demo DB are running, no ATM
# listener already holds port 19090, and RRN SYN000000906 is unused:
SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES \
  bash scripts/local-atm.sh run-unavailable SYN000000906
```

Expected payment result: `response=91 persistedAuthorization=UNKNOWN persistedIssuerCode=NONE`, followed by an authenticated HTTP `200` recovery check. The runner refuses the operation without the explicit environment opt-in and does **not** delete volumes, restart unrelated infrastructure or change the payment database schema. Automatic recovery is best-effort on handled errors/signals; **SIGKILL or host failure cannot be trapped**. See the [controlled outage runbook](docs/release/2026-11-17-start-test-and-log-guide.md#8-tc-09-011--controlled-real-fraud-service-outage-and-automatic-recovery) before execution. **Not yet locally executed or CI-verified.**

### Conflicting payment identity — TC-09-012 (awaiting local verification)

The automation now checks that a reused `(terminalId, RRN, STAN, DE7)` with a **different amount** cannot silently replay an original approval. It executes an original `0200`/amount 10000, verifies `0210/00` and PostgreSQL approval, then submits the same identity with amount 11000, expects generic fail-closed `0210/91`, and confirms the original database row remains exactly unchanged. No persistent data is deleted or altered.

```bash
# Only use SYN000000907 if it has NEVER been used in your payment demo DB:
bash scripts/local-atm.sh run-conflict SYN000000907
```

The script runs both requests against the same owned payment JVM and automatically cleans up. A `91` result by itself is **not** a special ISO identity-conflict code; the verifier additionally checks fingerprint difference and durable-record immutability. See [TC-09-012 operator procedure](docs/release/2026-11-17-start-test-and-log-guide.md#9-tc-09-012--same-identity-changed-amount-conflict-automated). **Implementation committed; local acceptance and exact-head Java CI pending.**

### Dispense failure and pending reversal recovery — TC-09-013 (partial, pending verification)

This workflow exercises **durable simulation state**, not cash dispensing or reversal settlement. It first approves a fresh `0200` against the actual fraud-service, records a **simulated** failed dispense and `reversal=PENDING` through PostgreSQL transitions, checks a correlated synthetic `0420/DE90` *format*, then reopens the record from a separate Java verifier JVM and ensures a duplicate reversal-intent transition fails without altering the original state.

```bash
# SYN000000908 is only an example; require an unused RRN.
bash scripts/local-atm.sh run-dispense-recovery SYN000000908
```

**Not implemented by this command:** sending `0420`, receiving `0430`, durable financial compensation, real cash dispense, true process-crash recovery or issuer reconciliation. See the [TC-09-013 step-by-step runbook](docs/release/2026-11-17-start-test-and-log-guide.md#10-tc-09-013--durable-simulated-dispense-failure-and-reversal-intent-recovery-partial). **New Java CI and operator acceptance pending.**

## Read the fraud and payment decision logs

```bash
# Payment JVM's last private per-run log: sanitized correlation messages only.
grep 'atmFraudAssessment=' "$(ls -t .local/atm-runtime.*.log | head -1)"

# Real fraud-service JSON logs from the current Compose instance:
docker compose -f docker-compose.yml logs --since=15m fraud-service \
  | grep 'atmFraudAssessment='
```

For the **operator-verified** RRN `SYN000000904`, both sides logged correlation ID:

```text
53d9d377-61f4-4424-9b4f-d9139408e90c
```

The payment side recorded `REQUEST` then `APPROVED`. The real fraud-service logged `atmFraudAssessment=APPROVED`, `policyVersion=ATM-V1`, and `clientName=payment-gateway` using that **same UUID**. This ties the payment attempt to the authenticated fraud controller decision.

Important JSON fields: `@timestamp` is UTC (`Z`; South Africa is UTC+02:00); `correlationId` is the application request identifier; `clientName` is the authenticated service identity; `traceId`/`spanId` identify telemetry spans; `level_value=20000` means INFO severity, **not** HTTP 200. Multiple `APPROVED` events can include credential-verification probes, so they are not necessarily unique ATM transactions.

**Full walkthrough:** [How to start, test, correlate and interpret log events](docs/release/2026-11-17-start-test-and-log-guide.md). It includes JSON field meanings, `jq` formatting, UTC conversion, error diagnosis and execution evidence boundaries.

## Test coverage and remaining acceptance work

| Case | Observed / verified status |
| --- | --- |
| TC-09-001–004 — authenticated client, V2 controller, simulated HTTP responses, policy and role validation | **CI verified**; see exact tested runs/commits in the evidence ledger. Tests that use stubs are labelled as such. |
| TC-09-005/006 — live local SYSTEM HTTP assessment and real-process ATM approval | **Operator-observed passing**, synthetic only. |
| TC-09-007/008 — replay / reported JVM-restart replay | **Operator-observed/reported**, with downstream invocation counts and some restart evidence still limited. |
| TC-09-009 — payment ↔ actual fraud-service correlation UUID | **CI verified for header transport; operator-observed passing** for matched real-service UUID. |
| TC-09-015 — shared local credentials, automated smoke and owned JVM cleanup | **Operator-observed passing**. Dedicated credential-script CI result is not asserted here. |
| TC-09-010 — actual fraud BLOCKED → `0210/05`, durable decline | **Operator-observed PASS** (real fraud-service correlation, DB, cleanup); independent live issuer-call counter outstanding. |
| TC-09-011 — controlled fraud unavailability → `0210/91`, durable unknown | **Operator-observed PASS** (controlled outage, restored service HTTP 200, JVM cleanup); raw runtime excerpt and live issuer-call counter not independently captured. |
| TC-09-012–014 — conflicting identities, durable reversal/dispense recovery, outbox/latency | **Open or partial**; no production-readiness claim. |

Test identifiers, exact evidence and limitations are tracked in [Spec 09 Test Cases](docs/specs/09-payment-lifecycle-test-cases.md) and [Spec 09 Test Evidence](docs/specs/09-payment-lifecycle-test-evidence.md). An ISO `00` response alone does **not** prove the actual fraud-service was called.

### Automated tests and CI

```bash
# Local unit tests for credential-store safety; no running services needed:
bash -n scripts/local-atm.sh
python3 -m unittest discover -s scripts -p 'test_local_secrets.py' -v

# Full Maven reactor (requires its configured test infrastructure):
mvn verify -B --no-transfer-progress
```

See [Java selective CI](.github/workflows/ci.yml) and [isolated credential-script CI](.github/workflows/local-credential-check.yml). A green badge is not evidence of an executed local deployment. Read specific job logs and identify the tested commit before describing CI gates as verified.

## Repository map and engineering reading path

| Location | Responsibility / starting point |
| --- | --- |
| `payment-integration-service/` | ATM host TCP runtime, synthetic payment lifecycle, fraud HTTP client, PostgreSQL repository and smoke verifiers. |
| `fraud-service/` | Real ATM V2 assessment controller/service, SYSTEM API-key enforcement and fraud policy evaluation. |
| `transaction-service/`, `fraud-common/` | Supporting ISO and shared contracts; see individual specs. |
| `docker-compose.yml` | Root fraud stack and API gateway. |
| `docker-compose.payment-demo.yml` | Independent retained payment-demo PostgreSQL fixture. |
| `scripts/local-secrets.py`, `scripts/local-atm.sh` | Credential bootstrap/verification and automated host-JVM start/smoke. |
| [ATM start / test / observability guide](docs/release/2026-11-17-start-test-and-log-guide.md) | Detailed operational steps, logs and troubleshooting. |
| [Spec 09 requirements](docs/specs/09-payment-lifecycle-reversals-recovery.md) | Lifecycle requirements, reversal/recovery scope and outstanding gates. |
| [Spec 09 test catalogue](docs/specs/09-payment-lifecycle-test-cases.md) / [evidence](docs/specs/09-payment-lifecycle-test-evidence.md) | Latest scenario status and independently distinguished CI vs operator evidence. |
| [Earlier system architecture](docs/DESIGN.md) / [documentation index](docs/README.md) | Broader engineering design and earlier specifications. |
| [**Archived original README (17 Nov 2026)**](docs/archive/README-pre-ATM-focus-2026-11-17.md) | **Full original merchant/fraud-engine overview preserved verbatim** for reference; its implementation-status statements are historical. |

## Roadmap and constraints

**TC-09-010** real-rule fraud blocking and **TC-09-011** controlled dependency unavailability have operator-verified local outcomes. The next open scenario is **TC-09-012** conflicting payment identity/idempotency, followed by durable reversal/dispense recovery and reconciliation/observability/load validation. Independent live issuer-invocation counting and other listed evidence limits remain.

Production hardening would additionally require independently verified issuer/ledger integration, secure identity provisioning and rotation, private-network TLS/mTLS, trace continuity, operational controls, service deployment and realistic availability/recovery evidence. **Do not equate the current local demonstration with real ATM cash withdrawal or banking certification.**

### ATM fraud evaluation evidence — local assessor setup (feature branch)

A fresh ATM transaction can now carry a **separate, immutable, payment-keyed fraud assessment**. To enable it on an **existing retained** `payment_demo` database, apply the forward-only migration **once**, while preserving all payment/credential volumes:

```bash
# Retain the registered credential and existing payment-demo volume.
set -a
source .local/atm-secrets.env
set +a
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db \
  psql -v ON_ERROR_STOP=1 -U payment_demo -d payment_demo \
  < docs/sql/migrations/2026-11-18-atm-fraud-evidence.sql

# Verify the new table exists without changing payment rows.
docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db \
  psql -U payment_demo -d payment_demo \
  -c "SELECT to_regclass('public.payment_atm_fraud_evidence');"
unset API_KEY_PAYMENT_GATEWAY SYNTHETIC_PAYMENT_DB_PASSWORD
```

For a **new, empty** payment-demo database, the Compose init scripts create the evidence table automatically. PostgreSQL init scripts do **not** re-run against existing database volumes. The live ATM listener refuses startup without the table when ATM-V2 fraud is enabled; do not reset the database to work around migration issues.

Start the live-history API/BFF and sign in at `http://localhost:5173/#atm-transactions` using the [assessor walkthrough](docs/submission/2026-11-20/05-assessor-demonstration.md#a3-live-atm-transaction-visibility--operator-acceptance-pending). Run `bash scripts/local-atm.sh verify` and then `bash scripts/local-atm.sh run <UNUSED_12_CHAR_RRN> 00`. Expand **View details** on the new RRN. The UI now has **Payment lifecycle** and **Fraud evaluation** sections. The latter reads a validated assessment whose source is `payment_atm_fraud_evidence`, linked by the payment's UUID, and shows correlation ID, timestamp, policy, actual evaluated controls, each triggered/not-triggered result, and final fraud verdict. Cross-check that correlation ID with the fraud-service log using the [trace guide](docs/release/2026-11-17-start-test-and-log-guide.md). A **BLOCKED** verdict can be tested with the existing blocked-country scenario and a fresh RRN.

**Critical limits:** old payments are **not backfilled** and show **Evaluation unavailable**; a failed read produces a disconnected feed, not a fabricated approval. Missing rules do not count as untriggered. A fraud **APPROVED** is distinct from the later synthetic issuer/authorization status, which can independently differ. The UI shows no raw ISO/card data, cash dispense or settlement evidence. New evidence is append-only through the payment application path; this local demo still uses a shared DB account and does not claim production-grade database-enforced immutability.

**Verification:** [ATM UI/evidence acceptance](docs/ATM-OPERATIONS-TEST-CASES.md) and [20 November assessor guide](docs/submission/2026-11-20/05-assessor-demonstration.md). CI and new browser/database operational evidence must be recorded before claiming completion.

### Assessor walkthrough — see new ATM transactions in the live UI

This optional **synthetic local** demonstration adds the payment-history read API and the authenticated React/BFF interface to the ATM verification steps above. It does **not** require the offline JSON snapshot. The browser reads payment-owned persisted records through the BFF; it does not connect to PostgreSQL directly.

**Prerequisites:** complete the root [fresh assessor bootstrap](#fresh-assessor-setup--no-existing-database-or-credentials-required) (for a new setup) or the [existing-environment ATM startup](#quick-start--actual-fraud-service-integration). The root `.env` must already exist, and existing `.local/atm-secrets.env` credentials and payment database volume must be retained. Sign in using an authorized local admin, risk-manager/approver or auditor account; editor-only access is intentionally denied. For first-time identity/SSO provisioning, follow the [assessor demonstration guide](docs/submission/2026-11-20/05-assessor-demonstration.md).

**Terminal 1 — start the read path and frontend** (from repository root):

```bash
# Keep the existing database password and registered SYSTEM key; no volume reset.
# Never display or commit the secret files.
python3 scripts/setup-atm-live-history.py
set -a
source .local/atm-secrets.env
set +a

# Dedicated payment DB and opt-in read-only history API.
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
docker compose -f docker-compose.payment-demo.yml up -d --build --wait payment-history-api

# Attach the existing authenticated BFF to the private payment-demo network.
docker compose -f docker-compose.yml -f docker-compose.atm-live-ui.yml \
  up -d --build --wait frontend

docker compose -f docker-compose.payment-demo.yml ps payment-demo-db payment-history-api
docker compose -f docker-compose.yml -f docker-compose.atm-live-ui.yml ps frontend
unset API_KEY_PAYMENT_GATEWAY SYNTHETIC_PAYMENT_DB_PASSWORD
```

**Browser — view persisted results:** open `http://localhost:5173/#atm-transactions`, sign in, select **ATM transactions (live)** and keep the tab visible. The view polls the latest 50 payment records every three seconds while open; use **Filter by RRN** to locate one transaction and **View details** to inspect payment ID, terminal, RRN/STAN, authorization, issuer response, dispense and reversal status. A disconnected feed is an error, **not** an empty successful result.

**Terminal 2 — generate a new transaction:**

```bash
bash scripts/local-atm.sh verify
# Use a unique, UNUSED 12-character synthetic RRN in every new run.
bash scripts/local-atm.sh run SYN000009902 00

# Substitute your actual RRN below; inspect the committed authoritative DB row.
docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db \
  psql -U payment_demo -d payment_demo \
  -c "SELECT payment_id,terminal_id,rrn,stan,amount_minor,authorization_status,issuer_response_code,dispense_status,reversal_status,created_at,updated_at FROM payment_lifecycle WHERE rrn='SYN000009902';"
```

The example RRN may already be used on another machine; **replace it consistently in both commands** with a never-before-used RRN. Compare the terminal's persisted authorization, the PostgreSQL row and the same RRN on the live React screen (minor units: `10000` = ZAR 100.00). Preserve a sanitized browser screenshot with the selected transaction expanded and record the command, RRN, local test time, source SHA and applicable test-case ID. This is operator evidence for **TC-ATM-UI-LIVE-001**; do not mark that test passed merely because the UI or API compiled.

**Fraud traceability:** New authenticated synthetic ATM assessments persist a separate payment-keyed `payment_atm_fraud_evidence` record containing the fraud correlation UUID, `ATM-V1` verdict and **only the rules actually evaluated**. After applying the forward-only migration on retained volumes (see [ATM fraud evaluation evidence](#atm-fraud-evaluation-evidence--local-assessor-setup-feature-branch)), expand **Payment lifecycle** and **Fraud evaluation** for the same RRN in the UI. The rule-outcome explanations are generic interpretations of persisted results, not the exact historical configuration or a claim of criminal fraud. Issuer `00` or authorization `APPROVED` does not imply fraud approval. Historical rows without evidence display **Evaluation unavailable**; never invent outcomes or backfill them from current rules. See [operator-observed ATM traceability](docs/submission/2026-11-20/06-atm-fraud-evaluation-traceability-acceptance.md) and [explanation limitations](docs/submission/2026-11-20/07-atm-rule-explainability-follow-up.md).

**Optional offline export (not required for the live view):** `python3 scripts/export-atm-ui-snapshot.py` writes sanitized records under gitignored `demo-output/atm-ui/`. The live BFF does **not** read these files; no "Refresh ATM history" snapshot action is required. For a real rule-based decline demonstration, follow the [blocked-country scenario](docs/DEPLOYMENT.md) using an unused RRN; do **not** invent issuer code `05` or `91` when the persisted issuer code is null.

**Assessor test references:** [Live UI and fraud-evidence acceptance cases](docs/ATM-OPERATIONS-TEST-CASES.md), [operator-observed fraud traceability](docs/submission/2026-11-20/06-atm-fraud-evaluation-traceability-acceptance.md) and [assessor demonstration instructions](docs/submission/2026-11-20/05-assessor-demonstration.md). Integration includes PRs #31, #33 and #34; recorded operator scenarios do not by themselves verify the post-merge combined `main` build.

### Optional near-real-time ATM transaction history

Synthetic ATM ISO payments persist in the separate payment-owned `payment_demo.payment_lifecycle` table, not `fraud_evaluations`. The optional **read-only payment-history API → authenticated BFF → React ATM Transactions** panel polls up to 50 recent persisted rows every three seconds while visible. It runs via an opt-in Compose overlay and a private server-to-server token; normal fraud-service startup remains unchanged. The separate static snapshot exporter is **offline diagnostic evidence only**, not a live feed source. [Start and test the feed](docs/submission/2026-11-20/05-assessor-demonstration.md#a3-live-atm-transaction-visibility--operator-acceptance-pending). Actual operator end-to-end acceptance is required before marking it passed.
