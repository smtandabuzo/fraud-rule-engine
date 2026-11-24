# Spec 14 — OpenTelemetry and structured logging: existing-instrumentation audit

**Workstream:** 4 of 7. **Status:** PR #50 merged (`bea762dbed23acfd0f1630cc2d42ff8d9179c308`) after successful selective Java CI run #45353692122; gateway-to-fraud Jaeger trace continuity and one fraud-service JSON log-to-trace match **operator-observed PASS**; broader log privacy and full end-to-end tracing remain unverified. Date: 24 November 2026.

## Audit of existing main (not a new tracing stack)

| Component | Existing behavior | Verification boundary |
| --- | --- | --- |
| API Gateway | Micrometer OTel bridge and OTLP exporter; application default 5% sampling; root Docker Compose overrides to **100%** for local demo; `traceId`/`spanId` in JSON log encoder; `X-Correlation-ID` forwarded/echoed | Dependencies/configuration present. Local operator later observed gateway and fraud-service spans in a single ATM request trace (see acceptance evidence below). |
| Fraud service | Micrometer OTel bridge and OTLP exporter; application default 5% sampling, root Compose local override **100%**; JSON Logstash encoder with allowlisted MDC (`traceId`, `spanId`, `clientName`, `transactionId`, masked `customerId`) | Existing structured logging privacy unit test ensures unknown MDC keys are excluded, **not** redaction of log messages or throwable text. |
| ATM controller | Validates canonical UUID or generates new one; logs bounded policy/verdict and correlation; transaction/payment evidence separately correlatable by UUID | Local synthetic payment and fraud correlation is already demonstrated; **same distributed W3C trace from host payment JVM to gateway to service not established**. |
| Kafka receive | Observation enabled for main transaction Kafka listener; MDC transaction and masked customer identifiers | `DltConsumer` path historically logged raw key and exception message, which can include untrusted payload fragments. |
| Jaeger | Local Compose Jaeger all-in-one exposes UI at `http://localhost:16686` and OTLP receiver at port 4318 | Operator screenshots and Jaeger service API confirmed live trace ingestion and a shared gateway→fraud span tree. |
| React/BFF and host synthetic payment runtime | Separate Node BFF and host-Java HTTP payment client, with application-level synthetic correlation ID | **No verified unified OpenTelemetry span propagation across every hop**. Do not claim a single end-to-end trace for ISO transaction or maker-checker session. |

## Focused implementation and regression coverage

1. Gateway canonicalizes malformed, excessively long or otherwise unsafe externally supplied `X-Correlation-ID` to a generated UUID before routing; preserves already-valid canonical lower-case UUID; sets a **single** downstream/response correlation header. No request path or caller-controlled header is logged by the regeneration path.
2. Fraud-service dead-letter consumer emits only Kafka **partition, offset and booleans indicating diagnostic header presence**. It no longer logs the raw record key, exception message, class or untrusted topic header. The DLT record itself is retained; remediation/replay procedures are unchanged.
3. Unit tests explicitly cover valid UUID preservation, malformed header regeneration and single header propagation; DLT test captures real SLF4J/Logback event and checks no synthetic secret-bearing key, topic, exception or value fragment appears.

## Acceptance gates

| ID | Requirement | Status |
| --- | --- | --- |
| OBS-001 | Existing OTel bridge, OTLP config and Jaeger provisioning accurately inventoried | **CODE AUDIT COMPLETE** |
| OBS-002 | Valid correlation headers preserved; unsafe headers replaced before forwarding | **JAVA CI PASSED #45353692122; local redeployment of PR #50 not independently verified** |
| OBS-003 | Invalid externally supplied ID cannot be reflected or propagated as arbitrary text | **JAVA CI PASSED #45353692122; local redeployment of PR #50 not independently verified** |
| OBS-004 | DLT diagnostics contain bounded non-sensitive metadata, not Kafka key/exception message | **JAVA CI PASSED #45353692122; local redeployment of PR #50 not independently verified** |
| OBS-005 | JSON structured logs retain safe trace context and existing MDC allowlist | **JAVA CI PASSED #45353692122; live safe JSON event confirmed for fraud-service** |
| OBS-006 | Actual gateway→fraud-service trace IDs appear in Jaeger under the same sampled trace | **OPERATOR-VISUAL PASS (24 Nov): 11 spans / two services / `/api/v2/atm/assessments`, trace `da2386957bb3214d55beb612d84eb542`** |
| OBS-007 | Structured JSON logs can be correlated with observed Jaeger trace IDs and contain no sensitive payload | **PARTIAL LOCAL PASS:** matching fraud-service trace ID extracted from JSON; gateway log-event match and unfiltered live-message privacy scan unverified |
| OBS-008 | Host payment-loopback and React/BFF tracing limitations explicitly recorded | **GAP DOCUMENTED** |

## Isolated operator verification (no policy/data reset)

