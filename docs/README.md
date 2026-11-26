# Fraud Rule Engine — documentation index

This index routes different readers to the **current procedures** and separates implementation contracts from historical checkpoints. The [root README](../README.md) is the starting point.

## Choose a workflow

| Reader / task | Current entry point | Further detail |
| --- | --- | --- |
| System exploration | [Illustrated walkthrough](testing/system-walkthrough.md) | [Acceptance matrix](submission/2026-11-20/11-current-acceptance-matrix.md) |
| Developer: build and run core service | [Quick start](../README.md#getting-started) | [Architecture](DESIGN.md), [API/BFF contracts](specs/00-api-and-bff-contracts.md) |
| Developer: work on fraud rules and outbox | [Rule specification](specs/00-fraud-rules-and-scoring.md) | [Transactional outbox](specs/05-transactional-outbox.md), [event contracts](specs/00-avro-and-events.md) |
| QA: plan and execute tests | [Test strategy](testing/README.md) | [BrowserStack Test Management](https://test-management.browserstack.com/projects/4364577), [Spec 15](specs/15-atm-locust-performance-acceptance.md), [Spec 16](specs/16-browserstack-compatibility-acceptance.md) |
| ATM integration tester | [Deployment and verification](DEPLOYMENT.md) | [Payment smoke runbook](release/2026-11-20-local-smoke-runbook.md), [ATM simulator](specs/08-headless-atm-simulator.md) |
| Operations / SRE | [Deployment and safety](DEPLOYMENT.md) | [Outbox runbook](specs/05-outbox-operations-runbook.md), [monitoring Spec 13](specs/13-atm-prometheus-grafana-acceptance.md), [tracing Spec 14](specs/14-opentelemetry-structured-logging-acceptance.md) |
| Security reviewer | [Sensitive data protections](specs/10-sensitive-data-protection-and-obfuscation.md) | [Maker–checker](specs/12-maker-checker-iso-policy-acceptance.md), [AWS target security](architecture/aws-production-reference.md) |
| Architect / platform engineer | [AWS production reference](architecture/aws-production-reference.md) | [Existing deployment blockers](specs/17-aws-kubernetes-readiness-audit.md), [cost-conscious hybrid ADR-006](ADR-006-hybrid-low-cost-hosting.md) |
| Historical milestone / provenance reviewer | [November milestone archive](submission/2026-11-20/README.md) | [Older planning checkpoints](planning/), [release snapshots](release/) |

## Ownership of documentation and evidence

| Information | Canonical location | What stays in GitHub |
| --- | --- | --- |
| Manual and automated **test case catalogue** | [BrowserStack Test Management project](https://test-management.browserstack.com/projects/4364577) | Test strategy, executable tests, stable ID mapping and historical CSV snapshots for recovery/provenance |
| Executable Java, BFF, UI and integration tests | GitHub source tree | Code, fixtures, deterministic assertions and scripts |
| Execution status, commit SHA, logs and artifacts | GitHub Actions / BrowserStack test executions | Evidence references and any intentionally preserved CSV results |
| Intended behaviour and architecture decisions | Versioned specs and ADRs | Requirements, rationale, trade-offs, API/event contracts (not duplicate test-case tables) |
| Operational procedures | [Deployment guide](DEPLOYMENT.md) | Start/stop, troubleshooting, recovery, safe data handling |
| Proposed infrastructure | [AWS target design](architecture/aws-production-reference.md) | Explicitly marked unimplemented design and readiness gaps |

### BrowserStack import and reconciliation

- [Import and provenance](browserstack-import/README.md): original import CSV snapshots, which are **not** live editable catalogues after import.
- [Six overlapping PW case IDs](browserstack-import/SPEC16_DUPLICATE_RECONCILIATION.md): retain original automated cases; archive imported copies only after reviewing metadata, execution links and unique acceptance details.
- [Read-only API bridge](browserstack-import/READ_ONLY_BRIDGE.md): manual inventory verification without editing cases.

**Snapshot as of 24 November 2026:** a read-only API inventory counted 253 active cases, including 226 backend, 21 imported browser/maker–checker, and six prior automated cases. Six PW source IDs overlap; no archive has been verified. An import is not a passing run, and there is no general conversion of every backend test to a remote-browser test.

## Historical status and archival policy

Specifications and evidence ledgers remain version-controlled to document how the system evolved. Some older files describe planned work that was subsequently implemented; prefer the current source and the latest linked execution evidence when making present-tense claims. A historical failure remains historically true even if later corrected.

The previous assessor-oriented [root README](archive/README-assessment-era-2026-11-25.md) and [documentation index](archive/docs-index-assessment-era-2026-11-25.md) are retained for provenance; they are **not** alternate current entry points. The previous [implementation status checkpoint](CURRENT-IMPLEMENTATION-STATUS.md) was written on 18 November and should not be treated as a live status dashboard.

**Maintenance rule:** Each new capability should update its primary spec/ADR and the relevant user procedure, then link to evidence. Do not append dated copies of the same instructions to the root README. Do not remove historical test/evidence files until the contents and external BrowserStack mapping have been verified.
