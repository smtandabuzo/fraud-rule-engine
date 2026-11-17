# Fraud Rule Engine — 20 November 2026 portfolio evidence index

**Purpose:** concise reviewer route through verified engineering claims for a **synthetic ATM payment/fraud-screening engineering lab**. This is not proof of live financial authorization, hardware integration, cloud staging or production certification.

## Engineering case study: authenticated, channel-aware fraud screening

**Problem and design:** an ATM `0200` request lacks the merchant data that the general fraud engine expects, so the current ATM V2 path uses a dedicated SYSTEM-authenticated `POST /api/v2/atm/assessments` and *directly* evaluates `AMOUNT_THRESHOLD`, `TIME_OF_DAY` and `COUNTRY_BLOCKLIST`. Missing rules/config or rule failure yield `UNAVAILABLE`; any triggered ATM rule yields `BLOCKED`. No fabricated merchant/MCC input. See [architecture/status](../CURRENT-IMPLEMENTATION-STATUS.md) and [focused fraud audit](2026-11-17-fraud-detection-readiness-audit.md).

**Verification:** [CI #753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816) real amount-rule threshold boundary; [CI #754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) exception-safe ATM decision; [CI #755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583) SYSTEM/role/input/correlation controller regressions. Operator observed actual authenticated ATM approval (RRN `SYN000000909`) and blocked country (RRN `SYN000000905`) with matching cross-service opaque UUID.

**Trade-off:** the general fraud engine offers nine rules and weighted `APPROVED`/`FLAGGED`/`BLOCKED`; the ATM-specific gate uses a deliberately narrower any-trigger-block decision and is not a full general fraud risk score.

## Engineering case study: reliable and idempotent synthetic payment lifecycle

**Problem and design:** ambiguous delivery, retry and process restart must not silently produce a different approval or corrupt a previously committed synthetic result. The payment lifecycle persists the original authorization in PostgreSQL and prevents conflicting same-identity requests from replaying an earlier approval. The code/test ledger distinguishes original ISO `0200/0210`, reversal message format `0420/0430`, synthetic dispense failure and durable pending reversal intent.

**Verification:** payment Java module **117/117 local PASS**; [CI #752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364), [Compose fixture smoke #45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324). Operator [TC-09-012](../specs/09-payment-lifecycle-test-cases.md) demonstrated ISO `91` on conflicting amount while original PostgreSQL record remained unchanged. [TC-09-013](../specs/09-payment-lifecycle-test-cases.md) demonstrates initial simulated dispense/pending reversal and recovery slices, **not closed end-to-end financial reversal**.

**Trade-off:** a durable state record and deterministic replay are different from exactly-once external side effects; any unmeasured issuer invocation count must remain a limitation. Full TC-09-013 and TC-09-014 remain open at the milestone.

## Engineering case study: safe local deployment, automated gates and traceability

**Problem and design:** local demonstrations need reproducible startup, isolated databases, protected credentials and reliable evidence rather than a claim that a CI badge proves deployment. A root Compose stack owns fraud-service and API gateway; separate Compose owns payment-demo PostgreSQL; a host-JVM payment listener binds loopback port 19090, and `scripts/local-atm.sh` runs a bounded smoke and cleans up only its own process.

**Verification:** [DEPLOYMENT.md](../DEPLOYMENT.md) is the canonical startup/health/rollback entry point; [real-service log guide](2026-11-17-start-test-and-log-guide.md) explains matching opaque UUID correlation across payment/fraud-service. Java CI and isolated Compose fixture CI passed at explicitly recorded source SHAs. The protected `.local/atm-secrets.env` is mode 0600, retained locally, never published. Installed reversal/payment schema constraints were operator checked without resetting the persisted volume.

**Trade-off:** the isolated CI fixture uses injected fraud outcomes and proves *payment behavior*, while the operator's separate live fraud service proves *cross-service integration*. A matching UUID establishes application correlation; it does not prove end-to-end OpenTelemetry span parentage. AWS staging, hardened container service, dashboards and performance soak remain future work.

## Quick review route

| Topic | Source |
| --- | --- |
| Architecture and capability boundaries | [Current status](../CURRENT-IMPLEMENTATION-STATUS.md), [README](../../README.md) |
| Live startup, health, credential protection and rollback | [Deployment](../DEPLOYMENT.md) |
| Fraud rules, configs and evidence gaps | [Fraud audit](2026-11-17-fraud-detection-readiness-audit.md), [baseline spec](../specs/00-fraud-rules-and-scoring.md) |
| Payment/replay/reversal acceptance | [Spec 09 cases](../specs/09-payment-lifecycle-test-cases.md), [evidence ledger](../specs/09-payment-lifecycle-test-evidence.md) |
| CI and release checks | [Release blockers/evidence](2026-11-20-release-blockers.md), [20 Nov gates](2026-11-20-staging-gates.md) |
| Source/provenance | [Draft PR #6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6); keep owner review and release SHA explicit |

## Release claim boundaries

**Supported:** portfolio-grade *local synthetic* end-to-end ATM/fraud demonstration with reproducible documentation, significant automated coverage, persisted state and traceable tests.

**Do not claim:** actual cash dispensing, external issuer settlement, immutable production deployment, cloud staging, all nine fraud rules executed on ATM V2, completed Kafka/outbox/Redis operational proof, full Spec 10 data protection, fully closed Spec 09 reversal effects, or measured p95/p99 until respective evidence exists.

**Next owner decision:** inspect current draft PR, select/freeze reviewed source SHA, reconcile remaining TC-09-013/014 scope and approve the 20 November local demonstration. No automatic PR merge or destructive deployment action.