Keep the existing developer environment and retained databases. First record `git rev-parse HEAD`, then ensure the gateway, fraud service and Jaeger are running through the usual Compose commands (never `down -v`). Root Docker Compose **already sets** `OTEL_SAMPLING_PROBABILITY: "1.0"` for both gateway and fraud service, although the application default is 0.05. No extra sampling override or service restart is needed on the unchanged local Compose setup; distinguish this demonstration setting from a production deployment. Sampling changes must not be used to claim production-compliant retention or capacity.

- Use an authenticated existing synthetic ATM preflight (e.g. `bash scripts/local-atm.sh verify`), which does not require a new ISO/payment DB write; record only safe correlation UUID and status.
- In Jaeger UI `http://localhost:16686`, select gateway/fraud-service traces in the correct time window, confirm matching `traceId` and upstream/downstream spans (only when actually observed); if the active runtime uses application-default 5% sampling rather than Compose's 100% demo override, absence of an individual trace is not by itself a failure.
- Compare safe `traceId`/`spanId` in `docker compose logs api-gateway fraud-service` with Jaeger spans. Do not post full unredacted logs, actor assertions, API keys, request bodies or raw ISO payloads.
- Do **not** infer distributed span continuity solely from matching `X-Correlation-ID`: the application-level correlation UUID and W3C trace ID are distinct identifiers.

**Deferred:** complete Node BFF/host payment Java OTel propagation, producer/outbox span links, exception-text redaction across all services, end-to-end cash dispense/issuer tracing, production trace retention/sampling and the host-payment-runtime-to-gateway trace boundary. These must be explicitly scoped before being claimed as done. **Repository-wide documentation consolidation remains deferred until all seven workstreams finish.**

## Operator-local trace and JSON log evidence — 24 November 2026

**Evidence type:** Operator-supplied Jaeger UI screenshots and terminal excerpts, **not** a CI-isolated trace-run or direct assistant access to the user's Docker host. Local checkout/runtime image revision for these screenshots not independently attested; PR #50 CI proves code/tests, not that the local containers were rebuilt after merge. The previously operator-reported checkout `d3a54fcc19bb1f140a31ef3b9e7dc21f3633e355` belongs to an earlier Spec 12/13 test session and must **not** be attributed to this Spec 14 session.

| Gate | Actual observation | Decision |
| --- | --- | --- |
| OBS-001 | `docker compose ps jaeger api-gateway fraud-service`: Jaeger running, gateway and fraud-service healthy. `GET http://localhost:16686/api/services` returned `fraud-service`, `api-gateway`, `jaeger-all-in-one`. | **OPERATOR PASS — collector ingestion/discovery** |
| OBS-006 | Jaeger trace on 24 Nov at **10:34:22.953 SAST**, `da2386957bb3214d55beb612d84eb542`, duration **391.29 ms**, **2 services**, **11 spans**, depth **5**. Timeline shows gateway inbound HTTP POST → gateway client HTTP POST → `fraud-service: http post /api/v2/atm/assessments` nested beneath that client span. Fraud-service security and rule spans included. | **OPERATOR-BROWSER PASS — ATM gateway→fraud distributed context propagation** |
| OBS-007 (correlation) | Safe `jq` projection of Docker JSON logs returned `service=fraud-service`, `traceId=da2386957bb3214d55beb612d84eb542`, `spanId=84e92ca3aa85f74a`, `level=INFO`; same trace ID appears in Jaeger URL and timeline. | **OPERATOR PASS — at least one fraud-service structured JSON event correlates with Jaeger** |
| OBS-007 (full safety & gateway logging) | Filtered log projection intentionally removed `message`, exceptions and other MDC. No gateway JSON event for that ID was present in shared output. | **NOT YET VERIFIED** — do not claim full live-log privacy nor gateway log correlation |
| OBS-002–004 | Targeted safe correlation/header and DLT privacy regression tests exercised in successful Java CI #45353692122 and merged PR #50. | **CI PASS**; new build not observed in operator's running containers |

**Trace topology:** observed same-trace cross-service parent-child relationship is sufficient for the narrow gateway→fraud acceptance gate. The application-level ATM `X-Correlation-ID` UUID is **not** identical to the 32-character W3C trace ID, nor does one imply the other. Trace appearance does not certify issuer response, cash dispense, durable payment persistence or Node BFF/host Java trace propagation.

**Screenshots:** operator-supplied 10:40 Jaeger Search and expanded trace timeline screenshots (screenshots remain in conversation/operator custody; **not stored as files in GitHub**). Trace inspection showed gateway HTTP client and fraud-service server span under the same trace ID, not simply coincident service traces.

**Remaining bounded acceptance:** (1) inspect safe non-message JSON fields in gateway logs and confirm matching trace ID when such an event is emitted, or document that gateway request logs are not routinely emitted; (2) test live log-message/throwable privacy on synthetic sentinels in a disposable environment rather than exposing sensitive existing logs. Do not repeat the existing Jaeger span continuity demonstration. Further system-wide logging/observability additions remain a separate scope decision; global documentation review stays deferred.
