# Spec 15 — measured performance disposition (25 November 2026)

**Verdict: PASS for the specified 10-user synthetic ATM-V2 HTTP preflight benchmark on disposable GitHub CI; production capacity and full ISO transaction performance are NOT certified.** No targets were relaxed. The test exercises `POST /api/v2/atm/assessments`, not cash dispense, issuer authorization, settlement, or the full ISO 8583 path.

## Accepted run — primary source of truth

- [GitHub Actions #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) — workflow **SUCCESS**, accepted benchmark step **SUCCESS**, original artifact `spec15-atm-preflight-45571686649` (artifact ID `15003032196`, temporary retention), tested SHA `33727d2d63b3ac1e87e48634f20d6990a74f876c`. This revision includes the merged Redis snapshot [PR #67](https://github.com/smtandabuzo/fraud-rule-engine/pull/67) and authentication [PR #79](https://github.com/smtandabuzo/fraud-rule-engine/pull/79) optimizations.
- **Environment:** isolated ubuntu-24.04 GitHub-hosted runner, 2 logical CPUs, Locust 2.47.0, Python 3.12.16, fresh disposable application/DB/Redis/Prometheus project; synthetic ATM-V1 ZA approved/NG blocked mix.
- **10-user steady stage (120 seconds):** 1,180 requests (943 ZA, 237 NG), 0 failures; **9.912 RPS**, **p95 110 ms**, **p99 130 ms**, median 49 ms, mean 54.84 ms. Required gate: >=200, >=5 RPS, <=1% failures, p95 <=750 ms, p99 <=1500 ms.
- **Mandatory resource verdict:** PASS; 21 samples, 20 UP samples, peak CPU fraction 0.113 and heap 265.7 MiB; approved/blocked counters increased by 1691/464 respectively (includes periods outside the steady stage).
- **Additional diagnostic stages:** warmup 5 users/137 requests/0 failures/4.72 RPS/p95 110 ms/p99 120 ms; exploratory 20 users/870 requests/0 failures/19.74 RPS/p95 89 ms/p99 96 ms. These are **not separate production-scale acceptance gates**.
- **Gateway circuit breaker after steady:** CLOSED, 0% reported failures. Server-side sampled mean DB auth 9.85 ms, BCrypt verify 0.05 ms, total auth 9.91 ms, fraud preflight 8.86 ms, fraud HTTP 22.17 ms; distinct metrics cohorts must not be added/subtracted as a causal decomposition.
- **Observability limit:** gateway HTTP histogram, Netty active/pending metrics were `NOT_MEASURED`. Paired gateway-vs-direct low-rate probes were sequential, not full-load trace correlations. These omissions do not override the explicit predefined passing client/monitoring gate, but limit detailed attribution.

### Original artifact provenance and retained evidence

Downloaded inspected artifact ZIP on 25 November 2026: 953,100 bytes, SHA-256 `22d717c1903ab896318e1b2942fc9fdaa47d5f2d92cd0c30c30d83b73077419a`. Original `steady_stats.csv` SHA-256 `0f0573a672b9818bbd972a02400ca5197e96f2052b7b21b4571d0fcf817b793c`; original `exploratory_stats.csv` SHA-256 `526f6ff272990377eaa0e9e310f73bc96626a3f81d1abd11c22ece2b377211e9`. The [retained steady CSV](evidence/spec15-run-45571686649/steady_stats.csv), [20-user CSV](evidence/spec15-run-45571686649/exploratory_stats.csv), [verdict](evidence/spec15-run-45571686649/steady-verdict.txt), [resource verdict](evidence/spec15-run-45571686649/resource-verdict.txt), and [environment summary](evidence/spec15-run-45571686649/environment.txt) are committed as **textual copies normalized to LF line endings**; their SHA-256 checksums need not equal the original CRLF files in the ZIP. The original ZIP (HTML/JSON/more extensive resource evidence) is **not committed** and remains subject to GitHub artifact retention.

## Historical failing evidence (superseded for the measured synthetic CI acceptance)


| GitHub run | Steady synthetic workload | HTTP outcomes | Client latency | Interpretation |
| --- | --- | --- | --- | --- |
| [#45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) | 10 users; 1,151 requests; 9.67 RPS | 0% failures | p95 1,200 ms; p99 1,500 ms | Failed p95; earlier SHA and incomplete downstream resource-verdict sequence |
| [#45403872519](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45403872519) | 10 users; 1,002 requests; 8.44 RPS | 0% failures | **p95 1,800 ms; p99 2,300 ms** | Both latency gates failed; resource-monitoring gate passed |

Thresholds remain **p95 <=750 ms; p99 <=1500 ms; >=5 RPS; <=1% failures; >=200 requests; passing resource gate**. Runs #45391522130 and #45403872519 remain preserved as **historical failures prior to the merged optimizations**. Run #45571686649 supersedes them for the scoped 10-user acceptance verdict. None proves general production capacity.

Historical pre-optimization attribution (different cohorts; not additive per-request timing): authentication DB query mean 77.84 ms, BCrypt mean 211.97 ms, total authentication mean 289.89 ms, ATM preflight mean 434.56 ms, fraud-service HTTP mean 726.67 ms. Fraud-service CPU reached 0.97 in captured samples. Aligned per-request correlation remains outstanding; these historical means are not measurements from the accepted run.

## Implemented corrections measured in the accepted benchmark

- [PR #67](https://github.com/smtandabuzo/fraud-rule-engine/pull/67) **merged** at `3c46ab92`: synchronous ATM evaluation reuses a validated request-scoped rule-policy snapshot, avoiding redundant Redis reads.
- [PR #79](https://github.com/smtandabuzo/fraud-rule-engine/pull/79) **merged** at `a4ff06f8`: bounded HMAC-keyed, revocation-aware reuse of a previously BCrypt-verified credential/hash, with a fresh active-key DB check and current role/scope on every request. [Exact-head Java CI #45569381143](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45569381143) **PASSED**. Previous PR #73 was superseded and closed.

**Combined candidate revision:** `a4ff06f8c2d2ba04636745a93b4653e2013f87e7`. It **was measured** by the disposable Locust benchmark at the later documentation-only SHA `33727d2d` and met the defined gates. The prior failed runs remain historical evidence.


## Follow-up beyond the accepted gate

The predefined synthetic 10-user preflight acceptance is **CLOSED / PASS**. Remaining independent work includes stronger aligned end-to-end tracing, realistic scaling and resource isolation, full ISO/payment latency, and actual deployed AWS infrastructure testing. Do not rerun the same benchmark solely to manufacture another PASS or conflate it with production ATM TPS.
