# Spec 13 — ATM Prometheus/Grafana instrumentation audit and focused acceptance

**Workstream:** 3 of 7. **Status:** PR #46 implementation **MERGED / JAVA CI PASSED**; independent disposable runtime operational verification **PASSED** on PR #47 test-code head `e13e8b6f905a06649caed2bed0ef756b036cf6b3`. Operator-local Prometheus and Grafana acceptance **OBSERVED PASS (24 November 2026)**; operator-reported tested checkout SHA `d3a54fcc19bb1f140a31ef3b9e7dc21f3633e355`.

## Existing instrumentation — audit of `main`

| Capability | Evidence | Disposition |
| --- | --- | --- |
| Prometheus | `docker/prometheus/prometheus.yml` scrapes `fraud-service:8080/actuator/prometheus` every 15 s; Compose provisions Prometheus. | **Operational CI PASS:** live Prometheus `up=1` observed in isolated run #45224806747. |
| Grafana | Compose provisions Grafana 11.2 and Prometheus datasource, 12-panel dashboard and two existing alert rules. | **Operational CI PASS:** real Grafana dashboard and Prometheus proxy queried in run #45224806747; alert firing not verified. |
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
| MON-002 | Metrics expose no account, customer, terminal, RRN, payment UUID or correlation-ID tags | Same test inspects all generated ATM preflight meter tags; **CI PASSED (PR #46, run 45214463148); live label inspection PASSED (PR #47, run 45224806747)** |
| MON-003 | Policy `IllegalArgumentException` maintains safe HTTP 400 and records `verdict=INVALID` | `AtmRuleAssessmentControllerTest.policyExceptionIsCountedAsInvalidWithoutChangingHttpContract`; **CI PASSED (PR #46, run 45214463148); local invalid-policy negative-path not repeated** |
| MON-004 | Existing HTTP latency panel has histogram buckets | Application config and dashboard checked statically; **PASSED (PR #47, run 45224806747): `up=1` and HTTP histogram series exported** |
| MON-005 | Grafana new panels are valid JSON, use existing Prometheus datasource and only bounded aggregations | Static JSON inspection; **PASSED (PR #47, run 45224806747): both panel PromQL expressions yielded nonzero/finite live series through Grafana datasource** |
| MON-006 | Fresh synthetic ATM transactions produce visible counter/time-series changes | **PASSED (PR #47, run 45224806747): distinct synthetic ISO responses `00` and `05`, both corresponding fraud-preflight counters increased from baseline 0, latency histogram observed** |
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

**Evidence status: ISOLATED OPERATIONAL CI PASSED.** [Spec 13 run #45224806747](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45224806747) on code head `e13e8b6f905a06649caed2bed0ef756b036cf6b3` completed SUCCESS, and the actual job logs were inspected. The workflow showed `PASS MON-004 Prometheus scraping fraud-service`, baseline `APPROVED=0` / `BLOCKED=0`, fresh synthetic `0210/00` and `0210/05` responses, `PASS MON-006` for both counter increments and histogram, `PASS MON-004 HTTP histogram exported`, `PASS MON-002 only bounded metric label keys and values`, and `PASS MON-005` for nonzero verdict-rate and finite positive p95 latency results through Grafana. The only subsequent PR-head change is this documentation evidence reconciliation; no application, monitoring workflow or verifier logic was changed after the passing run.

**Disposition:** Spec 13 CI and isolated operational verification **ACCEPTED**; MON-007 payment-layer ISO outcome monitoring gap intentionally deferred. The original 23 November CI run did not include manual browser inspection; 24 November operator screenshots subsequently show Grafana and Prometheus visually. No production-availability certification was performed. These CI checks do not establish alert firing, the correctness of unrelated legacy Grafana panels, or final payment authorization response metrics.

**Existing PR #46 Java evidence:** [GitHub Actions #45214463148](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45214463148) Build, Test & Coverage SUCCESS. [PR #46](https://github.com/smtandabuzo/fraud-rule-engine/pull/46) merged as `eb0b23fe558d488d758908e8dfc7180f9711a84b`.


## Operator-local reconciliation — 24 November 2026 (non-destructive)

**Source:** user-supplied local terminal outputs and browser screenshots from an existing Ubuntu/Docker lab, **not** independently executed by CI or directly inspected on the host. Operator subsequently supplied `git rev-parse HEAD` = `d3a54fcc19bb1f140a31ef3b9e7dc21f3633e355` for the local checkout on 24 November 2026. This identifies the source checkout, not a cryptographic attestation of the already-running container image revision. Screenshots remain in operator/chat custody; **not committed to the public repository**.

| Gate | Actual observation | Status |
| --- | --- | --- |
| MON-001 | `bash scripts/local-atm.sh verify` returned HTTP 200; Prometheus exposition reported `atm_fraud_preflight_total{verdict="APPROVED"} 1.0` and `atm_fraud_preflight_duration_seconds_count 1`, duration sum `0.184891185` seconds. | **OPERATOR-VERIFIED PASS** |
| MON-002 | Actual exported preflight series showed fixed `application`, `verdict`, histogram `le`; Prometheus query added `job` and `instance`. No RRN, payment ID, account, customer or correlation label appeared in supplied excerpts. Isolated full label-key check also passed CI #45224806747. | **OPERATOR-OBSERVED PASS for inspected series; CI full check PASS** |
| MON-004 | Prometheus API query `up{job="fraud-service"}` returned `1`; HTTP histogram `http_server_requests_seconds_bucket` was exported with nonzero buckets. | **OPERATOR-VERIFIED PASS** |
| MON-005 | Actual Grafana browser screenshots `Screenshot from 2026-11-24 09-13-34.png` and `Screenshot from 2026-11-24 09-13-44.png` showed ATM verdict-rate APPROVED/BLOCKED series and finite latency p50/p95/p99 series. Dashboard connected to real live metrics. | **OPERATOR-BROWSER PASS** |
| MON-006 | Prior counter snapshot APPROVED `5`, BLOCKED `1`; after restoring payment-demo DB and executing fresh `SYNMON000001` (`0210/00`, persisted APPROVED/issuer `00`) and `SYNMON000002` (`0210/05`, persisted DECLINED/issuer NULL), counters APPROVED `10`, BLOCKED `3`; timer observation count `13`. Deltas `+5` and `+2` include script verification preflights, not seven ISO transactions. | **OPERATOR-VERIFIED PASS** |
| MON-005/006 visual Prometheus | Screenshot `Screenshot from 2026-11-24 09-52-08.png` shows Prometheus **Graph** expression `sum by (verdict) (increase(atm_fraud_preflight_total{job="fraud-service"}[15m]))` with distinct APPROVED and BLOCKED increased series. | **OPERATOR-BROWSER PASS** |
| MON-007 | Fraud-preflight metrics remain independent of issuer/final ISO response metrics; no final ISO exporter claimed. | **KNOWN LIMITATION** |

**Recovered dependency issue:** initial two ISO attempts on 24 November failed before listener readiness: separate `payment-demo-db` at `127.0.0.1:5434` was stopped, and Compose lacked exported `SYNTHETIC_PAYMENT_DB_PASSWORD`. After loading existing restricted credentials and restarting the retained payment-demo database **without volume deletion**, container was healthy and both fresh ISO examples returned `BUILD SUCCESS`. This is a useful assessor-startup prerequisite, not an application fix or proof of bank transaction settlement.

**Other observed monitoring caveats:** some legacy panels (Kafka Consumer Lag and HTTP Error Rate) displayed No data for the ATM test window; the existing `JVM Threads (Virtual Thread Pool)` label should not be treated as confirmed virtual-thread instrumentation. Alert firing and production tuning remain unchecked. The authenticated fraud-service scrape is distinct from exposing real payment identifiers. The manual visual acceptance is for the two **ATM preflight panels only**, not every preexisting dashboard panel.

**Evidence handoff:** use the [single assessor reproduction path](../submission/2026-11-20/05-assessor-demonstration.md#e-one-path-assessor-reproduction--atm-audit-prometheus-and-grafana-24-november-2026). Preserve actual test images privately and identify the operator-reported source SHA before publication; do not advertise screenshots as committed assets. Full documentation rationalization is deferred until seven workstreams close.


## 27 November — payment instrumentation follow-up

OA-01A and OA-01B now provide verified process-local payment metrics. Earlier MON-007 absence statements are historical: instrumentation exists, but the payment JVM is not a Prometheus target. MON-007 exported final ISO outcome monitoring remains incomplete. See [operational runbook](../testing/operational-runbook.md). No change to the original Spec 13 live acceptance boundary.
