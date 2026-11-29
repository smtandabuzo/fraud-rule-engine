# Engineering evidence and traceability

This index connects requirements, executable checks and recorded results. It does not replace the specifications or certify the latest checkout. Start with the [system walkthrough](system-walkthrough.md).

## Verification map

| Capability | Contract and execution route | Recorded evidence and boundary |
| --- | --- | --- |
| Core fraud decisions | [Rules](../specs/00-fraud-rules-and-scoring.md), [REST journey](../../README.md#journey-a--rest-fraud-assessment--database--react), [Java CI](../../.github/workflows/ci.yml) | [Core CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767); REST does not prove Kafka delivery |
| Fraud outbox | [Spec 05](../specs/05-transactional-outbox.md), Maven reactor | At-least-once delivery; consumer deduplication required; not payment-owned outbox |
| ATM history | [ISO journey](../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react) | [Operator evidence](../submission/2026-11-20/09-operator-acceptance-2026-11-23-atm-history.md); exact checkout SHA not supplied |
| Maker–checker | [MC-001–011](../specs/12-maker-checker-iso-policy-acceptance.md), [Playwright source](../../frontend/e2e/integration/maker-checker.spec.ts) | [Real-service CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45615782554); isolated mutations only |
| Recovery | [Spec 09 cases](../specs/09-payment-lifecycle-test-cases.md), [executable recovery walkthrough](spec09-synthetic-reversal-recovery-walkthrough.md) | [CI #1212](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069); TC-09-013 closed for bounded synthetic scope |
| Monitoring | [Spec 13](../specs/13-atm-prometheus-grafana-acceptance.md), [Operational runbook](operational-runbook.md) | Live fraud scrape; [OA-01A](oa01a-payment-iso-metrics.md) and [OA-01B](oa01b-authority-lifecycle-metrics.md) process-local payment metrics; no payment exporter |
| Tracing and privacy | [Spec 14](../specs/14-opentelemetry-structured-logging-acceptance.md) | Recorded scope; not full data-flow security acceptance |
| Performance | [Spec 15 contract](../specs/15-atm-locust-performance-acceptance.md), [retained results](spec15-performance-disposition-2026-11-25.md) | [Accepted run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649); HTTP preflight only |
| Browser compatibility | [Spec 16](../specs/16-browserstack-compatibility-acceptance.md) | [Composite run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573); 24/24 fixture scenarios, not live ISO/identity |
| Payment operational acceptance | [Spec 09 evidence ledger](../specs/09-payment-lifecycle-test-evidence.md) | TC-09-014 remains open |

## Test catalogue provenance

[Testing strategy](README.md) retains the last verified 253 active BrowserStack cases, including six overlapping logical PW identifiers. The 226 backend and 21 browser/maker–checker CSV rows are immutable migration snapshots. Expected 247 active cases after reviewed archive is not an observed count. See [duplicate reconciliation](../browserstack-import/SPEC16_DUPLICATE_RECONCILIATION.md). Case definitions and selective skipped jobs are not PASS evidence.

## Performance and browser evidence

The accepted 10-user HTTP preflight run measured 1180 requests, 9.912 RPS, p95 110 ms, p99 130 ms, zero failures and a passing resource gate. Earlier failed runs remain historical; no thresholds were relaxed. Use [retained CSVs and verdicts](spec15-performance-disposition-2026-11-25.md) without rerunning the benchmark. The gateway histogram and Netty metrics were not measured; different timing cohorts cannot be treated as a causal decomposition. Full ISO load remains unverified.

Spec 16 passed six scenarios on each of Windows Chrome, Android Chrome, macOS Safari and iOS Safari. Seven SDK processes reported the same build reference; the GitHub Actions run is the aggregate authority. [Export-based case illustrations](evidence/test-management-catalogue-overview.svg) are not screenshots or execution proof. [Authentic historical screenshot manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) records separate binary assets not committed to Git. No claim of a screenshot of the complete 24/24 matrix is made.

## Security architecture and evidence boundaries

| Control | Implemented or verified boundary | Further requirement |
| --- | --- | --- |
| Machine identity | Scoped API keys and SYSTEM ATM caller; [design](../DESIGN.md) | Production credential rotation and deployment policy |
| Human identity | Keycloak OIDC, BFF sessions and independent signed actors; [Spec 12](../specs/12-maker-checker-iso-policy-acceptance.md) | Production identity provider and key management |
| Governance | Maker/checker separation, stale proposal fencing, audit; real-service CI above | Retention and production operational review |
| Payment integrity | Stable operation identity, signed receipt verification, separate authority store and DB roles; [recovery walkthrough](spec09-synthetic-reversal-recovery-walkthrough.md) | Real issuer trust, production key isolation and reconciliation |
| Privacy | Synthetic ISO subset and recorded structured-log checks; [Spec 10](../specs/10-sensitive-data-protection-and-obfuscation.md), [Spec 14](../specs/14-opentelemetry-structured-logging-acceptance.md) | Full field classification, retention, encryption and compliance review |
| Resilience | Gateway circuit breaker and bounded failure handling; [design](../DESIGN.md), [performance disposition](spec15-performance-disposition-2026-11-25.md) | Real deployment failure and capacity testing |

No PCI DSS or POPIA compliance certification is implied.

## Deployment design consistency

![Current and proposed gateway](../architecture/gateway-current-vs-aws.svg)

The local Spring Cloud Gateway remains implemented. Amazon API Gateway, VPC Link, internal ALB and private EKS workloads are proposed; no AWS resources are verified deployed. See [AWS reference architecture](../architecture/aws-production-reference.md) and [Spec 17 blockers](../specs/17-aws-kubernetes-readiness-audit.md). Existing Terraform and Kubernetes files are not proof of cloud deployment. Development Vault/bootstrap, secret rotation, immutable images, network enforcement, backups/restore, availability and capacity require separate validation.

## Acceptance boundary

Use the [current engineering acceptance summary](current-acceptance.md) and the [historical acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md) and record exact tested revisions. This index preserves historical evidence and does not approve a release or close TC-09-014.


## Specification-to-verification example

```mermaid
flowchart TD
  R[Independent approval requirement] --> S[Spec 12 acceptance criteria]
  S --> C[MC-001 to MC-011]
  C --> B[BrowserStack Test Management]
  C --> T[Executable authorization and browser tests]
  T --> F[Fresh synthetic ISO transaction]
  F --> D[Verify effective fraud decision and audit]
  D --> E[Recorded CI evidence]
  classDef normal fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef success fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px
  classDef caution fill:#fff7ed,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  classDef failure fill:#fef2f2,stroke:#b91c1c,color:#7f1d1d,stroke-width:1.5px
  classDef context fill:#f1f5f9,stroke:#64748b,color:#334155,stroke-width:1.5px
  class R,S,C,T,F normal
  class B context
  class D,E success
```

See [technology coverage](technology-coverage.md) for the documentation audit and [confirmed reversal verification](spec09-synthetic-reversal-recovery-walkthrough.md#7-confirmed-reversal-and-react-verification) for the verified isolated hosted UI gate and its execution boundaries.
