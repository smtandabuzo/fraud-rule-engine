# Assessor Quick Start — ATM Functional Demo and Spec 15 Performance Evidence

**Assessment:** Capitec Software Engineer: Back-End III (Cash Devices), Project 2 — Fraud Rule Engine Service with synthetic ATM extension.

**Choose one functional route and one performance-evidence route.** The **ATM functional path** demonstrates a simulated ISO-8583 payment lifecycle, persisted fraud evidence and the authenticated React UI. The **Spec 15 performance path** measures *only* the ATM V2 fraud-preflight **HTTP API**, not ISO-8583 transaction TPS, real ATM hardware, dispensing, settlement or an issuer switch.

> **Status (24 November 2026):** A successful **10-user performance acceptance has not yet been demonstrated**. The strongest completed historical benchmark (#45391522130) recorded **0 failures at 10 users**, but **p95 1,200 ms**, exceeding the unchanged **750 ms** requirement. Newer diagnostic code on `main` has passed contract CI but has **not** been performance-accepted. A green build/test CI badge is not a performance PASS.

## A. Functional evidence: synthetic ATM transactions in the React UI

On a **dedicated clean local developer host**, or a separate already-provisioned synthetic ATM lab with known safe credentials, follow the [assessor demonstration guide, section A3](05-assessor-demonstration.md#a3-atm-payment-history--the-primary-cash-devices-integration-demonstration) and the [root README ATM walk-through](../../../README.md#assessor-walkthrough--see-new-atm-transactions-in-the-live-ui). Do not run fresh bootstrap on retained volumes or regenerate credentials.

After the real application is started and an authorized user is signed in to `http://localhost:5173/#atm-transactions`, submit an **unused 12-character synthetic RRN** through the documented `scripts/local-atm.sh run` (approved) and `run-blocked` paths. Locate those RRNs in **ATM Transactions (live)** and inspect the persisted payment lifecycle, authorization decision, distinct ATM-V1 fraud evaluation, triggered rule outcomes and safe explanation. Use the existing [operator evidence](09-operator-acceptance-2026-11-23-atm-history.md) only as *historical* proof when an independent local reproduction is not possible.

**Separation of scope:** these local synthetic ISO `0200/0210` tests are not produced by Locust. They include mocked payment/issuer behavior and durable transaction evidence; Locust does not perform issuer settlement, reverse/dispense testing or persisted ISO lifecycle verification.

## B. Performance: choose one of THREE independent options

### Option 1 — Read the pre-recorded performance demonstration (NO setup, NO fork, NO GitHub write access)

Start with the version-controlled [Spec 15 recorded performance evidence](10-spec15-recorded-performance-evidence.md). It includes the *actual checked-out SHA, GitHub run and artifact references, measured warmup/steady/exploratory totals, criterion-by-criterion PASS/FAIL, and the SHA-256 of the downloaded evidence archive and important CSV files*. The file remains readable after GitHub Actions deletes its temporary ZIP.

Where artifacts are still retained, open [run #45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) and download **`spec15-atm-preflight-45391522130`** from **Artifacts**. Read `steady.html`, `steady_stats.csv` and the resource and circuit-breaker diagnostics. This is the actual completed post-TimeLimiter run, **not** a benchmark of the current `main` revision with the subsequent latency-attribution changes. Artifacts have a **14-day retention policy**; a missing artifact should be reported as expired, not reconstructed or called a fresh pass.

**What this option establishes:** reproducible *historical observations* and honest performance engineering, including the failure of the 750 ms p95 acceptance gate. It does **not** certify current code or make failing thresholds pass.

### Option 2 — Run the dedicated benchmark on the original repository (requires Actions write permission)

1. Navigate to [Spec 15 isolated ATM preflight Locust benchmark](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/spec15-atm-benchmark.yml).
2. Choose **Run workflow**, select `main`, then select **Run workflow** again. A reader who lacks permission to dispatch the workflow will not see this control.
3. Open the resulting run. The workflow uses a **new GitHub-hosted Ubuntu runner**. It refuses existing Docker containers, volumes or credential files; initializes private **synthetic** credentials; starts PostgreSQL, Redis, fraud service, gateway and monitoring; and exercises `POST /api/v2/atm/assessments` with **ZA APPROVED** and **NG BLOCKED** fixtures.
4. Inspect its result and download **`spec15-atm-preflight-<run-id>`** under **Artifacts**. Check `steady-verdict.txt` and `resource-verdict.txt` first. A red run may be a correct **performance acceptance FAIL** rather than an environment failure. Do not infer success from an isolated green CI build/test badge.

**Fixed workload:** 5-user 30-second warmup; **10-user 120-second acceptance baseline**; optional 20-user 45-second exploratory increase only if the 10-user Locust run and its strict performance evaluator pass. The 20-user stage is diagnostic, not a substitute for 10-user acceptance.

### Option 3 — Fork and run independently (no write access to this repository)

1. Use **Fork** on the GitHub repository to create an authorized copy under the assessor's account.
2. In their fork, open **Actions** and enable workflows if GitHub has disabled them for the newly forked repository. Ensure their account/repository has suitable Actions runner access and usage quota.
3. Verify the copy contains `.github/workflows/spec15-atm-benchmark.yml`, that it is present on the fork's **default branch**, and that the desired tested commit is checked out. Manually run the same workflow from that branch.
4. Compare the fork's `environment.txt` SHA, action run status, Locust CSV, `steady-verdict.txt`, `resource-verdict.txt`, and resource/latency diagnostics with the published criteria. The exact result may vary with hosted-runner capacity and dependencies; record the SHA and runner information.

**Safety boundary:** Only the dedicated `workflow_dispatch` CI workflow provisions the disposable test environment. **Do not** run the Locust script against a normal local Compose stack, an assessor's retained PostgreSQL volumes, a corporate network, or a live ATM/payment endpoint. Do not copy `.env`, `.local/atm-secrets.env`, API keys or real customer information into forks.

## C. How to judge a new run

| Steady-stage metric | Required acceptance |
| --- | --- |
| Concurrent users | 10 for 120 seconds |
| Completed HTTP requests | At least 200 |
| Aggregate response throughput | At least 5 responses/second (includes failures; check failure gate separately) |
| Failed requests | At most **1%** |
| Client-facing p95 | At most **750 ms** |
| Client-facing p99 | At most **1,500 ms** |
| Resource evidence | `resource-verdict.txt` reports **PASS** and mandatory Prometheus sampling complete |

**Primary decision files:** `steady_stats.csv` is the source of measured client-facing p95/p99 and throughput, `steady-verdict.txt` applies the immutable criteria, and `resource-verdict.txt` validates scrape and policy evidence. `latency-samples.csv` and `latency-attribution.json` (on commits including PR #64) contain additional **diagnostics**, not alternate performance-acceptance criteria. `paired-service-comparison.csv`, `breaker-samples.jsonl`, and `gateway-after-steady.json` help identify gateway versus fraud-service failures. Metrics absent from a particular historic run must be marked **not collected**, never invented.

## D. Evidence and revision discipline

- **Recorded historical demonstration:** [record 10](10-spec15-recorded-performance-evidence.md). The strongest prior run had 0% 10-user HTTP errors but failed p95 and later 20-user exploration; it is **not** a baseline performance PASS.
- **Latest CI implementation:** inspect the actual Git SHA of the assessor's checkout; the historical run `f699f971...` does **not** cover the subsequently merged latency diagnostics on current `main`.
- **Functional verification:** use [section A3](05-assessor-demonstration.md#a3-atm-payment-history--the-primary-cash-devices-integration-demonstration) and [local ATM history evidence](09-operator-acceptance-2026-11-23-atm-history.md).
- **Deep engineering context:** [Spec 15 acceptance register](../../specs/15-atm-locust-performance-acceptance.md); it records failed attempts and the TimeLimiter correction.
- **Do not present:** a legacy merchant Locust CSV as ATM V2 evidence; a CI contract PASS as a load-test PASS; a preflight HTTP request as a fully settled ISO payment; or a historic run as a fresh result.

**Recommended assessor workflow:** Start with **Option 1** to review the already recorded outcome without any setup. If independent repeatability is required, use **Option 2** (repo write access) or **Option 3** (personal fork). For the actual ATM transaction history and React integration, separately follow **A**.
