# Spec 13 — ATM Prometheus/Grafana instrumentation audit and focused acceptance

**Workstream:** 3 of 7. **Status:** PR #46 implementation **MERGED / JAVA CI PASSED**; operational live-scrape and Grafana verification **PENDING CI**. Date: 23 November 2026.

## Existing instrumentation — audit of `main`

| Capability | Evidence | Disposition |
| --- | --- | --- |
| Prometheus | `docker/prometheus/prometheus.yml` scrapes `fraud-service:8080/actuator/prometheus` every 15 s; Compose provisions Prometheus. | Implemented; live scrape not verified in this review. |
| Grafana | Compose provisions Grafana 11.2 and Prometheus datasource, 12-panel dashboard and two existing alert rules. | Implemented/configured; provisioning and alert firing not verified live. |
| HTTP/JVM/Hikari/Kafka/Redis panels | Existing `docker/grafana/dashboards/fraud-engine.json`; some depend on meters that may not appear with no activity. | Configured, not individually proven against live series. |
| Core (non-ATM) fraud metrics | `FraudMetrics` records decisions and score distribution; earlier Spec 05 metrics tests exercise outbox signals. | Code/tests present. NOT evidence of ATM preflight outcomes. |
| HTTP p50/p95/p99 | Existing Grafana query uses `http_server_requests_seconds_bucket`; Spring histogram was not explicitly configured. | Fixed: enable the HTTP server request percentile histogram. |
| ATM fraud preflight decisions and duration | `AtmRuleAssessmentController` previously logged verdict and correlation but did not record dedicated Micrometer measurements. | Merged in PR #46; bounded verdict counter and histogram timer. Java CI passed. |
| Final synthetic ISO `0210`/reversal/issuer outcome rate | Local-only `SyntheticAtmPaymentLoopbackListener` resides in payment integration code, not scraped by the fraud-service Prometheus job. | **Not implemented.** Do NOT equate ATM preflight APPROVED with ISO 00 or BLOCKED with every 05. Payment-layer metrics require independently scoped instrumentation/exporter. |
| Full request end-to-end ISO latency / external service health | No confirmed Prometheus scrape source across the loopback payment path. | Deferred to payment-path monitoring/performance workstream. |

## Focused implementation

1. Add `atm.fraud.preflight` Micrometer counter with fixed `verdict` tag: `APPROVED`, `BLOCKED`, `UNAVAILABLE`, `INVALID`, or `ERROR`. Increment once per authenticated controller invocation; inbound authentication and MVC validation failures are monitored by `http.server.requests` instead.
2. Add `atm.fraud.preflight.duration` histogram timer with **no transaction-identifying labels**. This is controller preflight duration, not ISO end-to-end latency.
3. Enable `management.metrics.distribution.percentiles-histogram.http.server.requests=true` to support existing HTTP p50/p95/p99 Grafana queries.
4. Append Grafana verdict-rate and preflight latency panels using `atm_fraud_preflight_total` and `atm_fraud_preflight_duration_seconds_bucket`. Preserve existing panels, alerts and Compose stack.

## Acceptance tests and evidence register

