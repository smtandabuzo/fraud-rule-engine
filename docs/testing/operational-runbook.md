# Operational monitoring and diagnostics

## Runtime boundaries

Follow [startup](../../README.md#getting-started) and [deployment safety](../DEPLOYMENT.md). Preserve existing volumes and credentials. Use fresh synthetic RRNs only. Do not expose secrets or raw payment data.

![Technology-aware operational monitoring: fraud scrape and payment instrumentation (see updated logical diagram)](../architecture/operational-observability-technology-map.svg)

This SVG uses embedded Spring Boot, Java, PostgreSQL and OpenTelemetry technology symbols. The technology SVG depicts the earlier instrumentation boundary. The updated Mermaid diagram below shows the implemented opt-in private OA-02 exporter; the default Compose configuration still scrapes fraud-service only.


```mermaid
flowchart LR
  %% Default fraud scrape; payment scrape is opt-in via OA-02.
  classDef implemented fill:#edf9ef,stroke:#15803d,color:#14532d,stroke-width:1.5px
  classDef observer fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef local fill:#fff5e9,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  classDef deferred fill:#f5f3ff,stroke:#7c3aed,color:#4c1d95,stroke-dasharray:5 4

  subgraph LIVE["CURRENT · SCRAPED FRAUD OBSERVABILITY"]
    direction LR
    F["Spring Boot fraud-service<br/>Actuator / Micrometer"]:::implemented -->|"Prometheus scrape"| P[("Prometheus<br/>fraud-service target")]:::observer
    P -->|"Provisioned datasource"| G["Grafana<br/>fraud verdict and preflight latency"]:::observer
    F -.->|"Available traces and masked logs"| T["OpenTelemetry / Jaeger<br/>recorded fraud-gateway scope"]:::observer
  end
  subgraph PAYMENT["PAYMENT · OPT-IN PRIVATE EXPORT"]
    direction LR
    J["Java ISO payment JVM<br/>authority + lifecycle"]:::local --> M["Micrometer counters and timers<br/>verified in disposable tests"]:::local
    J --> D[("Payment PostgreSQL<br/>durable lifecycle evidence")]:::local
  end
  M -.->|"Opt-in private bind"| X["Payment Prometheus exporter<br/>OA-02: implemented, disabled by default"]:::deferred
  X -.->|"Overlay scrape job"| P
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

Historical operator previews (not a benchmark):

[![HTTP and connection pool metrics](evidence/visual/grafana-http-pool.png)](evidence/visual/grafana-http-pool.png)

[![JVM and circuit breaker instrumentation](evidence/visual/grafana-jvm.png)](evidence/visual/grafana-jvm.png)

[![Gateway and fraud-service trace](evidence/visual/jaeger-cross-service.png)](evidence/visual/jaeger-cross-service.png)

[Expanded rule spans](evidence/visual/jaeger-rule-spans.png) · [Capture provenance and checksums](evidence/visual/README.md). These captures do not prove circuit-breaker transitions or payment tracing.

## Payment instrumentation

| Meter | Meaning |
| --- | --- |
| payment.iso.requests / responses / processing | Decoded requests, successful local writes, processing timer |
| payment.failures / timeouts | Classified failures, socket timeouts |
| payment.authority.operations / duration | Transport observations and latency |
| payment.reconciliation | Repeated reconciliation observations |
| payment.lifecycle.transitions / payment.replays | Committed mutations versus read-only replay |

These meters are verified in disposable tests and exported when the OA-02 private exporter and Compose overlay are enabled. See [OA-02 acceptance and operator procedure](oa02-payment-prometheus-grafana-acceptance.md). Counts reset on process restart and can undercount after a commit/crash. A receipt parse is not signature verification; invalid evidence and unresolved observations can overlap. Local write success is not proof of client receipt.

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
