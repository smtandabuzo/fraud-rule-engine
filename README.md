# Fraud Rule Engine

[![Java CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/ci.yml)

A Java/Spring Boot fraud decisioning service with persisted evaluations, a transactional Kafka outbox, configurable rules and authenticated retrieval APIs. An integrated **synthetic ATM engineering lab** models ISO 8583 authorization scenarios, ATM-specific fraud preflight, payment lifecycle evidence, and a React operations interface. It is a development and verification system—not a certified ATM switch or production banking deployment.

## Capabilities and boundaries

| Area | Implemented use | Boundary |
| --- | --- | --- |
| Core fraud engine | Categorized transaction assessment; weighted rule results, durable PostgreSQL evaluations and authenticated retrieval | Core evaluation records are separate from synthetic ATM payment history |
| Transactional outbox | Database transaction coupled to an event record and Kafka publication/recovery | At-least-once publication; consumers own downstream deduplication |
| ATM/ISO lab | Synthetic ISO `0200/0210` messages, preflight `ATM-V1` policy, approval/decline and payment lifecycle | No physical dispensing, live issuer connectivity or financial settlement |
| Operations UI | React payment history, fraud evidence, policy review, maker–checker governance and audit views | Local identity integration and scenario acceptance are not equivalent to production security certification |
| Observability | Actuator/Micrometer, OpenTelemetry traces, metrics, Grafana and JSON logs | Environment-specific verification is documented separately |

## Quick start — clean, isolated environment

Prerequisites: Git, Python 3, Docker Engine with Compose v2 and access to the container/image registries. Java 25 and Maven are required for host-side Maven builds, but not for the Docker-based bootstrap.

The following command creates new development credentials and a **new** isolated Compose environment. Do **not** run it against an existing project or retained database.

```bash
git clone https://github.com/smtandabuzo/fraud-rule-engine.git
cd fraud-rule-engine
test ! -e .env
python3 scripts/assessor-bootstrap.py
docker compose -f docker-compose.yml config --quiet
docker compose -f docker-compose.yml up -d --build --wait fraud-service api-gateway
curl -fsS http://127.0.0.1:8080/actuator/health
set -a
. ./.env
set +a
python3 scripts/submission-fraud-smoke.py
```

The two legacy script names remain unchanged for compatibility; they perform development bootstrap and a synthetic REST smoke test respectively. The smoke submits a categorized fraud evaluation, checks its persisted retrieval and negative-path responses, and exits nonzero on failure. The generated `.env` is gitignored and must not be printed, committed or shared.

**Existing local environment:** Do not regenerate credentials or run `docker compose down -v`. Follow the [deployment and retained-data guide](docs/DEPLOYMENT.md), which distinguishes first-time setup from starting previously provisioned services.

## Synthetic ATM transaction verification

The ATM integration uses a dedicated payment-demo PostgreSQL database and a loopback listener on port 19090. It calls the real ATM-specific fraud-preflight endpoint; this is distinct from the isolated Compose fixture that injects synthetic verdicts.

On an existing correctly provisioned development environment:

```bash
bash scripts/local-atm.sh verify
# Every transaction must use a NEW, unused 12-character synthetic RRN:
bash scripts/local-atm.sh run <UNUSED_12_CHAR_RRN> 00
bash scripts/local-atm.sh run-blocked <ANOTHER_UNUSED_RRN>
```

Open the React **ATM Transactions** view at `http://localhost:5173/#atm-transactions` when the UI is running, filter by RRN, and inspect persisted payment and separate fraud-evaluation evidence. Review [deployment prerequisites](docs/DEPLOYMENT.md) and [the local payment smoke procedure](docs/release/2026-11-20-local-smoke-runbook.md) first; do not assume a freshly bootstrapped core fraud service also provisions the complete ATM/UI lab.

## Build, tests and evidence

```bash
# Requires local Java/Maven and configured test infrastructure (including Docker/Testcontainers):
mvn verify -B --no-transfer-progress
```

The [test strategy and catalogue ownership](docs/testing/README.md) separates **BrowserStack Test Management** cases from executable Java/Playwright suites and GitHub Actions evidence. BrowserStack Test Management project: [Fraud Rule Engine — synthetic ATM](https://test-management.browserstack.com/projects/4364577). Case presence is not proof of an executed or passing test.

Synthetic ATM-preflight Locust benchmarks are only available in a dedicated, manually triggered **disposable GitHub Actions environment**. Do not direct load tests to retained local data. See [Spec 15 performance acceptance](docs/specs/15-atm-locust-performance-acceptance.md) and [recorded measurements](docs/submission/2026-11-20/10-spec15-recorded-performance-evidence.md).

## Engineering documentation

- [Documentation index](docs/README.md) — role-based navigation, canonical sources and historical evidence.
- [Runtime architecture and design](docs/DESIGN.md) — design evolution and component contracts. Historical sections are explicitly superseded by newer specifications where noted.
- [Deployment and local operation](docs/DEPLOYMENT.md) — environments, credentials, ISO integration, troubleshooting and safe recovery.
- [Test management and CI](docs/testing/README.md) — BrowserStack case IDs, executable suites, acceptance evidence and coverage limits.
- [AWS target architecture](docs/architecture/aws-production-reference.md) — **proposed** production design, security/resilience boundaries and gap assessment.
- [Architecture decision: cost-conscious hybrid](docs/ADR-006-hybrid-low-cost-hosting.md) — a different **proposed** demonstration-hosting direction, not an AWS deployment.
- [Historical engineering milestone evidence](docs/submission/2026-11-20/README.md) — point-in-time records kept for provenance; not current operating instructions.

## Status and production suitability

**Implemented does not mean production-ready.** The current repository is a runnable synthetic demonstration and engineering reference. Its tests establish only the scenarios and environments in which they executed.

- **Performance:** The defined isolated **10-user synthetic ATM fraud-preflight HTTP benchmark PASSED** on [GitHub run #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) (1,180 requests, 9.91 RPS, p95 110ms, p99 130ms, zero failures, monitoring PASS). This does **not** certify full ISO ATM transaction TPS or production capacity.
- **Browser compatibility:** Chrome platforms have recorded passing scenarios, while the last evidenced macOS/iOS Safari matrix failed. An unverified code correction is not a compatibility PASS.
- **Payment boundaries:** Synthetic messaging, simulated issuer decisions and incomplete dispense/reversal reconciliation must not be represented as production payment switching.
- **Cloud deployment:** Terraform/Kubernetes files exist; an AWS production deployment has **not** been verified. Security, data durability, secret management, recovery, scale and cost are outstanding implementation gates.

See the [test strategy](docs/testing/README.md), [Spec 15](docs/specs/15-atm-locust-performance-acceptance.md), [Spec 16](docs/specs/16-browserstack-compatibility-acceptance.md) and [production target](docs/architecture/aws-production-reference.md) for versioned evidence and scope.

This README is a current navigation and usage guide. Assessment-era commentary has been preserved in [the historical README archive](docs/archive/README-assessment-era-2026-11-25.md), not deleted.
