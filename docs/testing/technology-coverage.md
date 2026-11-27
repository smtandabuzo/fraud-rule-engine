# Technology documentation coverage

Audit of documentation and selected source at `3c256dd9d8b3bc82053c81a2b26ffa085147ff47`. This is a coverage review, not new execution or visual acceptance. P = purpose; J = justification; I = illustration; V = verification. Partial means the linked material needs stronger rationale, visual evidence or execution traceability; no unsupported PASS is inferred.

| Technology | Purpose and rationale | Existing illustration / verification | Remaining documentation gate |
| --- | --- | --- | --- |
| Java / virtual threads | JVM service and bounded concurrency; design discusses alternatives | [Design](../DESIGN.md), recovery tests | Confirm illustrations and version consistency |
| Spring Boot / Maven | Service framework and repeatable reactor build | [README](../../README.md), Java CI | Explicit framework selection trade-off concise |
| Spring Cloud Gateway / Resilience4j | Routing, rate limiting and failure isolation | [Design](../DESIGN.md), [gateway illustration](../architecture/gateway-current-vs-aws.svg), performance evidence | Visual review; distinguish proposed AWS edge |
| PostgreSQL / JDBC / JPA | Transactional decisions, lifecycle and evidence | [Recovery walkthrough](spec09-synthetic-reversal-recovery-walkthrough.md), [outbox](../specs/05-transactional-outbox.md) | Explain separate stores and verify UI reversal |
| Kafka / Avro / Schema Registry | Decoupled delivery and evolving contracts | [Design](../DESIGN.md), [event contract](../specs/00-avro-and-events.md), [core flow](../architecture/core-fraud-evaluation-flow.svg) | Link actual delivery tests, not REST smoke |
| Redis | Cache, rate limit and session infrastructure | [Design](../DESIGN.md), architecture | Distinguish failure behaviour and evidence per use |
| Keycloak / OIDC / Express BFF | Identity and server-side session boundary | [Spec 12](../specs/12-maker-checker-iso-policy-acceptance.md), real-service CI | Explicit BFF rationale and visual review |
| React / TypeScript | Rule management, decisions and payment history | [Walkthrough](system-walkthrough.md), browser tests | Authentic UI images; confirmed reversal live gate |
| JUnit / Testcontainers / Pact | Behaviour, disposable dependencies and contracts | [Testing guide](README.md), recovery and CI | Explain complementary test levels |
| Playwright | Browser contracts and real-service E2E | [Spec 11](../specs/11-playwright-browser-functional-acceptance.md), [Spec 12](../specs/12-maker-checker-iso-policy-acceptance.md) | Distinguish fixture and live tests; no sensitive artifacts |
| BrowserStack Test Management / Automate | Case traceability versus remote compatibility | [Testing guide](README.md), [Spec 16](../specs/16-browserstack-compatibility-acceptance.md) | Authentic screenshot distribution, not export illustrations |
| Locust | Controlled HTTP load and threshold verification | [Performance disposition](spec15-performance-disposition-2026-11-25.md) | Visual results and reproduction; not ISO throughput |
| Micrometer / Prometheus / Grafana | Instrumentation, scrape and dashboard queries | [Spec 13](../specs/13-atm-prometheus-grafana-acceptance.md), [runbook](operational-runbook.md) | Authentic visuals, payment exporter deferred |
| OpenTelemetry / Jaeger / structured logs | Trace propagation and diagnostic correlation | [Spec 14](../specs/14-opentelemetry-structured-logging-acceptance.md) | Authentic trace image distribution and runbook navigation |
| Docker / Compose | Reproducible local dependencies | [Deployment](../DEPLOYMENT.md), isolated CI | Clean checkout gate |
| GitHub Actions | Selective verification and recorded results | [Spec 04](../specs/04-spec-driven-development-quality-gates.md), [testing guide](README.md) | Lifecycle illustration visual check |
| Terraform / Kubernetes / AWS | Proposed deployment and infrastructure design | [AWS reference](../architecture/aws-production-reference.md), [Spec 17](../specs/17-aws-kubernetes-readiness-audit.md) | No deployed AWS claim; production validation deferred |

## Acceptance boundaries

Existing source and documents establish coverage locations, not that every technology choice has a complete comparative justification or every visual is readable. Complete remaining gates through focused documentation corrections, authentic redacted evidence and clean-checkout verification. No new application features are authorized by this audit.
