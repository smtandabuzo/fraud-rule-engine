# Recorded Spec 15 ATM preflight performance demonstration — historical evidence

**Prepared:** 24 November 2026. **Classification:** *historical measured evidence, NOT a current-main acceptance PASS*. No bank, issuer, live ATM, real card, cash dispensing or ISO transaction TPS was exercised. The workload is authenticated `POST /api/v2/atm/assessments`, using strictly synthetic **ZA APPROVED** and **NG BLOCKED** fraud fixtures, on a **fresh disposable GitHub Actions runner**.

**Reader path:** This is **Option 1 (no setup, no fork, no GitHub Actions write access)** of the [Assessor Quick Start](10-assessor-atm-locust-quickstart.md). The measured CSV results below have been preserved **verbatim in this repository**, so the core evidence remains available after GitHub's 14-day artifact retention expires. The richer HTML and diagnostic artifacts are linked to their original runs and are not claimed to be permanently archived.

**Current disposition:** the later [accepted Spec 15 benchmark](../../testing/spec15-performance-disposition-2026-11-25.md) supersedes this historical failure for the scoped 10-user gate. The original results below remain unchanged.

## Historical completed post-fix run — #45391522130

- **Original workflow:** [GitHub Actions run #45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) — **overall FAILURE**, correctly reflecting that the workload did not meet full criteria.
- **Commit actually measured:** `f699f971595aa7b0603c07ada513531a332744ca` (after PR #62's explicit five-second Resilience4j reactive TimeLimiter; **before** PRs #63 and #64 added stricter exploratory sequencing and latency attribution).
- **Environment:** fresh GitHub-hosted `ubuntu-24.04`, **2 logical CPUs**; Locust **2.47.0**, Python 3.12.16; only synthetic policy `ATM-V1`.
- **Original artifact:** `spec15-atm-preflight-45391522130`, GitHub artifact ID `14918634043`; configured **14-day retention**, expiration expected around 8 December 2026. This file was retrieved and inspected for this record on 24 November 2026.
- **Original retrieved artifact ZIP:** 950,598 bytes, SHA-256 `193c28e0bc6db9349644de2269b699c66f532339f6d82a7b26316cc6782a9ab9`. ZIP is **not committed to this repository**; only the three exact original Locust stage CSVs listed below have been committed.

### Version-controlled original result files — not regenerated numbers

| Original CSV extracted from artifact | Version-controlled copy | SHA-256 of original CSV (and copy) |
| --- | --- | --- |
| `smoke_stats.csv` | [5-user smoke](spec15-recorded-run-45391522130/smoke_stats.csv) | `51d5663d93d4c423f47c952b0f9b9a91fcba9f88abbadc82881751bbc952a323` |
| `steady_stats.csv` | [10-user steady baseline](spec15-recorded-run-45391522130/steady_stats.csv) | `e1e57e5a316cd8c53081a644b1d7a9fe842fc5961a09111a77e73b4ea86b923c` |
| `exploratory_stats.csv` | [20-user exploratory load](spec15-recorded-run-45391522130/exploratory_stats.csv) | `9442b1b625e4fd92ae16f98952dde4243f973b8b21620344a8217fa436cf4262` |

Each committed CSV's **Git blob SHA-1 was checked against the extracted original file**, including its CRLF line endings. The full original ZIP's SHA-256 is recorded for integrity checking while the workflow download remains available; do **not** infer the ZIP itself will survive GitHub artifact expiry.

### Actual measured results (Locust `Aggregated` CSV rows)

| Stage | Users / time | Requests | Failures | Aggregate responses/s | Client p95 | Client p99 | Status |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- |
| Warmup | 5 users / 30 sec | **135** | **0** (0%) | 4.73 | 620 ms | 720 ms | Successful warmup, **not** the 10-user acceptance gate |
| Steady baseline | **10 users / 120 sec** | **1,151** | **0** (0%) | **9.67** | **1,200 ms** | 1,500 ms | **FAIL**: p95 1,200 ms > 750 ms |
| Exploratory | 20 users / 45 sec | **671** | **415** (61.85%) | 15.24 | 2,700 ms | 3,500 ms | **FAIL** under increased concurrency; diagnostic, **not** steady-state acceptance |

The 10-user baseline's 0% error rate and 9.67 HTTP responses/s **demonstrate recovered gateway availability**, not compliance with the required client-facing latency limit. Total response rate includes failed responses and **is not ISO 8583 transaction TPS**.

### Original 10-user acceptance criteria — no relaxed limits

| Criterion | Requirement | Actual 10-user baseline | Verdict |
| --- | --- | --- | --- |
| At least 200 measured requests | ≥200 | 1,151 | **PASS** |
| Aggregate HTTP throughput | ≥5 responses/sec | 9.67 | **PASS** |
| Failed requests | ≤1% | 0% | **PASS** |
| Client p95 | **≤750 ms** | **1,200 ms** | **FAIL** |
| Client p99 | ≤1,500 ms | 1,500 ms | **PASS** |
| Mandatory Prometheus resource evidence | Healthy samples, CPU/heap and both fraud verdict increases | Previously inspected resource artifact: fraud-service UP in all **20** samples; CPU peak ~**86.2%**, heap peak ~**205.1 MiB**, max Hikari active **1**, pending **0** | Evidence collected; mandatory evaluator was **not executed in this historical job**, because the old workflow stopped after 20-user Locust failed. **Do not call this a verified resource-verdict PASS** |

**Important sequencing limitation:** At the time of this run the workflow entered 20-user exploration simply because the 10-user Locust process exited zero, even though **p95 failed**. The exploratory Locust then exited nonzero and prevented the separate final steady and resource-verdict step. **PR #63 corrected this logic afterward**, without changing thresholds. This record evaluates the original steady CSV explicitly; it does not pretend `steady-verdict.txt` or `resource-verdict.txt` existed for this run.

**Bounded diagnostic observations** from the original artifact: after the 10-user stage, the fraud-service circuit breaker was **CLOSED** with recorded failure rate **0%**; twenty paired gateway and twenty direct fraud-service requests yielded the expected synthetic 200/verdict contract. The event and resource files remain in GitHub's temporary original ZIP. The 20-user exploratory test returned unexpected HTTP 503 responses, indicating that increased-load behavior was **not** accepted.

## Earlier measured run — #45386141288 (before TimeLimiter fix)

- **Original workflow:** [GitHub Actions #45386141288](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45386141288), commit `46a9fc923ef110a1147a4a595732ecd7daf2a436`, **FAILURE**.
- **Original artifact name:** `spec15-atm-preflight-45386141288`, artifact ID `14916582365`. Retrieved ZIP 637,368 bytes; SHA-256 `30d6c7ee5a8413957dd70a593116f54d31965060352c9d805838b6490817ab68` (not committed; subject to original retention).
- **5-user warmup:** 135 requests, 0 failed, ~4.72 HTTP responses/s, p95 750 ms, p99 790 ms.
- **10-user steady:** **1,167** requests, **1,049** failed (**89.89%**), ~9.79 aggregate responses/s, p95 **1,000 ms**, p99 **1,100 ms**; dominant failure was unexpected HTTP 503. **FAIL**.
- **Strongly supported diagnosis:** direct fraud-service synthetic requests were successful, while gateway requests frequently returned 503 and Resilience4j breaker transitions were observed. A missing explicit gateway circuit-breaker TimeLimiter caused the implicit 1-second limit to be a strong explanation; initiating exceptions were not retained in the bounded event buffer. This run **predates** the explicit 5-second TimeLimiter fix.

**Comparison (actual before/after run observations):** the 10-user HTTP failure rate fell from **89.89%** in #45386141288 to **0%** in #45391522130 after the configuration correction. That is an important **availability improvement**, not a complete performance acceptance: the post-fix run still **failed p95**.

## How an assessor should use this evidence

**Review-only demonstration:** read the three version-controlled CSVs and this criterion table, then inspect the linked GitHub Actions run and original artifact **if still retained**. No Docker, fork, workload execution, credentials or repository write access is required.

**Independent reproduction:** use [Quick Start Option 2](10-assessor-atm-locust-quickstart.md#option-2--run-the-dedicated-benchmark-on-the-original-repository-requires-actions-write-permission) if permitted to launch Actions on the original repository, or [Option 3](10-assessor-atm-locust-quickstart.md#option-3--fork-and-run-independently-no-write-access-to-this-repository) in a fork. Record the new run's actual SHA and results. Performance comparisons across different GitHub runner sizes/software builds are diagnostic, **not identical controlled capacity experiments**.

**Current acceptance boundary:** Code subsequently added [automatic steady-state-gated exploration (PR #63)](https://github.com/smtandabuzo/fraud-rule-engine/pull/63) and [latency attribution instrumentation (PR #64)](https://github.com/smtandabuzo/fraud-rule-engine/pull/64). The historical #45391522130 run **cannot verify those later changes**. A future successfully completed 10-user benchmark on the reviewed submission SHA, with `steady-verdict.txt = PASS` and `resource-verdict.txt = PASS`, is still required to close Workstream 5. Neither an unexecuted replay nor a passed contract CI substitutes for that result.
