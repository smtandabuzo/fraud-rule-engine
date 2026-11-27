# Operational monitoring and diagnostics

## Runtime boundaries

Follow [startup](../../README.md#getting-started) and [deployment safety](../DEPLOYMENT.md). Preserve existing volumes and credentials. Use fresh synthetic RRNs only. Do not expose secrets or raw payment data.

```mermaid
flowchart LR
  F[Fraud service Actuator] --> P[Prometheus]
  P --> G[Grafana]
  J[Host payment JVM] --> M[Process-local Micrometer]
  J --> D[(Payment PostgreSQL)]
  F --> T[Available tracing and logs]
```

## Live fraud monitoring

Start the documented monitoring services after provisioning the core stack:

```sh
docker compose -f docker-compose.yml up -d prometheus grafana jaeger
docker compose -f docker-compose.yml ps
curl -fsS --get http://localhost:9090/api/v1/query --data-urlencode 'query=up{job="fraud-service"}'
```

Expect the fraud target value 1 after a scrape. Open Prometheus at localhost:9090 and Grafana at localhost:3000. Use the provisioned datasource and Fraud Engine dashboard. Compare before/after fresh synthetic transactions using [Journey B](../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react).

| PromQL | Interpretation |
| --- | --- |
| `sum by (verdict) (increase(atm_fraud_preflight_total{job="fraud-service"}[15m]))` | Preflight invocations by verdict, including verification calls |
| `histogram_quantile(0.95, sum by (le) (rate(atm_fraud_preflight_duration_seconds_bucket{job="fraud-service"}[5m])))` | Controller preflight p95, not ISO latency |
| `http_server_requests_seconds_bucket{job="fraud-service"}` | HTTP histogram series, not end-to-end payment timing |

No data is not zero. Check target health, traffic, query window and container status before interpreting a gap. Alert firing and unrelated legacy panels are not fully verified. [Spec 13 evidence](../specs/13-atm-prometheus-grafana-acceptance.md).

## Payment instrumentation

| Meter | Meaning |
| --- | --- |
| payment.iso.requests / responses / processing | Decoded requests, successful local writes, processing timer |
| payment.failures / timeouts | Classified failures, socket timeouts |
| payment.authority.operations / duration | Transport observations and latency |
| payment.reconciliation | Repeated reconciliation observations |
| payment.lifecycle.transitions / payment.replays | Committed mutations versus read-only replay |

These meters are verified in disposable tests, not exported by the current Prometheus job. Counts reset on process restart and can undercount after a commit/crash. A receipt parse is not signature verification; invalid evidence and unresolved observations can overlap. Local write success is not proof of client receipt.

```sh
mvn -pl payment-integration-service -am test -B --no-transfer-progress
```

Use [OA-01A](oa01a-payment-iso-metrics.md), [OA-01B](oa01b-authority-lifecycle-metrics.md) and [recovery walkthrough](spec09-synthetic-reversal-recovery-walkthrough.md) for assertions and recorded evidence. This command requires Java 25, Maven and Docker; it does not query a retained database.

## Troubleshooting

| Symptom | Safe diagnostic |
| --- | --- |
| Fraud target down | Check Compose service health and Prometheus target status |
| No preflight series | Verify authenticated fresh preflight and scrape interval |
| ISO 91 | Check listener readiness, payment DB health and correlated evidence; do not infer timeout from 91 |
| Missing payment history | Check separate payment DB, BFF read adapter and fresh RRN; distinguish unavailable from no rule matches |
| Reversal unresolved | Follow disposable recovery tests; ordinary local startup does not configure authority |
| Missing trace | Inspect available fraud-service traces/logs per [Spec 14](../specs/14-opentelemetry-structured-logging-acceptance.md); do not infer payment tracing coverage |

Record checkout SHA, environment, commands, actual results and redacted evidence. Never delete retained volumes or manually rewrite payment outcomes to make a demonstration pass. See [current acceptance](current-acceptance.md) for deferred capabilities.
