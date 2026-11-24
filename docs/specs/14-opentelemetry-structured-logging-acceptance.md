# Spec 14 — OpenTelemetry and structured logging: existing-instrumentation audit

**Workstream:** 4 of 7. **Status:** bounded Workstream 4 acceptance **COMPLETE** (Java CI and operator-local tracing/logging checks), with scoped limitations below. PR #52 added synthetic log privacy validation and PR #53 added startup-readiness handling; PR #50 merged (`bea762dbed23acfd0f1630cc2d42ff8d9179c308`) after successful selective Java CI run #45353692122; gateway-to-fraud Jaeger trace continuity and one fraud-service JSON log-to-trace match **operator-observed PASS**; broader log privacy and full end-to-end tracing remain unverified. Date: 24 November 2026.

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
| OBS-007 | Structured JSON trace correlation and bounded live synthetic gateway message privacy | **ACCEPTED FOR AGREED SCOPE:** fraud-service Jaeger log correlation LOCAL PASS; synthetic gateway HTTP 401 JSON privacy LOCAL PASS; generic exception/customer-event privacy NOT VERIFIED |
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


## OBS-007 extension — bounded live structured-log privacy (24 November 2026)

**Gateway logging behavior (source-audited):** Normal successful HTTP traffic is traced by Micrometer/OTel and observable in Jaeger, but **the gateway has no per-success-request INFO application log**. A `CorrelationIdFilter` debug entry is suppressed by the configured INFO root level. `ApiKeyPresenceFilter` emits a WARN event for missing `X-API-Key` on `/api/**`; other gateway infrastructure may emit operational events. Therefore, the absence of a gateway log entry for the 10:34 ATM POST is **expected**, not evidence of trace-context failure. A Jaeger span and an application log are not interchangeable.