| ID | Gate | Current evidence |
| --- | --- | --- |
| MON-001 | Authenticated ATM preflight BLOCKED records one `verdict=BLOCKED` counter and a timer observation | `AtmRuleAssessmentControllerTest.atmPreflightRecordsBoundedVerdictMetricsWithoutIdentifiers`; **CI PASSED (PR #46, run 45214463148)** |
| MON-002 | Metrics expose no account, customer, terminal, RRN, payment UUID or correlation-ID tags | Same test inspects all generated ATM preflight meter tags; **CI PENDING** |
| MON-003 | Policy `IllegalArgumentException` maintains safe HTTP 400 and records `verdict=INVALID` | `AtmRuleAssessmentControllerTest.policyExceptionIsCountedAsInvalidWithoutChangingHttpContract`; **CI PENDING** |
| MON-004 | Existing HTTP latency panel has histogram buckets | Application config and dashboard checked statically; **live Prometheus series verification PENDING** (automated isolated test added in monitoring-acceptance PR) |
| MON-005 | Grafana new panels are valid JSON, use existing Prometheus datasource and only bounded aggregations | Static JSON inspection; **live Grafana query verification PENDING** (automated isolated test added in monitoring-acceptance PR) |
| MON-006 | Fresh synthetic ATM transactions produce visible counter/time-series changes | **PENDING** isolated CI operational run with new approved and blocked ISO transactions |
| MON-007 | Final ISO outcome instrumentation distinct from fraud-preflight verdicts | **GAP RECORDED**, not claimed complete |

## Manual disposable-environment verification (read-only metrics)

Start the existing monitoring stack using its documented Compose setup; do not reset/clear the retained assessor DB. After generating a fresh synthetic transaction through the established demo scripts, query the Prometheus expression browser:

- `atm_fraud_preflight_total{job="fraud-service"}`
- `atm_fraud_preflight_duration_seconds_count{job="fraud-service"}`
- `atm_fraud_preflight_duration_seconds_bucket{job="fraud-service"}`
- `http_server_requests_seconds_bucket{job="fraud-service"}`
- `up{job="fraud-service"}`

Then open Grafana's Fraud Engine dashboard and confirm the two new panels change with traffic. Do not publish raw payment payloads, trace identifiers, log secrets or session tokens as evidence. Check that time-series labels are low-cardinality. Verify outputs before marking MON-004–006 PASS.

## Scope and limitations

Synthetic ATM fraud preflight is NOT issuer authorization, settlement, hardware dispense or end-to-end ISO response. Existing Grafana core fraud and risk-score panels are not substitutes for ATM-specific evidence. Existing Kafka consumer lag, Redis circuit-breaker and risk-score metric names should be reconciled against actual scrape output before asserting operational validity. Alert thresholds are demonstration defaults, not production-tuned SLOs. No new Kafka, database migrations, payment outcomes or architecture introduced.

**Closure rule:** CI success validates focused controller tests; Workstream 3 cannot be marked fully operator-accepted until MON-004–006 are verified in a live isolated runtime. Keep separate CI acceptance and operator acceptance labels.

## Operational CI acceptance — independent disposable runtime

This separate, deliberately narrow acceptance test is implemented in
[`scripts/spec13-monitoring-acceptance.py`](../../scripts/spec13-monitoring-acceptance.py)
and [`.github/workflows/spec13-operational-monitoring.yml`](../../.github/workflows/spec13-operational-monitoring.yml).
It provisions a **fresh GitHub-hosted Docker runner**, separate payment-demo PostgreSQL, unchanged
synthetic ATM loopback, real fraud-service, Prometheus and Grafana. It does **not**
connect to or reset the operator's retained database.

1. **MON-004:** Poll real Prometheus `up{job="fraud-service"} == 1`; verify `http_server_requests_seconds_bucket` exists after traffic.
2. **MON-006:** Record the initial APPROVED/BLOCKED preflight counter values; send two distinct fresh synthetic ISO requests yielding `0210/00` and `0210/05`; verify both corresponding `atm_fraud_preflight_total` series increased, and the timer histogram exported observations. ISO codes are checked separately from fraud preflight verdicts.
3. **MON-002:** Inspect all ATM preflight series labels and reject unknown/high-cardinality keys and synthetic identifier leaks.
4. **MON-005:** Query the actual Grafana dashboard by UID; verify both panels and expressions; query Prometheus through Grafana's provisioned datasource proxy and verify live nonzero series (rather than assuming JSON provisioning means the panel works).
5. **MON-001/003:** Preserve passed focused Java tests from PR #46.

**Evidence status:** A CI workflow definition is not evidence of execution. Mark MON-002/004/005/006 operational-PASS **only** after this workflow completes successfully on the exact PR head and its job logs are inspected. The CI run is an isolated automated demonstration, not a manual browser inspection or production-availability certification. MON-007 remains a documented payment-layer instrumentation gap.

**Existing PR #46 Java evidence:** [GitHub Actions #45214463148](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45214463148) Build, Test & Coverage SUCCESS. [PR #46](https://github.com/smtandabuzo/fraud-rule-engine/pull/46) merged as `eb0b23fe558d488d758908e8dfc7180f9711a84b`.
