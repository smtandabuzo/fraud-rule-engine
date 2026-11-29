# Curated visual evidence

Historical operator captures and current GitHub-rendered architecture previews; cropped only, no retouching or fabricated results. Original files remain with the operator. Coordinates below refer to original 1920 × 1080 pixels. Captures are not new executions.

| Preview | Original filename | Crop (left, top, right, bottom) | Original SHA-256 | Interpretation |
|---|---|---|---|---|
| [atm-live-history](atm-live-history.png) | ATM Transactions Live - View.png | (442, 137, 1773, 1077) | `7d473832f49aed6430ebcc885ee953e3eb067bbc56baa78716cd1fe1b5bec158` | Historical live history, 24 Nov; includes pending reversal, not confirmed. |
| [atm-payment-fraud-details](atm-payment-fraud-details.png) | Payment Life Cycle.png | (459, 480, 1758, 1079) | `b70745e97fe44dd3846a82a2c86d2d67712eef59d433c920f159c738093a667c` | 23 Nov: original approved payment and persisted ATM-V1 rule outcomes. |
| [grafana-http-pool](grafana-http-pool.png) | Grafana HTTP Latency Request Percentiles and other measures - non payments.png | (382, 214, 1896, 813) | `43f531f140cdbc7734e7af6b11dd3b2c80732d727314adc8f3a3529debb6ee28` | 24 Nov: HTTP and connection pool metrics; error rate has no data. |
| [grafana-jvm](grafana-jvm.png) | Grafana JVM Heap and Pool.png | (382, 207, 1896, 1077) | `9c098a598626bdf6abfca82907b06346308d7f4179592649bfe88e0dd737c40f` | 24 Nov: JVM and circuit breaker instrumentation; no transition proof. |
| [jaeger-cross-service](jaeger-cross-service.png) | Jaeger Fraud Service Trace.png | (68, 169, 1919, 534) | `35977b7fc413082c992731edcbef832a95267ebef3e6646b34d32d1e8a2b15aa` | 24 Nov: two services, 11 spans, 391.29 ms. |
| [jaeger-rule-spans](jaeger-rule-spans.png) | Jaeger Service Trace.png | (68, 169, 1919, 675) | `258cfc46e196028309e83c075765760332822c684c610ce4497c80ce2d36ebf7` | Same trace expanded: individual rule spans; not a separate execution. |
| [postgres-retained-payments](postgres-retained-payments.png) | Payment Demo DB Screen Shot.png | (626, 603, 1919, 879) | `621b175142885f2a20c20d7841b18002c857ddb0767b49d5eb2dd9f98fabfa86` | 29 Nov: five retained rows, version 1; corroborates RG-06. |
| [browserstack-pw003](browserstack-pw003.png) | BrowserStack UI Compatibility.png | (656, 296, 1905, 757) | `56a7e38a2faf6dbb9e754cdf10cdcf456e8fb6c06f22de86718018586fe24e56` | 25 Nov: historical build 12, two PW-003 checks passed; not full matrix. |
| [grafana-payment-recovery](grafana-payment-recovery.png) | Grafana Synthetic Payments.png | (382, 214, 1896, 1077) | `e0e0b8dcd16e2b4685eb907f624a247cfbbcce09f03b90a186e4f2e9bbf99c14` | 28 Nov: local scrape outage and recovery; authority panels have no data. |
| [rendered-normal-reversal](rendered-normal-reversal.png) | Screenshot from 2026-11-29 10-28-12.png | (675, 312, 1642, 943) | `93290dea76d90386a289809d2c344401fcd3bb1bdff096654ac8bc5f5441e069` | Modernised normal reversal rendering; explanatory diagram, not test execution. |
| [rendered-crash-windows](rendered-crash-windows.png) | Screenshot from 2026-11-29 10-35-43.png | (765, 211, 1525, 919) | `bdf22faafa263116666a6026538b7f035b7162b4a8a37ed96efeaf6235028bd5` | Modernised three-stage recovery rendering, REV-05/06, REV-07 and TC-09-013 PASS; explanatory diagram, not test execution. |
