# Spec 14 — OpenTelemetry and structured logging: existing-instrumentation audit

**Workstream:** 4 of 7. **Status:** focused logging/privacy hardening under PR review; **CI and operator-local Jaeger validation pending**. Date: 24 November 2026.

## Audit of existing main (not a new tracing stack)

| Component | Existing behavior | Verification boundary |
| --- | --- | --- |
| API Gateway | Micrometer OTel bridge and OTLP exporter; application default 5% sampling; root Docker Compose overrides to **100%** for local demo; `traceId`/`spanId` in JSON log encoder; `X-Correlation-ID` forwarded/echoed | Dependencies/configuration present. **No completed live Jaeger span-continuity review for this workstream.** |
| Fraud service | Micrometer OTel bridge and OTLP exporter; application default 5% sampling, root Compose local override **100%**; JSON Logstash encoder with allowlisted MDC (`traceId`, `spanId`, `clientName`, `transactionId`, masked `customerId`) | Existing structured logging privacy unit test ensures unknown MDC keys are excluded, **not** redaction of log messages or throwable text. |
| ATM controller | Validates canonical UUID or generates new one; logs bounded policy/verdict and correlation; transaction/payment evidence separately correlatable by UUID | Local synthetic payment and fraud correlation is already demonstrated; **same distributed W3C trace from host payment JVM to gateway to service not established**. |
| Kafka receive | Observation enabled for main transaction Kafka listener; MDC transaction and masked customer identifiers | `DltConsumer` path historically logged raw key and exception message, which can include untrusted payload fragments. |
| Jaeger | Local Compose Jaeger all-in-one exposes UI at `http://localhost:16686` and OTLP receiver at port 4318 | Container provisioning present, but screenshot/actual matching cross-service traces and exporter endpoint readiness remain **operator verification gates**. |
| React/BFF and host synthetic payment runtime | Separate Node BFF and host-Java HTTP payment client, with application-level synthetic correlation ID | **No verified unified OpenTelemetry span propagation across every hop**. Do not claim a single end-to-end trace for ISO transaction or maker-checker session. |

## Focused implementation and regression coverage

1. Gateway canonicalizes malformed, excessively long or otherwise unsafe externally supplied `X-Correlation-ID` to a generated UUID before routing; preserves already-valid canonical lower-case UUID; sets a **single** downstream/response correlation header. No request path or caller-controlled header is logged by the regeneration path.
2. Fraud-service dead-letter consumer emits only Kafka **partition, offset and booleans indicating diagnostic header presence**. It no longer logs the raw record key, exception message, class or untrusted topic header. The DLT record itself is retained; remediation/replay procedures are unchanged.
3. Unit tests explicitly cover valid UUID preservation, malformed header regeneration and single header propagation; DLT test captures real SLF4J/Logback event and checks no synthetic secret-bearing key, topic, exception or value fragment appears.

## Acceptance gates

| ID | Requirement | Status |
| --- | --- | --- |
| OBS-001 | Existing OTel bridge, OTLP config and Jaeger provisioning accurately inventoried | **CODE AUDIT COMPLETE** |
| OBS-002 | Valid correlation headers preserved; unsafe headers replaced before forwarding | **TEST ADDED; CI PENDING** |
| OBS-003 | Invalid externally supplied ID cannot be reflected or propagated as arbitrary text | **TEST ADDED; CI PENDING** |
| OBS-004 | DLT diagnostics contain bounded non-sensitive metadata, not Kafka key/exception message | **TEST ADDED; CI PENDING** |
| OBS-005 | JSON structured logs retain safe trace context and existing MDC allowlist | **PRIOR UNIT COVERAGE PRESENT; updated workstream CI PENDING** |
| OBS-006 | Actual gateway→fraud-service trace IDs appear in Jaeger under the same sampled trace | **LOCAL OPERATOR VERIFICATION PENDING** |
| OBS-007 | Structured JSON logs can be correlated with observed Jaeger trace IDs and contain no sensitive payload | **LOCAL OPERATOR VERIFICATION PENDING** |
| OBS-008 | Host payment-loopback and React/BFF tracing limitations explicitly recorded | **GAP DOCUMENTED** |

## Isolated operator verification (no policy/data reset)

Keep the existing developer environment and retained databases. First record `git rev-parse HEAD`, then ensure the gateway, fraud service and Jaeger are running through the usual Compose commands (never `down -v`). Root Docker Compose **already sets** `OTEL_SAMPLING_PROBABILITY: "1.0"` for both gateway and fraud service, although the application default is 0.05. No extra sampling override or service restart is needed on the unchanged local Compose setup; distinguish this demonstration setting from a production deployment. Sampling changes must not be used to claim production-compliant retention or capacity.

- Use an authenticated existing synthetic ATM preflight (e.g. `bash scripts/local-atm.sh verify`), which does not require a new ISO/payment DB write; record only safe correlation UUID and status.
- In Jaeger UI `http://localhost:16686`, select gateway/fraud-service traces in the correct time window, confirm matching `traceId` and upstream/downstream spans (only when actually observed); if the active runtime uses application-default 5% sampling rather than Compose's 100% demo override, absence of an individual trace is not by itself a failure.
- Compare safe `traceId`/`spanId` in `docker compose logs api-gateway fraud-service` with Jaeger spans. Do not post full unredacted logs, actor assertions, API keys, request bodies or raw ISO payloads.
- Do **not** infer distributed span continuity solely from matching `X-Correlation-ID`: the application-level correlation UUID and W3C trace ID are distinct identifiers.

**Deferred:** complete Node BFF/host payment Java OTel propagation, producer/outbox span links, exception-text redaction across all services, end-to-end cash dispense/issuer tracing, production trace retention/sampling and cross-service Jaeger acceptance. These must be explicitly scoped before being claimed as done. **Repository-wide documentation consolidation remains deferred until all seven workstreams finish.**
