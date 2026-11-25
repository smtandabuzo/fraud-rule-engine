# Spec 15 — performance disposition and next experiment (25 November 2026)

**Verdict: FAIL / OPEN.** This decision does not relax existing targets, bypass circuit breakers, or claim capacity or ISO transaction TPS. It separates a reproducible synthetic fraud-preflight workload from full end-to-end ATM ISO processing.

## Current evidence

| GitHub run | Steady synthetic workload | HTTP outcomes | Client latency | Interpretation |
| --- | --- | --- | --- | --- |
| [#45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) | 10 users; 1,151 requests; 9.67 RPS | 0% failures | p95 1,200 ms; p99 1,500 ms | Failed p95; earlier SHA and incomplete downstream resource-verdict sequence |
| [#45403872519](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45403872519) | 10 users; 1,002 requests; 8.44 RPS | 0% failures | **p95 1,800 ms; p99 2,300 ms** | Both latency gates failed; resource-monitoring gate passed |

Thresholds remain **p95 <=750 ms; p99 <=1500 ms; >=5 RPS; <=1% failures; >=200 requests; passing resource gate**. Later run supersedes earlier measurements **as the latest completed diagnostic**, but neither run proves a production capacity limit.

Latest attribution (different cohorts; not additive per-request timing): authentication DB query mean 77.84 ms, BCrypt mean 211.97 ms, total authentication mean 289.89 ms, ATM preflight mean 434.56 ms, fraud-service HTTP mean 726.67 ms. Fraud-service CPU reached 0.97 in captured samples. The gap from service-side to gateway client-facing responses remains to be measured with aligned request correlation.

## Implemented corrections awaiting a fresh benchmark

- [PR #67](https://github.com/smtandabuzo/fraud-rule-engine/pull/67) **merged** at `3c46ab92`: synchronous ATM evaluation reuses a validated request-scoped rule-policy snapshot, avoiding redundant Redis reads.
- [PR #79](https://github.com/smtandabuzo/fraud-rule-engine/pull/79) **merged** at `a4ff06f8`: bounded HMAC-keyed, revocation-aware reuse of a previously BCrypt-verified credential/hash, with a fresh active-key DB check and current role/scope on every request. [Exact-head Java CI #45569381143](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45569381143) **PASSED**. Previous PR #73 was superseded and closed.

**Combined candidate revision:** `a4ff06f8c2d2ba04636745a93b4653e2013f87e7`. It has **not** yet been measured by the disposable Locust benchmark. The prior failing measurements remain the latest evidence, not a prediction about the optimized revision.


## Time-bounded decision sequence

1. **Completed implementation:** PR #67 and PR #79 are merged; exact-head Java CI passed. A green build is not a load-test PASS.
2. **One opt-in disposable baseline:** manually run `.github/workflows/spec15-atm-benchmark.yml` on the merged SHA; preserve Locust CSV, resource monitor, request metrics and gateway/fraud histograms. Never aim Locust at retained local DB.
3. **Attribution:** if still failing, capture correlated gateway and fraud-service request timing and CPU/GC/thread/queue/DB-pool data; determine whether bottleneck is CPU contention on a 2-vCPU runner, repeated auth, Redis/policy, gateway or fraud rule evaluation. Compare equal populations and hold scenario mix/concurrency constant.
4. **Decision:** if all unmodified gates pass, close Spec 15 for the **tested environment only**. If still failing after one measured fix/instrumentation cycle, leave **FAIL/OPEN** with exact remaining deltas and the planned resource-isolation or application remediation. Distinguish known bad results from unrun changes; do not increase timeouts just to manufacture a PASS.

No benchmark has yet been conducted on the merged implementation of PR #67 and PR #79. This is a current engineering disposition, not a new measured result.
