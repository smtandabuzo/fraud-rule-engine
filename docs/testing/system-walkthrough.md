# Illustrated system walkthrough

Start at the [root README](../../README.md). The core fraud engine provides explainable risk decisions; the synthetic ATM extension demonstrates payment integration. This guide links existing procedures rather than duplicating commands.

## 1. Architecture and startup

![Technology architecture](../architecture/fraud-rule-engine-technology-architecture.svg)

Follow [startup](../../README.md#getting-started) and [deployment safety](../DEPLOYMENT.md). Java 25, Maven and Docker are required. Preserve existing credentials and volumes. AWS is proposed; see [gateway comparison](../../README.md#gateway-architecture--current-and-proposed).

## 2. Core fraud decision

![Core fraud and outbox](../architecture/core-fraud-evaluation-flow.svg)

Follow [Journey A](../../README.md#journey-a--rest-fraud-assessment--database--react). Match evaluation UUID, decision and rule outcomes in React. The evaluation and outbox commit atomically; Kafka delivery is at least once. REST smoke does not prove Kafka delivery. [Outbox contract](../specs/05-transactional-outbox.md) · [recorded core CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767).

## 3. Synthetic ATM to React

![ISO transaction to history](../architecture/synthetic-atm-transaction-flow.svg)

Follow [Journey B](../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react). Use fresh RRNs, compare 0210/00 and 0210/05 in terminal, read-only SQL and React. ISO response, issuer field and fraud verdict are distinct. [Operator evidence](../submission/2026-11-20/09-operator-acceptance-2026-11-23-atm-history.md) lacks exact checkout SHA. Injected-verdict Compose smoke is not live gateway integration.

[![Historical ATM history](evidence/visual/atm-live-history.png)](evidence/visual/atm-live-history.png)

Historical history capture includes pending reversal, not confirmed reversal. [Persisted fraud details](evidence/visual/atm-payment-fraud-details.png) · [Capture provenance](evidence/visual/README.md).

## 4. Maker–checker and audit

```mermaid
%%{init: {"theme":"base","themeVariables":{"actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","actorLineColor":"#64748b","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#ecfdf5","noteBorderColor":"#059669","noteTextColor":"#064e3b"},"sequence":{"mirrorActors":false,"actorMargin":35,"messageMargin":25}}}%%
sequenceDiagram
    participant M as Maker
    participant C as Checker
    participant B as Authenticated BFF
    participant F as Fraud service
    rect rgb(234,242,255)
        Note over M,F: 1. Propose configuration change
        M->>B: Submit threshold change
        B->>F: Signed maker assertion
        F-->>B: Pending proposal
        B-->>M: Await independent approval
    end
    rect rgb(255,247,237)
        Note over C,F: 2. Independent approval
        C->>B: Approve proposal
        B->>F: Signed checker assertion
        F->>F: Verify independence and config baseline
        F->>F: Persist approved configuration and audit
        F-->>B: Approved
        B-->>C: Approval recorded
    end
    rect rgb(236,253,245)
        Note over B,F: 3. Verified policy effect
        Note over F: Fresh ATM preflight uses approved configuration
        Note over F: Earlier payment evidence remains unchanged
    end
```

Run mutations only in disposable CI. [Spec 12 test matrix](../specs/12-maker-checker-iso-policy-acceptance.md) · [Executable Playwright test](../../frontend/e2e/integration/maker-checker.spec.ts) · [Unified real-service CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45615782554). Inspect independent actors, forbidden/self approval, rejected/stale proposals, fresh ISO decline and audit. Diagram abstracts gateway routing.

## 5. Recovery and reversal

![Java, Spring Boot, PostgreSQL and React technology architecture for bounded synthetic reversal](../architecture/spec09-reversal-technology-map.svg)

[View full-size reversal architecture](../architecture/spec09-reversal-technology-map.svg) · [Six recovery, trust-boundary and ISO replay diagrams](spec09-synthetic-reversal-recovery-walkthrough.md)

Use the [six illustrated recovery and confirmed-reversal demonstration diagrams](spec09-synthetic-reversal-recovery-walkthrough.md), [executable process tests](../../payment-integration-service/src/test/java/com/fraudengine/payment/authority/AuthorityProcessIntegrationTest.java) and [CI #1212](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069): seven authority tests and 138 payment tests at tested revision. Ordinary local startup does not configure independent authority. The hosted [real-service confirmed-reversal demonstration](spec09-synthetic-reversal-recovery-walkthrough.md#confirmed-reversal-demonstration-flow) and [verified React evidence](spec09-synthetic-reversal-recovery-walkthrough.md#recorded-rev-ui-acceptance--27-november-2026) show the approved original payment moving to dispense FAILED / reversal CONFIRMED without changing its original fraud evidence. Use disposable fixtures; TC-09-013 closed only for bounded synthetic scope.

[![Modernised recovery scenarios](evidence/visual/rendered-crash-windows.png)](spec09-synthetic-reversal-recovery-walkthrough.md#3-crash-windows-and-what-the-tests-distinguish)

Implemented recovery scenarios — REV-05/06, REV-07 and TC-09-013 PASS (bounded synthetic scope). This illustration is not a new test execution.

## 6. Operations and quality evidence

![Operational observability technology architecture: Spring Boot, Prometheus, Grafana and process-local payment metrics](../architecture/operational-observability-technology-map.svg)

[View full-size monitoring architecture](../architecture/operational-observability-technology-map.svg) · [Runbook and supported metrics](operational-runbook.md). The SVG depicts the earlier instrumentation boundary. OA-02 now implements an [opt-in private payment scrape](oa02-payment-prometheus-grafana-acceptance.md); the default scrape remains fraud-service only.

| Topic | Evidence | Boundary |
| --- | --- | --- |
| Monitoring | [Spec 13](../specs/13-atm-prometheus-grafana-acceptance.md), [Operational runbook](operational-runbook.md) | Default fraud scrape; opt-in OA-02 payment scrape |
| Tracing | [Spec 14](../specs/14-opentelemetry-structured-logging-acceptance.md) | Recorded scope |
| Performance | [Spec 15 report](spec15-performance-disposition-2026-11-25.md), [CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) | 1180 HTTP requests, p95 110 ms, p99 130 ms; not ISO TPS |
| Browser | [Spec 16](../specs/16-browserstack-compatibility-acceptance.md), [24/24 CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573) | Synthetic browser contracts |
| Catalogue | [Testing guide](README.md) | Case presence is not PASS |
| Screenshots | [Manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) | Binary delivery separate |

## 7. Acceptance and limitations

### Proposed AWS target — not deployed

![Proposed Amazon API Gateway, private Spring Boot services, Kafka, Redis and PostgreSQL architecture with technology icons](../architecture/aws-reference-technology-map.svg)

[View full-size proposed AWS architecture](../architecture/aws-reference-technology-map.svg) · [Architecture trade-offs and deployment prerequisites](../architecture/aws-production-reference.md). This is a future design; the deployed application remains the local synthetic lab.

[Current acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md). TC-09-014 remains open. Final checkout and release approval pending. No real issuer, physical ATM, settlement, production signing keys or deployed AWS stack. Record actual checkout SHA and observed results; historical evidence is not a fresh execution.
