# OA-01A — payment ISO instrumentation

Status: source proposed; CI pending. Existing B2 acceptance remains unchanged.

Process-local Micrometer registry records decoded supported requests (0200/0420), successful response writes (00/05/51/91), and processing duration from decoded frame to completion of response attempt. Replay counts as another request, not another effect. Socket read timeout and IO failures are counted separately; generic 91 is unresolved, not proof of a timeout. Failure categories can overlap with unresolved response classification and must not be summed as unique failed requests. No raw identifiers or exception text enter labels. Existing constructors remain no-op for instrumentation unless explicitly supplied a registry. Local main owns a SimpleMeterRegistry; no scrape endpoint or dashboard is introduced here. Prometheus histogram export and durable state gauges are subsequent work. No payment schema or authority changes.

Run with Java 25, Maven and Docker:
```sh
mvn -pl payment-integration-service -am test -B --no-transfer-progress
```
Verify PaymentIsoMetricsTest, SyntheticAtmPaymentLoopbackListenerIntegrationTest and existing AuthorityProcessIntegrationTest. No assessor database is required.
