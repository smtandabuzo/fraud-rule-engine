# Assessor demonstration — non-destructive, reproducible path

> **27 November assessor orientation:** This guide retains historical diagnostics and older failures. Start with [current engineering acceptance](../../testing/current-acceptance.md) and the [illustrated walkthrough](../../testing/system-walkthrough.md). The accepted [Spec 15 isolated preflight run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) measured p95 **110 ms**, p99 **130 ms** at 10 users; the older p95 1,200 ms results below are historical failures, not the current disposition. [Confirmed synthetic reversal to React](../../testing/spec09-synthetic-reversal-recovery-walkthrough.md#recorded-rev-ui-acceptance--27-november-2026) was independently exercised in isolated CI. Neither result certifies live payments or grants final release approval.

> **Historical integration update (22 November 2026):** The ATM payment-history and fraud-evidence implementation is merged in `main` (`769c89a3`), with a documented approved/blocked/historical-unavailable operator trace from earlier revisions; see [traceability record](06-atm-fraud-evaluation-traceability-acceptance.md). Sections A3/A4 below retain their earlier historical acceptance wording for provenance; **do not** treat their “PR #33 only” or “no individual fraud verdict persisted” statements as the current architecture. The UI now displays persisted fraud outcomes and generic rule explanations; the 24 November local operator walkthrough in section E below supersedes that pending status for the two fresh ATM scenarios. Follow the [updated presentation and demo guide](08-role-alignment-demo-and-architecture-defense.md) and root README walkthrough.\n\n**Objective:** show Project 2 core fraud engine first, then ATM fraud rule policy/governance extension, using synthetic data. **No actual cash, card or issuer operations.** Run on a **dedicated local development host / isolated Docker context**: root Compose has fixed ports and static network addresses, and cannot safely coexist with another same-project deployment on the same Docker host. A fresh checkout and empty volumes are required for fresh seeding.

**Operator acceptance update - 23 November 2026:** The selected Project 2 core-fraud exact-ID React lookup was operator verified in a browser screenshot (23 Nov, 11:29 SAST). The live ATM feed was also operator verified as connected with historical persisted rows (11:44), then two fresh synthetic ATM records with separate payment/fraud panels were captured at 12:47. The two actual RRNs, ISO terminal results, payment and fraud UUIDs and remaining independent checks are recorded in [09 - 23 Nov approved and blocked ATM history acceptance](09-operator-acceptance-2026-11-23-atm-history.md). This does **not** close the separate direct DB/service-log verification nor new signed-identity/maker-checker acceptance. The earlier historical text and instructions below are retained where useful.

## A. Fresh developer setup: core requirements

Prerequisites: Git, Docker Compose v2, Python 3, container registries and sufficient Docker resources. Start at the repository root.

```bash
git clone https://github.com/smtandabuzo/fraud-rule-engine.git
cd fraud-rule-engine
# After approval, check out the exact accepted submission SHA/tag.
test ! -e .env
python3 scripts/assessor-bootstrap.py
docker compose -f docker-compose.yml config --quiet
docker compose -f docker-compose.yml up -d --build --wait fraud-service api-gateway
curl -fsS http://127.0.0.1:8080/actuator/health
set -a; . ./.env; set +a
python3 scripts/submission-fraud-smoke.py
```

Expected **script assertions**, not invented console evidence: gateway `200`, categorized assessment `201`, persisted item and filtered list `200`, missing API key `401`, duplicate transaction `409`, invalid MCC `400`. [Two actual previous fresh CI successes](02-test-execution-summary.md). **Do not use this bootstrap against an already persisted developer database**: changing the `.env` key does not rotate an already seeded hash. Do not run `docker compose down -v` against existing operator volumes.

## A2. Core categorized fraud — correlate a newly generated evaluation to React

**This completes the original Project 2 trace:** categorized REST transaction → configurable weighted fraud rules → persisted `fraud_evaluations` record → authenticated exact-ID lookup. This is **not** an ATM ISO payment.

After section A's successful, non-destructive core smoke, copy `ASSESSOR_EVALUATION_ID=<UUID>` and `ASSESSOR_TRANSACTION_ID=SUBMISSION-...` from its terminal output. They are safe synthetic identifiers, not API keys. Start the existing authenticated frontend using the same database and environment, then sign in using an authorized local account:

```bash
# Do not replace .env or reset the existing database.
docker compose -f docker-compose.yml up -d --build --wait frontend
# Browser: http://localhost:5173/#evaluations
```

Open **Evaluations → Refresh core results** to fetch current persisted results and dashboard totals, then paste **ASSESSOR_EVALUATION_ID** into **Find a core synthetic evaluation by ID** and choose **Find evaluation**. Compare the exact evaluation UUID, `SUBMISSION-...` transaction ID, fraud decision, risk score and rule outcomes with the script's persisted retrieval (the smoke already asserts assessment-to-GET equivalence). Record an authorized, sanitized screenshot with the terminal identifiers and UI result on the same checked-out SHA. The last 20 listed evaluations may roll over, which is why **exact-ID lookup** is the authoritative direct comparison. **Do not paste an ATM RRN into this input**; it expects a core evaluation UUID.

## A3. ATM payment history — the primary Cash Devices integration demonstration

**The ATM payment history already exists on current `main`.** It is distinct from section A2: synthetic ISO `0200/0210` ATM payments persist in `payment_demo.payment_lifecycle`, with a separately associated `payment_atm_fraud_evidence` record keyed by `payment_id`, not in `fraud_evaluations`. The authenticated BFF serves a read-only projection to **ATM transactions (live)**, which polls while open. **Start the ATM view before generating a new transaction.**

Follow the [non-destructive startup and forward-only migration instructions](../../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react), preserving existing `.local/atm-secrets.env` and retained PostgreSQL volumes. Sign in as an admin, risk-manager or auditor; editor access to payment history is intentionally restricted. The URL is `http://localhost:5173/#atm-transactions`.

**Approved demonstration:** `bash scripts/local-atm.sh verify`, then `bash scripts/local-atm.sh run <UNUSED_12_CHAR_RRN> 00`. Filter that exact RRN in React. Expand **View details**, inspect payment ID, terminal, RRN/STAN, amount, persisted authorization, issuer response, dispense/reversal state and timestamps. Under **Fraud evaluation**, inspect its distinct `ATM-V1` verdict, assessment correlation ID, actual rule outcomes and safe explanation. Confirm the corresponding payment/evidence join and the fraud-service correlation log.

**Fraud-blocked demonstration:** `bash scripts/local-atm.sh verify-blocked`, then `bash scripts/local-atm.sh run-blocked <DIFFERENT_UNUSED_12_CHAR_RRN>`. Confirm the synthetic `0210/05` result, fraud `BLOCKED`, actual triggered `COUNTRY_BLOCKLIST`, corresponding persisted payment authorization state and matching React explanation. The issuer response column may be null where no issuer was invoked; **a null persisted issuer code is not an ISO response code**. The fraud decision and issuer authorization are independently meaningful. Do not fabricate results for rules skipped by early blocking.

**Evidence expectations:** Record distinct core evaluation UUID and ATM RRN, actual checked-out SHA, the two commands, timestamps, sanitized terminal output, read-only DB observations and browser captures. If the runtime cannot be demonstrated, cite [existing operator evidence](06-atm-fraud-evaluation-traceability-acceptance.md) as historical, not a fresh pass. Never run `docker compose down -v` on retained data or expose credentials.

**Historical verification provenance:** the former A3/A4 experimental instructions are preserved in repository history and in the [19 November ATM acceptance record](06-atm-fraud-evaluation-traceability-acceptance.md). They predated the merged #31/#33/#34/#35 integration. The current instructions above supersede their stale “no payment history” and “PR #33 only” assertions. Reuse the existing SQL join and migration in the [root walkthrough](../../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react).

## B. ATM policy and maker/checker UI (read-only)

On the same isolated fresh host after setting up the frontend’s required server-side auth values, start:

```bash
docker compose -f docker-compose.yml up -d --build --wait fraud-service frontend
docker compose -f docker-compose.yml ps frontend keycloak fraud-service api-gateway postgres redis
curl -fsS http://127.0.0.1:5173/healthz
curl -fsS http://127.0.0.1:8080/actuator/health
```

Open `http://localhost:5173` and authenticate against the imported local Keycloak `fraud-local` realm. With the **demo-only** `local-admin` session, view **ATM fraud controls — effective policy**: current database state for `AMOUNT_THRESHOLD`, `TIME_OF_DAY` and `COUNTRY_BLOCKLIST`, enabled flags, last updated timestamps. The ATM-V1 policy blocks on any triggered rule and fails unavailable if a required configuration is missing/disabled. Navigate to **Rule approvals**: default **ATM controls** scope, separate **General fraud rules** scope. Uncheck **Enabled** only to see fail-closed warning, then restore it **without clicking Submit proposal**.

In a separate incognito browser, demo-only `local-editor` signs in. Expected editor display: no effective ATM configuration values, no proposal/approval controls and no system audit menu. Browser screenshots from 18 Nov already demonstrate this on the precursor branch; see [evidence register](03-atm-ui-maker-checker-evidence.md). **The permission check must also be enforced by BFF; hiding UI controls alone is not security proof.**

## C. Actual maker/checker and ATM ISO (optional controlled acceptance)

The original 12 Nov two-browser general fraud maker/checker proof is already documented; do not repeat by default. The **new** signed actor verification and the approval→fresh ATM `0200` behavior are **separate tests** and should be conducted **only** in an entirely disposable synthetic policy database, with two independently authenticated sessions and a verified signature-bound actor, as [ATM-UI acceptance guide](../../ATM-UI-MAKER-CHECKER-ACCEPTANCE.md) describes. No mutation of the operator’s retained `R599000` demonstration policy.

## D. Evidence capture / assessor reporting

Record `git rev-parse HEAD`, CI URLs, test timestamps, sanitized HTTP status and relevant non-sensitive rule parameters. Never capture Keycloak authorization code/state, session cookies, `X-API-Key`, HMAC secret/signature, real account identifiers or card/ISO payloads in public screenshots. Reference the [test ledger](02-test-execution-summary.md) and [security limits](04-security-and-known-limitations.md). Do not call skipped CI jobs passes, and do not claim an unverified production-ready ATM platform.


## E. One-path assessor reproduction — ATM, audit, Prometheus and Grafana (24 November 2026)

**Purpose:** one bounded, non-destructive extension to sections A–D; **not** a replacement for the core Project 2 assessment, nor a claim of production readiness. Use an isolated local test host. For a completely new installation, complete section A and [the root ATM live-history bootstrap](../../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react) first. For an **existing** lab with initialized databases, preserve all existing volumes, `.env`, `.local/atm-secrets.env` and registered credentials. **Never** run fresh-credential bootstrap, `down -v`, `volume prune` or a policy-changing maker/checker test on retained assessor data. Java/Maven on the host is required for the `scripts/local-atm.sh run` loopback client.

### E1. Prepare and record the tested revision

```bash
cd fraud-rule-engine                   # or your existing repository checkout
git status --short
git rev-parse HEAD                    # record this exact SHA in the evidence ledger
test -f .env && test -f .local/atm-secrets.env
set -a
source .env
source .local/atm-secrets.env
set +a
# Do not print or commit secret environment variables.
```

On an existing initialized lab, the payment-demo password in the shell must match its persisted PostgreSQL volume. If missing, recover the existing secret; **do not generate a new password for the old database**.

### E2. Start the three dependent service groups in the correct order

```bash
# First: existing fraud service and its dependencies (no recreation needed if healthy).
docker compose -f docker-compose.yml up -d --no-recreate fraud-service api-gateway
# Second: separately managed payment-demo PostgreSQL and read-only history API.
docker compose -f docker-compose.payment-demo.yml up -d --no-recreate --wait payment-demo-db
docker compose -f docker-compose.payment-demo.yml up -d --no-recreate --wait payment-history-api
# Third: the authenticated frontend must join the separate payment-history network.
docker compose -f docker-compose.yml -f docker-compose.atm-live-ui.yml \
  up -d --no-recreate --wait frontend
# Fourth: monitoring.
docker compose -f docker-compose.yml up -d --no-recreate prometheus grafana
docker compose -f docker-compose.payment-demo.yml ps payment-demo-db payment-history-api
docker compose -f docker-compose.yml -f docker-compose.atm-live-ui.yml \
  ps fraud-service api-gateway frontend prometheus grafana
curl -fsS http://localhost:5173/healthz
```

If the **first-time** frontend is not yet built, use `up -d --build --wait frontend` with the same live-UI overlay **after** the payment-demo network exists. Mere container restart does not replace an outdated compiled React bundle. A failed ATM listener with `Connection to 127.0.0.1:5434 refused` means the **separate payment-demo database** is down or inaccessible; do not change the fraud policy, reset the database or rewrite ISO code. Check `docker compose -f docker-compose.payment-demo.yml ps payment-demo-db` and `ss -ltn 'sport = :5434'`. If HTTP UI shows a transient fraud-service unavailable banner, verify the gateway and backend readiness before blaming the UI.

### E3. Run two **fresh** synthetic transactions with unique RRNs

Choose two distinct, never-used, **exactly 12-character** synthetic RRNs; do **not** reuse the historical examples in this document.

```bash
bash scripts/local-atm.sh verify
bash scripts/local-atm.sh verify-blocked
bash scripts/local-atm.sh run <UNUSED_12_CHAR_APPROVED_RRN> 00
bash scripts/local-atm.sh run-blocked <DIFFERENT_UNUSED_12_CHAR_BLOCKED_RRN>
```

Expected: the first returns `mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00`; the second returns `response=05 persistedAuthorization=DECLINED persistedIssuerCode=NONE`. These are **synthetic** ISO outputs and actual local payment-lifecycle persistence, not bank settlement or physical dispensing. The output `sourceFraudVerification=REQUIRES_SERVICE_TRACE` deliberately requires independent correlation verification; see section A3 and the root README for the read-only payment/evidence JOIN and fraud-service correlation-log cross-check.

### E4. Demonstrate React payment evidence and durable access audit

Open `http://localhost:5173`; sign in with the local Keycloak admin identity. In **ATM Transactions (live)** verify **Live feed connected**, locate each new RRN and choose **View details**. Capture payment UUID, actual payment outcome, separate **Fraud evaluation** verdict and only the actually triggered/not-triggered ATM-V1 rules. The declined country-blocklist fixture must show `COUNTRY_BLOCKLIST: TRIGGERED`, with **no fabricated issuer response**. Open **System Audit** and verify that viewing each payment generated a separate `ATM_PAYMENT_DETAILS_VIEWED` event with its own matching payment UUID and authenticated actor. Do not publish OIDC tokens, cookies, raw ISO fields, customer identifiers or secrets.

**Maker/checker read-only demonstration:** show the three effective ATM controls and governance views; never submit/approve/reject proposals against the retained lab. The separate identity, unsigned-header HTTP 403, rejected/stale proposal and independent approval changing a *new* ISO decision are already verified in the [Spec 12 isolated maker/checker record](../../specs/12-maker-checker-iso-policy-acceptance.md). Show those CI artifacts for policy-changing cases, not a repeated destructive test.

### E5. Verify Prometheus **visually** and by read-only API

Open `http://localhost:9090` in a browser. Enter the following expressions in the **Prometheus expression field**, not the Bash shell. Use **Table** for instant counters and **Graph** for changes over time:

```promql
up{job="fraud-service"}
```

Expected value `1`. Then:

```promql
atm_fraud_preflight_total{job="fraud-service"}
```

and:

```promql
atm_fraud_preflight_duration_seconds_count{job="fraud-service"}
```

For a 15-minute per-verdict graph (capture the graph **during or shortly after** generating traffic):

```promql
sum by (verdict) (
  increase(atm_fraud_preflight_total{job="fraud-service"}[15m])
)
```

Capture both APPROVED and BLOCKED series. If `atm_fraud_preflight_total` is initially absent after restarting the service, run `bash scripts/local-atm.sh verify` to create an authenticated preflight observation; merely opening React payment history does not increment these counters. The verification scripts can issue **multiple** preflight requests per single ISO attempt, so preflight-counter deltas **need not equal** the ISO transaction count. A graph may fall back to zero after the selected rolling interval. For a terminal API check use:

```bash
curl -sG --data-urlencode 'query=up{job="fraud-service"}' http://localhost:9090/api/v1/query
curl -sG --data-urlencode 'query=atm_fraud_preflight_total' http://localhost:9090/api/v1/query
```

### E6. Verify Grafana visually and record limitations

Open `http://localhost:3000`. The default fresh local username is `admin`, and the initial password defaults to `admin` unless `GRAFANA_PASSWORD` was set; an existing persistent Grafana database may retain a changed password. Never print or publish it. Open the provisioned Fraud Engine dashboard; set **Last 15 minutes** (or a broader window that actually contains the run) and verify:

- **ATM Fraud Preflight — Verdict Rate (not ISO outcome)**: APPROVED/BLOCKED series from the real Prometheus datasource.
- **ATM Fraud Preflight — Latency p50/p95/p99 (ms)**: finite preflight latency estimates and correctly labeled units.

Record screenshots of both panels. The preflight monitoring job does **not** expose authoritative final ISO response rate or end-to-end ISO latency. Other historical dashboard panels (including Kafka consumer lag, general decision/risk score, and HTTP errors) may show no data during this ATM-specific scenario; do not relabel these as ATM telemetry. Dashboard alert firing and production SLOs are not certified.

### E7. Acceptance evidence and handoff

Capture tested commit SHA, local date/time, anonymized RRNs, **before/after** Prometheus cumulative counters and duration count, Prometheus Table/Graph screenshots, Grafana panel screenshots, both React payment/fraud detail screens, System Audit events, relevant safe terminal outputs and optional read-only database/correlation verification. Evidence is **operator-provided** unless independently rerun. The [Spec 12 register](../../specs/12-maker-checker-iso-policy-acceptance.md) and [Spec 13 register](../../specs/13-atm-prometheus-grafana-acceptance.md) distinguish local browser observations from isolated CI results. **The broader documentation inventory and rewrite is deliberately deferred until all seven workstreams are complete.**


## F. Spec 14 — OpenTelemetry/Jaeger and synthetic-only structured-log privacy

This short extension to section E verifies **already implemented** OpenTelemetry and the **narrow** gateway privacy regression; it neither requires a payment transaction nor changes the existing fraud policy. See [Spec 14 evidence/limitations](../../specs/14-opentelemetry-structured-logging-acceptance.md) for the CI and operator acceptance ledger. On an existing lab, **never** delete volumes, replace identities or clear payment records.

### F1. Verify Jaeger and existing cross-service tracing

```bash
git rev-parse HEAD
docker compose ps jaeger api-gateway fraud-service
curl -fsS http://localhost:16686/api/services
bash scripts/local-atm.sh verify
```

Expected service list includes `api-gateway` and `fraud-service`; `local-atm.sh verify` returns **HTTP 200** for the authenticated SYSTEM synthetic preflight. The root Docker Compose already sets trace sampling to 100% for local demo, distinct from the application-default 5%. Open **http://localhost:16686**, select `api-gateway`, and search the recent hour. Select a trace labelled **HTTP POST** (not the many `/actuator/health` GETs), expand the timeline, verify the nested `api-gateway` HTTP client span → `fraud-service` HTTP server span at `/api/v2/atm/assessments`, and capture trace ID, duration, services and span hierarchy. The historical local example (24 November 10:34 SAST) has trace `da2386957bb3214d55beb612d84eb542`, 11 spans and 391.29 ms; a new run **will have a different trace ID**.

Find a matching structured event, if emitted, **without displaying raw business log messages**:

```bash
docker compose logs --no-log-prefix --since=20m api-gateway fraud-service |
  jq -Rc 'fromjson? | select(.traceId != null) |
          {service, traceId, spanId, level}' | tail -30
```

Compare any fraud-service `traceId` with the 32-hex trace ID in Jaeger. **The gateway intentionally does not emit an INFO log for every successful request**: absence of such a gateway log line does not invalidate the Jaeger gateway→fraud-service trace. `X-Correlation-ID` is a separate application-level UUID, not the Jaeger trace ID. A filtered `jq` projection proves correlation but **cannot** prove the raw messages are free of sensitive material.

### F2. Synthetic live gateway JSON-log privacy (no real data)

Update the checkout to a release containing `scripts/spec14-live-log-privacy.py` and the matching gateway logging changes. Only after that revision's CI has passed, rebuild **only** the gateway to replace an older image (this does not reset PostgreSQL):

```bash
docker compose up -d --build --no-deps --force-recreate api-gateway
docker compose ps api-gateway
# Optional: ensure the endpoint is healthy before the live check.
curl -fsS http://localhost:8080/actuator/health
# The verifier also performs its own bounded health check before sending
# one synthetic negative request; it prints FAIL rather than a traceback if
# the JVM is still starting or disconnects.
python3 scripts/spec14-live-log-privacy.py
```

The script sends **one unauthenticated synthetic GET** with a random non-secret marker in the path/query and invalid `X-Correlation-ID`, expects HTTP **401** and a safe regenerated UUID, then inspects a narrow **unprojected JSON gateway log** window **locally in memory**. It confirms that the actual WARN record reports a fixed `route=api`, exposes no injected marker or forbidden structured keys, and prints **only** a bounded PASS/FAIL verdict. The script does not emit or collect customer, payment or bearer/API-key values and does not change the effective fraud policy. This tests only **that synthetic negative request**; it is **not** blanket throwable/payload redaction certification. If it fails, record the failure without copying raw logs into the assessor pack.

### F3. Evidence and scope boundary

Record tested checkout SHA **and the newly built gateway image/recreation time**, Jaeger span screenshot and trace ID, any safe JSON projection, the verifier's PASS/FAIL console line and a reference to the matching Spec 14 CI run. **Reference result (24 Nov 2026):** operator obtained `PASS OBS-007: live gateway JSON denial event; HTTP 401; safe correlation UUID; synthetic path/query/header marker absent` after the readiness-guard fix. This is a prior observed example, not a substitute for the assessor's own replay; a fresh run must produce its own PASS, and the actual checkout SHA must be captured. Do not claim the old 24 November local containers were running PR #50's hardening before they were rebuilt. Defer full Node BFF/host synthetic payment trace continuity, cross-service exception-text redaction, all-service request logging and the repository-wide documentation overhaul until separately scoped workstreams are completed.


## G. Spec 15 — Repeatable ATM preflight performance demonstration (isolated CI)

**Assessor-friendly three-way entry point:** [Spec 15 Quick Start](10-assessor-atm-locust-quickstart.md) offers **(1) review existing, permanently versioned authentic Locust CSV results** ([performance evidence with original run links and file hashes](10-spec15-recorded-performance-evidence.md)), **(2) manually dispatch the disposable workflow on the original repository**, or **(3) fork and dispatch in an assessor-controlled GitHub account**. The historical evidence option needs **no fork, no GitHub write access, no local setup and no credentials**, but is transparently a **historical failed performance acceptance**: 10-user p95 **1,200ms >750ms** despite zero HTTP errors; optional 20-user exploration also failed. Do not call it a successful benchmark or a current-`main` replay. Separate local synthetic ISO/React functionality remains in section A3.

**Important:** This Locust scenario is an authenticated **ATM fraud preflight API** benchmark, **not** an ISO-8583 withdrawal/issuer/dispense benchmark. It never processes real customer data and **must not run against the assessor's retained Docker/PostgreSQL lab**. The general fraud Locust tests and the historical failed July stress CSVs do not measure ATM throughput. Details and honest acceptance boundaries are in [Spec 15](../../specs/15-atm-locust-performance-acceptance.md).

Use GitHub **Actions → Spec 15 isolated ATM preflight Locust benchmark → Run workflow**, on the reviewed `main` revision. This is deliberately **manual opt-in** to avoid consuming CI minutes or sending unsolicited load. A fresh hosted runner is verified empty before any service startup; the workflow bootstraps restricted disposable credentials, starts the actual gateway/fraud-service/PostgreSQL/Redis/Prometheus stack, checks authenticated ATM-V1 policy, runs a 5-user warmup (30s), a 10-user steady (120s), and a **conditional** 20-user exploratory (45s) stage **only when the 10-user steady evaluator accepts the baseline**. All samples are synthetic ZA approved or NG blocklisted requests (80/20). The command's safety gate rejects a local/remote target even if the assessor attempts to run it manually on an existing machine.

**Read the evidence, not just the green workflow badge:** Inspect `steady-verdict.txt` and the aggregate row of `steady_stats.csv`. Provisional steady targets are >=200 requests, >=5 **preflight requests/s**, <=1% Locust failures, p95 <=750ms, p99 <=1500ms. Errors include incorrect ATM verdicts, policy version or correlation IDs even if HTTP 200 was returned. The 20-user step is a capacity **exploration**, not a certified upper bound. Download `spec15-atm-preflight-<run-id>` artifact and compare 10-user Locust gateway/client latency against `resources.csv` (process CPU, JVM heap, Hikari connections, preflight counters) and numeric gateway/fraud-service latency attribution on revisions containing PR #64; Docker CLI resource snapshots were removed after hosted-CI failures. Note tool version, workflow URL, exact source SHA and any skips/failures in the assessor presentation.

No initial Locust ATM performance PASS is claimed until a successful **actual disposable operational workflow** has been executed and its job logs/artifacts inspected. Do not substitute existing local Prometheus/Grafana screenshots for load-response measurements; they capture operational activity at a different traffic level. Do not claim external issuer, payment history writes, ISO `0210`, real dispensing, or production banking SLOs.

**Data preservation:** No change to `.env`, `.local/atm-secrets.env` or any saved local volume. The fresh CI runner destroys **only its own ephemeral Compose project**. The comprehensive documentation rewrite remains deferred until all seven workstreams are finished.


### G1. Recorded operational performance failure — 24 November 2026

The first measured isolated benchmark [#45374806585](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45374806585) is **NOT an assessor PASS**. Its final 5-user warmup CSV shows 135 calls, 0 failures; the 10-user steady CSV shows 1,161 calls, **927 HTTP 503 failures (79.84%)**, 9.75 completed calls/s (including failed responses), and ~1,000 ms p95/p99. The attached numeric Prometheus resource samples show fraud-service UP at all 16 samples, process CPU peak ~53.5%, JVM heap peak ~249 MiB and zero Hikari active/pending at sampled points. No capacity/SLO claims can be made from a run failing expected business availability. This is **gateway-to-upstream/circuit-breaker diagnostic scope**, not permission to disable fail-closed resilience or relax thresholds.

A follow-up version of the workflow retains the strict steady acceptance gate and uploads an additional **bounded, synthetic-only** `gateway-after-steady.json` diagnostic snapshot (health, selected circuit-breaker state and HTTP response status counts when metrics are exported). It also saves the failed Locust exit status and both strict evaluator outputs, and **does not** escalate to 20 users after steady failures. When reproducing, examine those numerical metrics **before** concluding the circuit breaker is the cause. Raw request bodies, secrets, customer values, and unsanitized logs must not enter the assessor evidence pack. No workload is allowed against retained local assessor data.


### G2. Focused CI diagnostics — breaker transitions and direct-vs-gateway preflight

The manual **Spec 15 isolated ATM preflight Locust benchmark** now has a CI-only Compose overlay (`docker-compose.spec15-diagnostics.yml`) to expose fraud-service **only to 127.0.0.1:18081 on the disposable runner**. This is not enabled in normal assessor/local Docker Compose and does not expose customer or payment records. No production circuit-breaker or rate-limit configuration is changed. The Locust test remains **10 users for 120 seconds** with the previously stated strict latency/error-rate thresholds.

Download the run's `spec15-atm-preflight-<run-id>` artifact and inspect the additional safe evidence: `breaker-samples.jsonl` shows UTC sample timestamps, breaker state and classified Resilience4j call counts; `breaker-transitions.jsonl` records observed state changes between samples, **not exact event instants**; `breaker-actuator-events.json` contains sanitized event timestamps, state transitions and limited exception classifications **if** Actuator's event endpoint is available; `upstream-outcomes.jsonl` and `paired-service-comparison.csv` compare the same synthetic ZA/NG fraud assessments through gateway 8080 and directly through the isolated service 18081. When the gateway returns 503 but direct preflight remains HTTP 200 with the expected verdict, the gateway path is implicated. If direct also fails, investigate the fraud service or its dependencies first. A gateway OPEN state alone does **not** identify the initiating failure.

All diagnostic output uses known-safe categorical values, UTC timestamps and synthetic fixture labels only. No unfiltered service logs, responses, secret keys or user/customer identifiers are exported. Paired probes are deliberately limited to approximately four extra HTTP requests every ten seconds. The diagnostic result is **not itself** a performance PASS: the 10-user `steady-verdict.txt` and mandatory `resource-verdict.txt` still govern acceptance; the 20-user stage is skipped if steady fails. The assessor can independently replay the job in a new hosted CI runner without modifying the retained local database.


### G3. 24 November Spec 15 timeout investigation and verification

Manual benchmark [#45386141288](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45386141288) **FAILED** with 1,049/1,167 steady requests failing (89.89%) and p95 1,000 ms. Paired CI-only synthetic probes returned **22/22** correct direct fraud-service HTTP 200 assessments but **17/22** gateway HTTP 503s. Breaker CLOSED/OPEN/HALF_OPEN were observed. The initiating exception was not preserved in the bounded Actuator event window.

The gateway's reactive circuit-breaker TimeLimiter previously had **no explicit instance timeout**, although the Netty HTTP client response timeout was 60 seconds. The Spring Cloud CircuitBreaker documentation describes a default 1-second TimeLimiter, matching the approximately 1-second gateway latency pattern. An explicit, finite **5-second `fraud-service` TimeLimiter** is now included in `api-gateway/src/main/resources/application.yml` with a regression test. The original circuit-breaker behavior and all performance acceptance thresholds are **unchanged**. The diagnosis is strongly supported but does not substitute for a fresh measurement.

For independent verification run **the normal manual Spec 15 workflow** from the reviewed `main` revision on a *new disposable hosted runner* and compare `steady-verdict.txt`, `resource-verdict.txt`, `paired-service-comparison.csv` and `breaker-samples.jsonl`. **Do not** run Locust against the existing assessor Docker/database setup, and do **not** present the earlier failed run as a PASS. No production-like capacity claim should be made unless the new actual workload meets unchanged gates.


### G4. After TimeLimiter correction — distinguish 10-user availability from latency acceptance

Manual [run #45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) on merge `f699f971595aa7b0603c07ada513531a332744ca` yielded **1,151 steady 10-user requests, 0 failures, 9.67 HTTP responses/s, p95 1,200ms and p99 1,500ms**. The 5-second TimeLimiter appears to have eliminated the previous 10-user HTTP 503 errors: 20/20 direct and 20/20 gateway paired synthetic assessments succeeded and gateway breaker samples remained CLOSED during steady. **This is NOT a performance acceptance PASS** because p95 exceeded the unchanged **750ms** limit. The subsequent 20-user exploratory stage failed with **415/671 unexpected 503s**, and the old workflow's nonzero exit masked the main steady acceptance verdict.

The corrected workflow **runs the strict 10-user CSV evaluator before deciding whether to start the optional 20-user stage**, always saving the steady verdict and preserving the independent mandatory Prometheus resource check. The 20-user test is withheld if any 10-user criterion fails, even when Locust itself exits with code zero. The 10-user p95 requirement remains 750ms, and the circuit breaker remains active. For an assessor replay, review `steady-verdict.txt`, `resource-verdict.txt`, and `exploratory-skipped.txt` before drawing any capacity conclusion. A new manual isolated benchmark is required for acceptance; the historical run is a measured performance **FAIL**, not a setup defect.


### G5. Diagnosing the remaining 10-user p95 latency

After the TimeLimiter correction, manual run [#45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) showed **1,151/1,151 successful synthetic ATM V2 preflights at 10 users**, but **p95 1,200 ms**, exceeding the unchanged **750 ms** target. The existing 20-user exploration is not a substitute for this failed p95 gate.

On the next **disposable GitHub-hosted manual benchmark**, download the `spec15-atm-preflight-<run-id>` artifact and examine **`latency-samples.csv`** and **`latency-attribution.json`**. The new numeric-only sampler observes gateway and fraud-service server timer deltas, fraud-rule timer deltas, both JVMs' CPU fractions/heap/threads, Hikari DB pool active/pending, optional Reactor Netty active/pending and hosted runner load. Available histogram bucket bounds and the existing paired gateway/direct synthetic p50/p95 are reported alongside; missing metrics explicitly say `NOT_MEASURED`.

**Interpretation controls:** client-facing Locust `steady_stats.csv` remains the sole acceptance source for the 10-user p95. The server metrics include the bounded additional diagnostics and are not exactly matched request cohorts; do not subtract their means as an authoritative per-request gateway overhead. Low-rate paired requests are sequential and should only guide isolation, not replace full-load latency distribution. CPU peaks and load alone do not establish queueing; require observed Netty/Hikari pending metrics or additional targeted evidence before asserting a queue bottleneck. The gateway's Resilience4j circuit breaker, explicit five-second TimeLimiter, and the original throughput, failure and latency acceptance gates are **unchanged**. The regular assessor Docker database and keys are not touched.
