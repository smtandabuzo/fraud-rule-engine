# LOC-VIS-04 — Assessor performance evidence (publication-staged)

> **Evidence type:** Developer-reviewed, curated *historical* assessment evidence. Native Locust HTML and diagnostics are restricted. **The six approved screenshot crops and newly assembled offline gallery are currently held in a private candidate package, not in this GitHub branch; do not invent preview links or imply distribution is approved.** Their source package was expressly approved by the sole developer under LOC-VIS-03. The newly assembled assessor page still requires LOC-VIS-05 release/recipient checks.

## Read first — the measured result

[Spec 15 accepted historical benchmark, GitHub Actions #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), 25 November 2026, tested checkout `33727d2d63b3ac1e87e48634f20d6990a74f876c`.

| 10-user steady stage (120 s) | Measured | Requirement | Disposition |
| --- | ---: | ---: | --- |
| HTTP assessments | 1,180 | >=200 | PASS |
| Failure rate | 0% (0 failures) | <=1% | PASS |
| Completed requests/second | 9.912 | >=5 | PASS |
| Client-observed p95 | 110 ms | <=750 ms | PASS |
| Client-observed p99 | 130 ms | <=1500 ms | PASS |
| Mandatory resource evidence | PASS | PASS | PASS |

The workload calls authenticated gateway `POST /api/v2/atm/assessments`, with synthetic ZA APPROVED / NG BLOCKED policy scenarios (943 and 237 requests respectively in the 10-user stage). **It does not benchmark full ISO-8583 transactions, issuer authorization, dispensing, payment settlement or production capacity.** Client-observed Locust percentiles must not be conflated with server-side Prometheus durations. The original threshold gates were defined before measurement and were not relaxed.

## Genuine original-report previews — private release candidate

The developer-approved LOC-VIS-03 source consists of six authentic pixel crops from the preserved accepted original Locust HTML. **[Download the genuine six-image Locust evidence gallery ZIP](evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip)** (SHA-256 `3086e55988250118535c9c5bdf8fb6d863639701ab7083ba9508744632166746`), extract it, and open its clickable offline `index.html`. Each original image is also linked below:

| Preview | Evidence represented | Interpretation |
| --- | --- | --- |
| [Steady-state statistics](evidence/locust-spec15/steady-statistics-original-crop.png) | Real 10-user statistics and percentile tables | Core acceptance |
| [Throughput](evidence/locust-spec15/steady-throughput-original-crop.png) | Original request and failure rate timeline | Requests/s, not ISO TPS |
| [Response times](evidence/locust-spec15/steady-latency-original-crop.png) | Original p50/p95 response-time timeline | Instantaneous time series, not whole-stage percentile |
| [Active users](evidence/locust-spec15/steady-users-original-crop.png) | Original virtual-user timeline | 10 concurrent users |
| [Warmup summary](evidence/locust-spec15/smoke-summary-original-crop.png) | Original five-user warmup table | Diagnostic only; **HTML 140 requests versus CSV 137**; difference unresolved |
| [Exploratory summary](evidence/locust-spec15/exploratory-summary-original-crop.png) | Original 20-user table | 870 requests, no failures; exploratory, not a certified load ceiling |

The authentic six-image gallery is now published as **curated screenshots only** in the repository; the root README renders clickable 640px images. The original uncurated HTML and diagnostic ZIP remain private. Independent recipient access verification is outstanding; do not claim it passed.

## Provenance and measured engineering improvements

- Original CI artifact: `spec15-atm-preflight-45571686649`, artifact ID `15003032196`, original ZIP SHA-256 `22d717c1903ab896318e1b2942fc9fdaa47d5f2d92cd0c30c30d83b73077419a`. A byte-identical original source was recovered and preserved privately under the owner's ChatGPT Library; no unreviewed native HTML is committed.
- [Version-controlled source CSVs, resource verdict and environment](evidence/spec15-run-45571686649/) and [full accepted performance analysis](spec15-performance-disposition-2026-11-25.md) establish the recorded measurements. Original CSV normalization may change their bytes without changing metrics.
- Prior failures remain historical and transparent: run #45391522130 had 10-user p95 1,200 ms and 0% failures; run #45403872519 had p95 1,800 ms. Improvements were measured after [Redis snapshot PR #67](https://github.com/smtandabuzo/fraud-rule-engine/pull/67) and [authentication PR #79](https://github.com/smtandabuzo/fraud-rule-engine/pull/79); different test revisions and system conditions mean no precise causal speedup attribution is asserted.
- Observability: approved resource verdict PASS (21 samples, 20 UP; CPU peak fraction 0.113; JVM heap peak 265.7 MiB). Operational samples span more than just the steady 10-user stage.

## Independent assessment and reproduction

An assessor may inspect the original [GitHub run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), versioned results and [Assessor Locust quick start](../submission/2026-11-20/10-assessor-atm-locust-quickstart.md) without running the workload. The manual [isolated benchmark workflow](../../.github/workflows/spec15-atm-benchmark.yml) can reproduce a **new** result on a disposable GitHub runner with authorization, but its numerical results may differ by runner and checkout SHA. Never run against retained operator databases or real banking environments.

## Assessment evidence release gate

The original six-image source package has **developer review APPROVED (29 Nov 2026)** for assessment evidence. A new image-only HTML gallery ZIP has been built, its integrity verified, and its images/links committed for browser viewing. No independent third-party security review is claimed. **LOC-VIS-05 recipient-verification remains OPEN:** an independent recipient must confirm download, offline viewing and SHA-256. Native reports stay restricted. Do not claim external access was tested until actually verified.