**Privacy gap identified and narrowed:** Previously that gateway denial WARN included the untrusted request path (and the pre-PR #50 code accepted arbitrary correlation text). The new denial log message uses a **fixed route category** `route=api` plus the safe correlation UUID; it never prints request URI/query. The circuit-breaker fallback WARN similarly uses fixed `route=fallback` instead of the untrusted `X-Forwarded-Path` header. The gateway JSON LogstashEncoder now uses an explicit MDC allowlist of **traceId/spanId** rather than serializing arbitrary MDC fields. Other services and throwable/message redaction generally are not thereby certified.

**Unit regressions:** `FallbackControllerTest.neverLogsUntrustedForwardedPathWithSyntheticSecret` verifies a synthetic forwarded-path marker is never printed. `ApiKeyPresenceFilterTest.deniedApiRequestLogsOnlySafeRouteAndGeneratedCorrelationId` submits an invalid synthetic correlation and an untrusted path/query marker through the actual filter sequence, asserts 401 + safe UUID and that no marker appears in the captured WARN. `GatewayStructuredLoggingPrivacyTest.jsonEncoderIncludesTraceContextButNotUnexpectedMdcFields` encodes a real Logback event, verifying trace/span fields remain while synthetic secret MDC keys are excluded. CI must pass on the exact PR code revision.

**Live operator verifier:** `python3 scripts/spec14-live-log-privacy.py`. This invokes **one unauthenticated GET** under `/api/` (expected HTTP 401), with a randomly generated **synthetic marker** in request path/query and an invalid synthetic `X-Correlation-ID`. It reads only a short, time-bounded slice of **gateway** Docker logs *in local process memory*; never prints raw lines, credentials or customer data. It requires one matching JSON WARN event with a generated safe UUID and checks that no synthetic marker, unexpected secret fields, or malformed correlation header leaked into the captured logs. It prints a bounded PASS/FAIL summary, **not** real log contents. This does not exercise the fraud service or mutate its database, and it cannot establish privacy for every possible service exception.

### Assessor reproduction (existing local lab only)

```bash
git rev-parse HEAD
docker compose ps api-gateway fraud-service jaeger
# After git update to a revision including this verifier, rebuild only the gateway
# image to pick up its modified logging code/configuration. Preserve databases.
docker compose up -d --build --no-deps --force-recreate api-gateway
python3 scripts/spec14-live-log-privacy.py
```

Before rebuilding the gateway, confirm the existing fraud service is healthy. The CLI needs local `python3` and `docker compose`, but no `jq`, API key or payment database. The `--force-recreate` affects **only api-gateway**, not volumes or the effective fraud policy. **Do not** run it until new CI passes. Successful output begins `PASS OBS-007: live gateway JSON denial event...`.

For distributed trace context, use the prior non-mutating `bash scripts/local-atm.sh verify` and Jaeger trace verification from OBS-006. The resulting Jaeger spans should appear even when gateway has no request-level INFO event. Extract safe structured fields only, for example:

```bash
docker compose logs --no-log-prefix --since=20m api-gateway fraud-service |
  jq -Rc 'fromjson? | select(.traceId != null) |
          {service, traceId, spanId, level}' | tail -30
```

This **projected** log view demonstrates trace correlation; it **cannot** attest message or throwable privacy. The dedicated verifier checks an actual **unprojected synthetic gateway denial event**, privately. It does not scan user data or raw logs for real customer values.

### Current status and acceptance scope

- **OBS-007a:** Jaeger-to-fraud-service JSON trace correlation — **OPERATOR PASS** from 24 November screenshots; no additional work required.
- **OBS-007b:** Gateway success-request INFO logging expectation — **CODE AUDIT COMPLETE: not emitted by default**. No unnecessary logging has been added.
- **OBS-007c:** Synthetic untrusted path/header plus actual gateway JSON log safe output — **OPERATOR-LOCAL PASS (24 Nov 2026)**. Java CI #45360392049 PASS, Python readiness CI #45363352076 PASS. The operator ran the live verifier after rebuilding gateway and pulling updated script; it returned HTTP 401, safe UUID and no injected synthetic marker. No raw logs were shared.
- **OBS-007d:** General exception-message/stack-trace redaction across all components — **OUT OF SCOPE / NOT VERIFIED**. Unit tests are not equivalent to broad runtime privacy certification.

This is one bounded Workstream 4 increment; the repository-wide documentation rationalization remains deferred until all seven workstreams close.

### 24 November operator startup-race observation and verifier correction

After pulling merge `58a0b258865ed30db761293e557719f999ef0e95`, the operator rebuilt and recreated **api-gateway only** from the new sources, preserving application databases. Docker reported gateway **health: starting** at three seconds old. The immediately executed `python3 scripts/spec14-live-log-privacy.py` terminated with `ConnectionResetError: [Errno 104]` **before receiving an HTTP response or inspecting logs**. This is **NOT a privacy assertion failure** and OBS-007c remains **LOCAL NOT VERIFIED**. The timing is consistent with a gateway JVM startup race; no gateway application exception has yet been established.

The focused follow-up adds a bounded read-only Actuator `/actuator/health` readiness check before issuing the single negative synthetic request, plus a friendly failure message if the server disconnects. It neither alters gateway application logic nor sends real payment/customer data. `scripts/test_spec14_live_log_privacy.py` exercises readiness after a synthetic connection reset and no probe when the health endpoint remains DOWN. The corrected verifier was merged in PR #53. The operator subsequently ran `python3 scripts/spec14-live-log-privacy.py` against the healthy gateway and returned **PASS**, as documented below. No additional container rebuild was required for the Python-only readiness change.

### OBS-007c final local operator result — 24 November 2026

The operator provided the following **bounded result**, generated by `python3 scripts/spec14-live-log-privacy.py` after bringing the rebuilt gateway to readiness and updating the verifier to PR #53's version:

```text
PASS OBS-007: live gateway JSON denial event; HTTP 401; safe correlation UUID; synthetic path/query/header marker absent
NOTE: verifies this one synthetic negative request, not redaction of arbitrary application exceptions or customer traffic
NOTE: Jaeger spans do not imply a routine application log per successful HTTP request
```

**Assessment:** **OBS-007c OPERATOR-LOCAL PASS.** The verifier exercised a **synthetic negative-path request** and inspected a **real unprojected gateway JSON log event in memory**. The random synthetic query/path/header marker was not present; it did not read or expose existing payment/customer data. This result is local operator-provided evidence, **not** an independent assessor replay and **not** certification of all log messages, throwables or other services. It does not imply a gateway INFO event should exist for each successful request. Prior Java test CI #45360392049 succeeded after the selective CI filter was fixed to include `api-gateway/**`; Python readiness regression CI #45363352076 succeeded. Local checkout SHA for this final verifier execution was not supplied: obtain it before building the final assessor evidence pack.

**Workstream 4 disposition: ACCEPTED against the agreed bounded scope.** Existing Jaeger gateway→fraud-service trace propagation and one matching fraud-service structured log were previously operator-observed; gateway-denial synthetic live privacy is now operator-observed. Do not expand this to real customer data or claim completed host Java/Node BFF span propagation or production-level exception redaction. Follow-up work belongs to a separately scoped security/observability backlog. Comprehensive documentation restructuring remains deferred until all seven workstreams finish.
