# Spec 15 — ATM fraud-preflight load testing: audit, workload and acceptance

## 24 November 2026 — verified failing baseline and authentication optimization candidate

- **Latest verified isolated 10-user benchmark:** [#45403872519](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45403872519) at `a15db63459651f11180a2b9abbdca27cf7eba59b`. **FAIL**: 1,002 completed HTTP preflight requests, 8.44 RPS, 0% errors; **p95 1,800 ms > 750 ms** and **p99 2,300 ms > 1,500 ms**. Monitoring PASS does **not** override failure.
- Latency attribution reports mean *password hash verification* 211.97 ms, mean active-key DB lookup 77.84 ms, mean total API-key validation 289.89 ms, mean ATM preflight 434.56 ms. These are aggregate server measurements, not interchangeable with Locust client percentiles.
- **Proposed focused correction, not an acceptance PASS:** process-local bounded HMAC-keyed fingerprint cache remembers **only** the stored BCrypt hash that has previously been successfully verified for a presented raw credential. Every HTTP request still fetches the active-key records and resolves the current role/customer scope from those records. A deactivated or rotated hash is not present in that request's active-key rows, so the fast path cannot authorize it; on mismatch the entry is removed and normal BCrypt verification applies. The cache stores no raw credentials or unkeyed credential digest, is bounded to 256 entries, and uses a random startup HMAC key; unknown/invalid credentials still undergo normal BCrypt checks. No bypass on the first successful use and no relaxation of failed authentication.
- Regression tests explicitly exercise repeated successful authentication with one BCrypt check, active-key refresh on every request, immediate deactivation, rotation, scope and role changes, wrong-key denial, and low-cardinality timing metrics.
- **Outstanding:** PR #67 (one-Redis-snapshot-per-ATM-assessment) remains **OPEN / NOT MERGED**. Its prospective latency gains must not be attributed to a new benchmark until separately merged and measured. Neither an API-key correction nor the future Redis optimization is proof of p95/p99.
- **Gate unchanged:** >=200 completed HTTP requests, >=5 RPS, <=1% HTTP failures, **p95 <=750ms**, **p99 <=1500ms**, mandatory Prometheus/resource monitor. Run only in the fresh disposable GitHub-hosted Spec 15 environment. **Keep status FAILED until a new, exact-SHA 10-user run passes every acceptance criterion.**


**Workstream:** 5 of 7. **Status:** initial harness **IMPLEMENTED / CONTRACT CI PASSED** (run #45368287137); full disposable runtime benchmark **NOT YET EXECUTED**. Updated 24 November 2026. **No ATM performance capacity has yet been measured by this new harness.**

## 1. Existing evidence audit (do not mix benchmark populations)

| Asset | Observed behavior | Interpretation |
| --- | --- | --- |
| `load-tests/locustfile.py` | Functional (1 user), steady load (50), stress (200), soak (10), targeting general `/api/v1/evaluations/assess`. Uses a hardcoded legacy `test-api-key-dev-001`, relies on broad general-fraud routes and has no ATM V2 workload. | Retain as **legacy general-fraud** test suite. Do not reuse its authentication or run it against ATM/retained data. |
| `load-tests/spike_shape.py` | 4-minute spike, imports legacy `LoadTestUser`. | Existing burst scenario is unrelated to ATM preflight; do not automatically run. |
| `load-tests/results/stress_stats.csv` | Dated July 2026: 2,669 attempts, 2,412 failures (~90.37%), 5.62 RPS, aggregate p95 61,000 ms, p99 89,000 ms. | **Failed historical general-fraud stress run**, not a successful benchmark or ATM result. |
| `load-tests/results/stress_failures.csv` | 403 (authentication/authorization) and 500 errors; causes not independently established. | Do not extrapolate stress capacity from these failures. |
| Spec 13 instrumentation | `atm_fraud_preflight_total` low-cardinality verdict counter, `atm_fraud_preflight_duration_seconds_bucket` timer, HTTP histogram, Prometheus + Grafana. | **Verified operationally**, but no prior steady-state load benchmark. These measure **fraud preflight**, not final ISO/issuer/dispense latency. |
| Spec 14 tracing | Gateway→fraud-service OTLP/Jaeger observed locally; JSON log correlation verified. | Suitable qualitative latency-path diagnosis, not a replacement for timed throughput measurements. |
| Gateway rate limit | Redis token bucket currently configured 200 replenish tokens/sec, burst 500, per resolved API key; GET retries only. | Test below rate limit so it measures legitimate request latency rather than artificially enforced HTTP 429s. Historical ADR default 5/10 is not current configuration. |
| Resources | JVM heap, process CPU, Hikari pool available from Micrometer; `docker stats` gives container CPU/memory. | Capture simultaneous metrics before interpreting throughput. |

## 2. Correct scope and immutable safety boundaries

The test target is **real authenticated `POST /api/v2/atm/assessments` via the API Gateway**. It evaluates the current `ATM-V1` policy using synthetic fixture values; it does **not** write `payment_demo.payment_lifecycle`, generate ISO 0200/0210, allocate cash, invoke real issuers or test recovery. It is therefore wrong to report the benchmark's requests/second as **ATM ISO TPS**. General REST `fraud_evaluations` writes are also not in the workload.

**No traffic shall be directed to the operator's existing local Docker/database environment.** The automated entry point is an **opt-in GitHub Actions `workflow_dispatch`**, hosted on a new disposable Ubuntu runner only. It checks no existing containers/volumes/credentials, creates new restricted CI-only SYSTEM credentials and service data, and tears down its own named project. At runtime the Locust harness refuses to start without `CI=true`, `GITHUB_ACTIONS=true`, `SPEC15_DISPOSABLE_TARGET=true`, matching `API_KEY_PAYMENT_GATEWAY`, and loopback `http://127.0.0.1:8080`. This is a precaution, not permission to falsify the flags on a retained computer. No manual local load command is recommended.

## 3. Synthetic assessment mix and run profile

| Scenario | Request fixture | Weight | Assertions |
| --- | --- | ---: | --- |
| Standard ZA | Fixed synthetic terminal/account/customer, ZA, ZAR 100.00, past-day 12:00 SAST | 80% | HTTP 200, policy ATM-V1, verdict APPROVED, no triggered rules, correlation UUID echoed |
| Blocked-country NG | Same synthetic fixture with country NG | 20% | HTTP 200, policy ATM-V1, verdict BLOCKED and COUNTRY_BLOCKLIST actually triggered, correlation UUID echoed |

The steady-state CSV gate additionally requires both scenario names and an actually observed **10%–30% BLOCKED** mix (tolerance around the requested 20%), with the two scenario counts totaling the aggregate. Non-finite latency statistics fail closed. All requests use new opaque correlation UUIDs; no actual account/card/customer identifiers are used, and the request is not persisted as an ISO payment. Locust marks an HTTP 200 with the wrong policy/verdict as a **failure**. A disposable baseline seeded from current policy is a prerequisite; do not weaken assertions to turn broken policy into a successful benchmark.

| Stage | Concurrent users | Spawn rate | Duration | Role |
| --- | ---: | ---: | ---: | --- |
| Sanity/warmup | 5 | 1 user/s | 30 s | Basic request and policy correctness |
| Steady assessor baseline | 10 | 2 users/s | 120 s | **Provisional acceptance gate** |
| Bounded exploratory increase | 20 | 5 users/s | 45 s | Inspect degradation, **not** an asserted capacity ceiling |

Each virtual user uses `constant_pacing(1.0)`, so offered load is bounded at **approximately one completed task/user/second**, with actual throughput determined by latency and ramp-up. This is deliberately **below** the configured gateway 200 RPS rate limiter. These are *illustrative conservative preflight loads*, **not** a measured representation of Capitec production transaction traffic.

## 4. Provisional measurement and acceptance targets

For the **steady 10-user run only** (prior to seeing actual results):

| Metric | Demonstration threshold | Why |
| --- | --- | --- |
| Successful preflight HTTP and business contract | All expected 200+verdict+correlation checks; failures <= **1.0%** total | Non-200, incorrect verdict and contract mismatches all count as failures |
| Requests completed | >= **200** | Prevent trivial/near-empty successes |
| Completed throughput | >= **5.0 preflight requests/s** | Verify sustained activity, not offered users |
| Client-observed p95 response | <= **750 ms** | Provisional local-lab target, not a banking SLA |
| Client-observed p99 response | <= **1500 ms** | Provisional tail-latency target, not a banking SLA |
| Additional 20-user step | Record errors, RPS, p95/p99 without an automatic PASS threshold | Explore capacity shape; never silently merge into the steady acceptance metric |

Targets were chosen *before* seeing performance results and are **hypotheses**, not historical measured service commitments. No benchmark PASS or production-ready capacity claim is warranted until the separate disposable workflow actually runs successfully.

## 5. System resource and observability evidence

The CI workflow samples numeric Prometheus values approximately every 10 seconds and exports `resources.csv`: fraud-service scrape `up`, JVM heap bytes, process CPU fraction, Hikari active/pending connections and ATM APPROVED/BLOCKED preflight counts. Locust HTML/CSV reports are retained per stage. **Hosted Docker CLI `stats` collection was removed** after two pre-load CI failures; numeric Prometheus observations remain mandatory. The report does not claim container-level Docker CPU/memory snapshots. A separate fail-closed resource evidence validator requires at least five healthy fraud-service scrape samples, finite process CPU and positive JVM heap observations, plus increases in both preflight-verdict counters; it reports only numeric aggregate peaks/deltas in `resource-verdict.txt`. There is **no production CPU or heap capacity SLO** asserted before measuring hardware behavior. All evidence is generated in the disposable CI runner and uploaded as **short-lived CI artifacts**. The Prometheus time series identify fraud preflight outcomes; they are not authoritative issuer result rates. Evaluate memory/pool trends alongside client percentiles, not on request counts alone.

The **existing Grafana dashboard** includes ATM verdict-rate and p50/p95/p99 *service-side preflight* latency series. Locust percentiles are **client-observed gateway HTTP latency** and need not match Grafana service-only latency. Jaeger can explain a slow sampled trace in the CI environment; it does not certify statistical percentiles.

## 6. Repeatable assessor procedure (no data reset on assessor laptop)

1. Open GitHub **Actions → Spec 15 isolated ATM preflight Locust benchmark → Run workflow**, on the accepted revision of `main`. Do not target the existing desktop Docker services.
2. Confirm the log's **fresh hosted runner guard** and new synthetic credential generation PASS before any load. The exact commit SHA and test tool version are written into the evidence artifact.
3. Review functional correctness before measured load. Evaluate **the steady test's** Locust HTML/CSV summary and `steady-verdict.txt`; verify the exploratory 20-user stage is reported separately.
4. Download the workflow's `spec15-atm-preflight-<run_id>` artifact: `environment.txt`, `smoke_stats.csv`, `steady_stats.csv`, `exploratory_stats.csv`, HTML reports, `resources.csv`, `resource-verdict.txt`, and the mandatory numeric Prometheus resource evidence; no Docker CLI resource snapshots are collected on hosted CI. No credentials or raw request bodies should be in the artifact.
5. Correlate client p95/p99 with Prometheus resource usage and ATM preflight counter deltas; note the exact revision, run URL, runner configuration and observed threshold disposition.
6. **Do not claim** physical ATM transaction TPS, issuer service availability, real ATM concurrency, production SLOs or financial settlement.

### Automated verification inventory

- `load-tests/atm_locustfile.py`: synthetic-only, authentication-protected 80/20 policy workload.
- `load-tests/atm_safety.py`: strict CI/loopback/disposable credential guard.
- `load-tests/spec15_evaluate.py`: data-driven fail-closed evaluator of Locust aggregate CSV.
- `load-tests/spec15_metrics.py`: read-only aggregate Prometheus resource sampler.\n- `load-tests/spec15_resource_check.py`: fail-closed evidence completeness and scrape health gate; does not assert production CPU limits.
- `load-tests/test_spec15.py`: safety and threshold unit tests.
- `.github/workflows/spec15-locust-contract.yml`: lightweight PR CI for syntax and safety contract; does **not** benchmark.
- `.github/workflows/spec15-atm-benchmark.yml`: **manual** isolated live benchmark; only it can establish new runtime performance.

**Disposition now:** AUDIT COMPLETE; performance harness IMPLEMENTED, isolated safety/fixture/threshold test CI **PASSED** in [run #45368287137](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45368287137). The manually dispatched real-service benchmark and resulting **measured performance verdict remain PENDING**. Preserve historical failed measurements and honest scope limits. The broader repository documentation consolidation remains deferred until completion of all seven workstreams.

## Operational attempt #45368864297 — pre-benchmark environmental blocker (24 November 2026)

**Run:** [GitHub Actions #45368864297](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45368864297), job #138357610655, source `2092ef39c34e11c8fba7fda083cc9cb79d927e8b`. The disposable-host guard, isolated synthetic credentials, Docker Compose startup, gateway/fraud-service health checks, authenticated SYSTEM preflight (HTTP 200), and NG blocked-country preflight all **passed**. The next step, `Record fixed test environment and safe metric baseline`, created `environment.txt` and confirmed Compose services, then stopped at the optional `docker stats --no-stream` snapshot with **exit 255**. No Docker diagnostic explanation was printed; do **not** claim a verified daemon root cause. **Locust load did not start**: no measured RPS, latency, failures or capacity result exists for this run. Cleanup removed only the disposable CI project's resources and its secrets.

**Focused corrective action:** a `docker stats` failure now yields a visible `UNAVAILABLE` marker in the supplemental before/after snapshot files instead of failing the benchmark before any traffic. The **mandatory** numeric Prometheus resource sampler, CPU/heap and scrape completeness gate, Locust business assertions, p95/p99, throughput and <=1% failure acceptance limits remain unchanged and fail closed. This differentiates resource evidence availability from Docker CLI snapshot availability; no performance threshold is relaxed.

**Disposition:** historical operational attempt **FAILED BEFORE MEASUREMENT**; do not count as a failed ATM performance benchmark or as a PASS. After this focused fix passes CI, re-dispatch the **manual isolated** benchmark using the merged `main` revision. Record the next run separately; do not rerun the previous SHA or execute load against retained operator data.

## Operational attempt #45370727611 — repeat hosted Docker stats blocker (24 November 2026)

**Run:** [#45370727611](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45370727611), job #138364016839, source commit `e04234191b05bcb6cf0609d79560021132077a39`. Fresh disposable CI host, running/healthy Docker Compose services, authenticated SYSTEM HTTP 200 and NG blocked-country preflights were all successful. The benchmark again stopped at **Record fixed test environment and safe metric baseline**, immediately after `PASS: Compose services running (no credentials printed)`, with exit **255**. Although PR #56 had wrapped the optional `docker stats --no-stream` in a conditional, it did not prevent this failure. No Locust workloads ran, and **no throughput, p95/p99, or capacity result exists** for either operational attempt. The actual underlying Docker failure is not diagnosed from these logs; no broader assertion is made.

**Corrective strategy:** remove all invocations of hosted-runner `docker stats` from this workflow, including the supplementary before/after snapshots. Retain the **mandatory** `resources.csv` Prometheus sampling and `spec15_resource_check.py` evidence-health gate, including process CPU, JVM heap, scrape health, and both ATM verdict counter increases. Locust's threshold checks and isolated runner safeguards remain unchanged. This removes an optional *data collection mechanism*, **not** a performance acceptance threshold. A new manually dispatched run on merged `main` is required before claiming any ATM benchmark result.


## Operational attempt #45372882722 — misleading Compose status pipeline (24 November 2026)

**Source:** [GitHub Actions run #45372882722](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45372882722), job #138371380594, commit `b5d9e8ef1684ac2d105d5cb6ae7fa205ba702531`. Container startup, health checking, and authenticated synthetic approved/blocked ATM preflight requests completed. The next step `Record fixed test environment and safe metric baseline` printed `PASS: Compose services running (no credentials printed)` immediately before terminating with exit **255**, without reaching Locust.

**Root cause of the misleading status:** `docker compose ps --format json | python3 -c 'import sys,json; print("PASS: Compose services running (no credentials printed)")'` unconditionally printed PASS without reading stdin. With `set -euo pipefail`, an upstream `docker compose ps` exit code 255 still failed the step, despite the misleading PASS message. The reason `docker compose ps` itself exited 255 is **not established** by the available logs. This is the third failure before the benchmark measured any traffic, **not** a p95, p99, error-rate, or throughput result.

**Focused fix:** remove the untrusted status pipeline from the pre-benchmark evidence stage. Keep the preceding **actual** healthy startup gate and authenticated approved/blocked endpoint checks. Enhance contract CI to assert that the unsafe pipeline cannot reappear and the authentic health and preflight checks remain. All Locust workload thresholds and Prometheus CPU/JVM heap/scrape/verdict gates stay unchanged. Once the PR has passed CI and merged to `main`, the manually dispatched **disposable** benchmark must be repeated to gather the first performance results; no local assessor data may be used.

## Operational attempt #45374806585 — first measured ATM preflight benchmark (24 November 2026)

**Evidence:** [GitHub Actions run #45374806585](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45374806585), job #138378058361, source `cf5dbfd8a83589540035ae058b20024aa86c53c8`, **downloaded workflow artifact** `spec15-atm-preflight-45374806585` (artifact ID `14909414931`). Unlike attempts #45368864297, #45370727611 and #45372882722, this run **executed a measured Locust workload**, and **FAILED** legitimate workload correctness/availability limits.

| Metric | 5-user warmup | 10-user steady (final artifact CSV) |
| --- | ---: | ---: |
| Requests | 135 | 1,161 |
| Failed | 0 | 927 |
| Failure rate | 0% | **79.84%** |
| Completed request rate | 4.73 preflight requests/s | 9.75 preflight requests/s (mostly failures) |
| Client p95 | 640 ms | ~1,000 ms |
| Client p99 | 710 ms | ~1,000 ms |
| Result | Contract/HTTP checks passed | **FAILED**; 503s disqualify throughput and latency claims |

The terminal's final periodically printed aggregate differs slightly from the finalized CSV, because the sample is updated at different shutdown moments. Use **artifact CSV** for final totals, not 1,180/943 from the last terminal table. The artifact's `steady_failures.csv` reports 749 failed ZA APPROVED calls and 178 failed NG BLOCKED calls, both with unexpected HTTP **503**. First recorded 503 was at **10:30:57 UTC**, shortly after starting the 10-user stage at 10:30:52 UTC. No evidence of policy/verdict mismatch was recorded for HTTP 200 responses.

**Mandatory resource artifact:** `resources.csv` had 16 samples; fraud-service scrape `up=1` throughout, process CPU fraction peaked ~0.535 (53.5%), JVM heap usage peaked 261,502,432 bytes (~249 MiB), Hikari active and pending connections sampled at 0, and ATM APPROVED/BLOCKED counters increased. Those snapshots do **not** establish capacity, but do not indicate clear fraud-service CPU/heap/pool exhaustion. Rapid 503s with initially successful calls raise a *hypothesis* of gateway circuit-breaker activation or gateway→upstream faults; **the cause is not established from the retained Locust/Prometheus files**, and 503 responses are genuine failures, not acceptable business verdicts.

**Diagnostic follow-up (not a performance fix):** modify the isolated benchmark to capture a bounded after-steady gateway Actuator/Prometheus numerical snapshot, including Resilience4j circuit-breaker state and HTTP status counts when exported, **without printing labels, paths, raw logs or credentials**. Capture the Locust exit code, evaluate the failed steady CSV regardless of Locust's nonzero status, and skip unnecessary 20-user exploratory escalation after a failing steady run. Preserve the **same** error-rate, 5 RPS, 750 ms p95, 1500 ms p99, 200-request and mandatory Prometheus resource evidence gates. CI contract tests must verify those gates are still active. Only a fresh **manual, disposable** benchmark can confirm whether the circuit breaker actually opened; do not close Workstream 5 based on diagnostic test CI.


## Operational attempt #45378057563 — confirmed OPEN gateway circuit breaker (24 November 2026)

**Source:** [GitHub Actions #45378057563](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45378057563), job #138389500996, source commit `bce5cb7e50ab6c2cabe5446a3aadc3853425b07e`; original workflow artifact `spec15-atm-preflight-45378057563`, artifact ID `14913236218`, independently inspected after retrieval. This is a **measured failed performance test** and **is not a CI infrastructure failure**.

| Gate / observation | Measured outcome | Decision |
| --- | --- | --- |
| Warmup, 5 users | 135 requests, **0 failed**; 4.71 req/s, aggregate p95 730ms, p99 760ms | Warmup succeeds; no throughput-capacity conclusion |
| Steady, 10 users | **1,173 requests**, **1,061 failed** (90.45%), ~9.84 responses/s **including failed 503s** | **FAIL** (error limit <=1%) |
| HTTP failure types | 842 unexpected 503s (ZA expected APPROVED), 219 unexpected 503s (NG expected BLOCKED) | **FAIL** for both synthetic fixtures |
| Client response latency | Aggregate p95 **1,000ms**, p99 **1,000ms** | p95 **FAIL** against <=750ms; p99 within <=1500ms, but failures disqualify SLA claim |
| Gateway health | `UP` after steady run | Gateway process alive, not proof of upstream health |
| Gateway circuit breaker `fraud-service` | **OPEN=1**, CLOSED=0, HALF_OPEN=0; buffered calls 10, recorded failure rate **60%** | **CONFIRMED OPEN** in after-steady snapshot; configured gateway threshold is 50% failures / 10-call window |
| Gateway HTTP response metrics | 503 count **1,068**, 200 count **262** | Includes startup, preflights and other gateway traffic; **not** the per-stage Locust totals |
| Fraud-service Prometheus | 16 healthy UP samples; peak process CPU ~**56.8%**, peak JVM heap ~**183.8MiB**, Hikari active/pending sampled at 0; approval/block counters increased | **PASS resource evidence gate**, no obvious CPU/heap/connection-pool saturation in samples |
| 20-user exploratory test | `exploratory-skipped.txt` recorded safe skip after 10-user failure | Correctly prevented unnecessary escalation |

**Source inspection:** `gateway-after-steady.json` records `resilience4j_circuitbreaker_state__state_open=1.0`, `state_closed=0.0`, `resilience4j_circuitbreaker_failure_rate=60.0`, `resilience4j_circuitbreaker_buffered_calls=10.0`. Thus the prior circuit-breaker hypothesis is now **verified at the end-of-test snapshot**. The snapshot does **not** identify which upstream calls failed or why; no conclusion about database failures, Redis, upstream timeouts, circuit-breaker thresholds, or incorrect policy logic is supported yet. Historical `503` response counts primarily reflect **short-circuiting once open**, not necessarily individual fraud-service errors.

**Observed onset:** from `steady_stats_history.csv`, failures begin approximately 6 seconds after the 10-user stage began. The gateway's `CircuitBreaker` route currently uses a 10-call sliding window, 50% failure-rate threshold and a 10-second open duration; these settings explain possible breaker transitions but do **not** establish the initiating fault. A successful 5-user warmup is not evidence that 10 users should be accepted without investigation.

**Engineering decision:** leave **Workstream 5 acceptance OPEN/FAILED** on this run. Preserve 10-user/120s baseline, <=1% failures, <=750ms p95, <=1500ms p99, >=5 aggregate preflight responses/s (the **existing evaluator** measures all responses, including failures; this is NOT successful throughput), and mandatory resource evidence. Future improvement: also report successful-response throughput explicitly without changing the current gate. Next isolate **actual upstream error categories** (timeout, connect error, non-2xx, denied access, persistence/Redis, etc.) with **bounded synthetic-only diagnostics on the disposable runner**, ideally paired before/after circuit-breaker metrics and a tightly controlled direct fraud-service comparison within CI (not against any retained local data). Do not disable the circuit breaker, mask 503s, relax performance limits or infer root cause from the final state alone.


## Focused diagnostic workstream — timestamped breaker transitions and direct-upstream comparison (24 Nov 2026)

**Scope:** diagnostics only; the existing 10-user/120-second Locust acceptance gate and HTTP 503 failure classification are **unchanged**. The benchmark is still **manual `workflow_dispatch` on an empty GitHub-hosted runner**, never against an existing assessor computer, database or real card/customer records.

Three complementary evidence channels now run **during the steady stage**, alongside the existing Prometheus system-resource sampler and normal Locust traffic:

1. **Breaker state changes and error classifications:** `load-tests/spec15_live_comparison.py` samples the gateway's **fraud-service breaker state** every five seconds, saving `breaker-samples.jsonl` (UTC observation time, CLOSED/OPEN/HALF_OPEN when actually exported, sliding-window failure rate, aggregate failed/successful/not-permitted call counts). If two consecutive valid samples show a change, `breaker-transitions.jsonl` records before/after states and the **observation time**, clearly noting that the exact transition occurred *between* samples. In parallel, the diagnostic attempts to query the **CI-only exposed** `/actuator/circuitbreakerevents` endpoint and saves a strictly sanitized `breaker-actuator-events.json` containing only server-provided event timestamps, known event types and coarse failure classes (timeout / connection / 5xx / other). **Do not claim an exact transition timestamp, missing event, or detailed exception classification if the endpoint or event ring buffer is unavailable**. The event data never includes raw throwable messages or dynamic label strings.
2. **Gateway versus upstream HTTP outcomes:** `upstream-outcomes.jsonl` and the `paired-service-comparison.csv` retain UTC timestamps, status codes, response-category classifications and elapsed milliseconds only. The classification differentiates gateway HTTP 503, direct service HTTP 5xx, request contract mismatch, connection errors and timeouts. Client-visible gateway 503s with **direct service healthy and expected verdict** indicate gateway-path failure, but do **not** by themselves prove an initiating gateway exception. The existing endpoint's `GatewayFallbackController` remains unchanged.
3. **Bounded direct service comparison:** the disposable CI-only `docker-compose.spec15-diagnostics.yml` overlay binds fraud-service to `127.0.0.1:18081` **only on the ephemeral hosted runner**. Every alternate five-second sample sends **exactly two synthetic fixtures (ZA and NG)** through both the gateway (`127.0.0.1:8080`) and direct loopback fraud-service. This is ~four additional low-rate requests per ten seconds (not 10 more Locust users); it uses the same synthetic SYSTEM credential from freshly bootstrapped CI and the same existing ATM-V1 expected results. The direct probes include the local gateway-source marker solely to exercise the same trusted fixture path on the isolated runner. **No direct service exposure is added to regular Compose, Kubernetes, production or the retained assessor lab**.

All diagnostics are additive to existing Locust results; they **do not substitute** for the 10-user validation gate. Raw request/response bodies, credentials, card data, account identifiers and unfiltered gateway/fraud-service logs are **never saved or printed**. If the Actuator event endpoint is absent, the artifact explicitly records `unavailable` rather than inventing a history. Interval-sampled state captures can miss rapid CLOSED→OPEN→HALF_OPEN oscillations; the assessor should distinguish sampled observations from an exact Resilience4j event timeline.

**Assessor files in the disposable workflow artifact:** `breaker-samples.jsonl`, `breaker-transitions.jsonl`, `breaker-actuator-events.json`, `upstream-outcomes.jsonl`, `paired-service-comparison.csv`, plus unchanged `steady_stats.csv`, `steady_failures.csv`, `gateway-after-steady.json`, `resources.csv`, `steady-verdict.txt` and `resource-verdict.txt`. If load fails, the main strict evaluator **must still report FAIL** and the 20-user exploratory run remains skipped. The next operational run's results are **not yet known**; this code is diagnostic instrumentation and **does not establish the root cause of the existing 503 failure**.


## Operational attempt #45386141288 — gateway TimeLimiter configuration mismatch identified (24 November 2026)

**Source:** [manual benchmark #45386141288](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45386141288), job #138417435819, artifact `spec15-atm-preflight-45386141288` (ID `14916582365`). The diagnostic CI overlay executed successfully, and the *strict performance gate correctly rejected* the measured traffic: steady **1,167** responses, **1,049 failed** (**89.89%**), **9.79 aggregate responses/s** including 503s, **p95=1,000 ms** (over 750-ms limit), **p99=1,100 ms**, and mandatory resource evidence **PASS** (16 samples, fraud-service UP, CPU peak 100%, JVM heap peak 221 MiB). Warmup: **135** requests, zero errors, p95 750 ms. No valid 10-user performance PASS exists.

The new safe paired diagnostic shows **22/22 direct fraud-service synthetic ZA/NG requests returning HTTP 200 with the expected ATM-V1 contract**, while **17/22 gateway-routed peers returned HTTP 503**, despite the same synthetic fixture. The breaker samples include 14 OPEN, 6 CLOSED and 2 HALF_OPEN observations, with 14 inter-sample transition records. The Actuator event buffer exposed 95 NOT_PERMITTED, 3 SUCCESS and 2 state transitions within its retained 100 events; no initiating error event was retained, and event timestamps were missing from the exported response. **Do not claim an exception class was directly observed.** At least some gateway requests failed around **1,014–1,022 ms**, and others short-circuited at ~4–30 ms while breaker OPEN.

**Configuration finding:** Source audit found `spring.cloud.gateway.httpclient.response-timeout: 60s` and a Resilience4j reactive circuit breaker with **no explicit `resilience4j.timelimiter.instances.fraud-service.timeout-duration`**. The Spring Cloud CircuitBreaker reference documents that the enabled-by-default TimeLimiter uses the Resilience4j **1-second** default when not configured. This is a coherent explanation for gateway calls timing out around one second and subsequently opening the breaker; the snapshot does **not** directly show `TimeoutException` in a retained event, so causal diagnosis remains **strongly supported, not directly proven**. Upstream direct measurements remained successful during gateway 503s. Reference: https://docs.spring.io/spring-cloud-circuitbreaker/reference/spring-cloud-circuitbreaker-resilience4j/circuit-breaker-properties-configuration.html

**Focused corrective action:** Set a finite per-instance reactive TimeLimiter **5 seconds** for `fraud-service`, enabling cancellation, while retaining the 10-call/50% circuit-breaker, fallback behavior and existing 60-second Netty response timeout. The new packaged-YAML regression test ensures the time limit remains explicit. **This is a configuration correction, not acceptance-threshold relaxation:** the existing 10-user/120s 1%-failure, 750-ms p95, 1,500-ms p99, ≥200 requests, ≥5 aggregate response-RPS and Prometheus resource gates are unchanged. The 5-second value is an internal failure bound chosen to avoid the unsupported 1-second default; it is **not** a new performance SLA. No customer/merchant payment data, credentials, effective policy, or retained assessor database were modified.

**Operational verification still required:** merge after Java CI passes; execute a *fresh* manually dispatched isolated benchmark on the merged SHA, then inspect `steady-verdict.txt`, `paired-service-comparison.csv`, `breaker-samples.jsonl`, `resources.csv` and the two strict gate verdicts. If failures remain, investigate upstream communication/connection, actual exception categories, and CPU/queueing rather than disabling the breaker or weakening thresholds. Workstream 5 remains OPEN until measured acceptance succeeds.


## Operational attempt #45391522130 — timeout correction improved availability; p95 remains over gate (24 November 2026)

**Run:** [manual GitHub Actions benchmark #45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130), commit `f699f971595aa7b0603c07ada513531a332744ca`, disposable CI artifact `spec15-atm-preflight-45391522130` (ID `14918634043`). The workflow conclusion is **FAILURE**, not CI/benchmark acceptance PASS. This is the first measured run after the explicit **5s Resilience4j reactive TimeLimiter** correction.

| Workload | Requests | Failed | Aggregate responses/sec | p95 | p99 | Evidence / status |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| 5-user warmup | 135 | 0 | 4.73 | 620 ms | 720 ms | Successful bounded warmup |
| **10-user steady** | **1,151** | **0 (0%)** | **9.67** | **1,200 ms** | **1,500 ms** | **FAIL**: p95 exceeds unchanged <=750 ms threshold; other numerical gates passed |
| 20-user exploratory | 671 | **415 (61.85%)** | 15.24 | 2,700 ms | 3,500 ms | **FAILED diagnostic capacity step**: 503 responses; not part of steady SLA acceptance |

The paired CI-only assessment comparison reported **20/20 gateway and 20/20 direct service expected HTTP 200 results** during steady. All 19 periodic breaker state samples were **CLOSED** and the final gateway snapshot showed `state_closed=1`, `state_open=0`, failure rate **0%**, and gateway 200 counter **1,363**. This supports that the explicit TimeLimiter solved the previous **10-user gateway 503 availability** failure, but is **not** evidence that 10-user response-time goals were met. Samples cannot exclude very brief transitions between observations. The Actuator's last 100 retained events all classified **SUCCESS**.

Numeric resource artifact had 20 samples: fraud-service UP in all samples; process CPU peak about **86.2%**, JVM heap peak **205.1 MiB**, Hikari active connections max 1, pending max 0. This does not by itself identify the 10-user p95 latency bottleneck. Under exploratory 20-user load, 415 HTTP 503s returned, which requires separate diagnosis before making capacity claims.

**CI sequencing defect:** The old workflow launched 20-user exploratory load if `locust_steady_exit=0`, despite the finalized steady CSV reporting **p95 1,200ms >750ms**. The exploratory Locust then exited nonzero, ending the job *before* the explicit steady/resource acceptance step and leaving the main threshold verdict unrecorded. This is not a valid reason to represent the earlier steady as accepted.

**Focused workflow correction:** Evaluate the *exact existing* `spec15_evaluate.py` gate immediately after the 10-user Locust run, saving `steady-verdict.txt`. Execute optional 20-user exploration **only if** both Locust steady process exit and that strict gate succeed; otherwise record `exploratory-skipped.txt`. Preserve the mandatory downstream Prometheus resource check and repeat the same unchanged steady evaluator in its final gate. An exploratory-step failure is recorded separately instead of hiding the steady acceptance verdict. **No thresholds, circuit-breaker settings, gateway credentials, policy or retained assessor data are changed.** Workstream 5 remains **OPEN** until a subsequent full benchmark passes the original 750-ms p95 requirement, all other steady limits and the mandatory Prometheus gate.


## Focused diagnostic follow-up — gateway vs fraud latency and queueing (24 November 2026)

**Baseline requiring investigation:** manual [Spec 15 run #45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) after the 5-second TimeLimiter correction produced **1,151 responses with 0 HTTP errors at 10 users**, but p95 **1,200ms**, above the existing **750ms** gate. The breaker remained CLOSED in observed samples and paired ZA/NG synthetic requests were correct. The performance problem is **latency, not previously reproduced 10-user HTTP 503 availability**. Historical process CPU peaks (~86% in the preceding run) and service timers do **not alone** prove the delay originates in the gateway, fraud rules or host contention.

**New read-only latency attribution sampler:** `load-tests/spec15_latency_samples.py` runs every 5 seconds *only during the disposable CI 10-user stage*; it reads the existing Actuator Prometheus endpoints of gateway (`127.0.0.1:8080`) and fraud service (`127.0.0.1:18081`, exposed via the existing CI-only loopback overlay), without issuing additional assessment traffic. It records **fixed-name, numeric-only** `latency-samples.csv`: server HTTP 200 count and duration sum for the exact synthetic preflight URI **when exposed with that normalized URI label**; fraud service's instrumented ATM fraud evaluation count/duration sum; both processes' CPU-use fractions, cumulative CPU time if available, heap and live JVM threads; Hikari active and pending connections; Reactor Netty connection-pool active, idle and pending gauges when available; and the hosted runner's 1-minute load average/logical CPU count. None of the arbitrary Prometheus labels or raw request/response payloads are exported. Metric absence remains **blank**, not zero.

**Distribution and comparison:** where the service exposes histogram buckets for the accepted synthetic route or the ATM fraud-evaluation timer, the sampler records **approximate cumulative p50/p95 bucket upper bounds**, **not** exact request quantiles. `load-tests/spec15_latency_report.py` consumes the numeric samples, calculates **counter-delta average durations** for gateway HTTP server handling, fraud-service HTTP server handling and policy evaluation, and reports peak host/JVM/network/DB pool metrics. It also summarizes the **existing** bounded successful gateway-versus-direct paired fixture timings into p50/p95 and paired elapsed-time differences (`paired-service-comparison.csv`). These low-rate sequential probes are not identical simultaneous calls and **must not be mistaken for the full 10-user latency distribution** or proof of causality. If a histogram, URI label, pool gauge or counter is unavailable, the summary explicitly reports `NOT_MEASURED`.

**Evidence artifacts:** `latency-samples.csv` and `latency-attribution.json` are uploaded with the existing `steady_stats.csv`, `steady-verdict.txt`, `resources.csv`, `resource-verdict.txt`, `breaker-samples.jsonl` and bounded paired comparisons. The **Locust 10-user/120s CSV** is still authoritative for p95 <=750ms, p99 <=1500ms, <=1% failures, >=200 requests and >=5 aggregate responses/s. The mandatory Prometheus resource gate remains unchanged; the circuit breaker is **not disabled**, its 5-second TimeLimiter and 50%/10-call protection remain unchanged. This diagnostic branch does **not** tune performance or claim Workstream 5 acceptance. No workload against the retained assessor database is permitted.

**Next operator verification:** after focused contract CI passes and the PR merges, run the same manual isolated workflow on a fresh GitHub-hosted runner. Compare client Locust p95 with cumulative gateway/fraud timing and paired low-rate distribution, look for high gateway Netty pending connections versus Hikari pending or fraud timer growth, and correlate both JVM CPU peaks with host load. Avoid attributing the precise 1,200ms p95 to any layer unless matching timing and queue evidence support it.
