# Spec 15 — performance disposition and next experiment (25 November 2026)

**Verdict: FAIL / OPEN.** This decision does not relax existing targets, bypass circuit breakers, or claim capacity or ISO transaction TPS. It separates a reproducible synthetic fraud-preflight workload from full end-to-end ATM ISO processing.

## Current evidence

| GitHub run | Steady synthetic workload | HTTP outcomes | Client latency | Interpretation |
| --- | --- | --- | --- | --- |
| [#45391522130](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45391522130) | 10 users; 1,151 requests; 9.67 RPS | 0% failures | p95 1,200 ms; p99 1,500 ms | Failed p95; earlier SHA and incomplete downstream resource-verdict sequence |
| [#45403872519](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45403872519) | 10 users; 1,002 requests; 8.44 RPS | 0% failures | **p95 1,800 ms; p99 2,300 ms** | Both latency gates failed; resource-monitoring gate passed |

Thresholds remain **p95 <=750 ms; p99 <=1500 ms; >=5 RPS; <=1% failures; >=200 requests; passing resource gate**. Later run supersedes earlier measurements **as the latest completed diagnostic**, but neither run proves a production capacity limit.

Latest attribution (different cohorts; not additive per-request timing): authentication DB query mean 77.84 ms, BCrypt mean 211.97 ms, total authentication mean 289.89 ms, ATM preflight mean 434.56 ms, fraud-service HTTP mean 726.67 ms. Fraud-service CPU reached 0.97 in captured samples. The gap from service-side to gateway client-facing responses remains to be measured with aligned request correlation.

## Candidate corrections not yet incorporated into the baseline

- [PR #67](https://github.com/smtandabuzo/fraud-rule-engine/pull/67): request-scoped immutable ATM policy snapshot reduces repeated Redis configuration reads; **open**, not benchmark-verified.
- [PR #73](https://github.com/smtandabuzo/fraud-rule-engine/pull/73): revocation-aware verified-BCrypt fast path while checking authoritative active key rows every request; **open**, CI [#45420777368](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45420777368) passed at its tested commit; not benchmark-verified.

These changes target distinct parts of latency but may conflict with a changed `main`; inspect diffs and rebase/retest before merge. Preserve tests for key revocation, rotation and authorization scope, snapshot cleanup and maker–checker policy changes.

## Time-bounded decision sequence

1. **PR review:** examine PR #67 and #73 against current `main`, confirm no stale security/policy behavior; run focused unit/integration and fresh CI. Do not infer acceptance from a green compile/build alone.
2. **Controlled integration:** merge verified optimizations sequentially, recording each SHA, or put both on one isolated benchmark candidate branch if PR dependencies demand it. Ensure exact application SHA is captured.
3. **One opt-in disposable baseline:** manually run `.github/workflows/spec15-atm-benchmark.yml` on the merged SHA; preserve Locust CSV, resource monitor, request metrics and gateway/fraud histograms. Never aim Locust at retained local DB.
4. **Attribution:** if still failing, capture correlated gateway and fraud-service request timing and CPU/GC/thread/queue/DB-pool data; determine whether bottleneck is CPU contention on a 2-vCPU runner, repeated auth, Redis/policy, gateway or fraud rule evaluation. Compare equal populations and hold scenario mix/concurrency constant.
5. **Decision:** if all unmodified gates pass, close Spec 15 for the **tested environment only**. If still failing after one measured fix/instrumentation cycle, leave **FAIL/OPEN** with exact remaining deltas and the planned resource-isolation or application remediation. Distinguish known bad results from unrun changes; do not increase timeouts just to manufacture a PASS.

No benchmark has yet been conducted on a merged implementation of PR #67/#73. This is a current engineering disposition, not a new measured result.
