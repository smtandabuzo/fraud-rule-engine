# Fraud Rule Engine

[![Java CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/ci.yml)

A fraud evaluation system developed using Java and Spring Boot. The application evaluates transactions against configurable fraud rules, assesses transaction risk, and records decisions together with the rules and conditions that influenced each outcome. It exposes authenticated REST APIs and supports reliable event publishing through Kafka.

The application includes a synthetic ATM integration using ISO 8583 messages to demonstrate fraud evaluation within a payment authorization workflow.

A React web application provides an interface for configuring fraud rules, managing changes through maker–checker approval, reviewing transaction history, inspecting fraud evaluation results and viewing audit records.

The ATM integration uses synthetic transactions and simulated payment processing. It does not connect to physical ATMs, card networks or external issuers, and does not perform cash dispensing or financial settlement.

**Start here:** [Submission guide and evidence map](docs/testing/assessor-submission-2026-11-30.md). The frozen application baseline is `1a6a4c093d464366347fa45592e0792a8d9c2e4a`, with [successful main CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46430724556). Historical browser, performance and recovery evidence retains its original tested revision.

## Contents

A quick navigation guide for first-time readers, assessors and contributors. Begin with the [illustrated walkthrough](#system-walkthrough), or use the section relevant to your task.

| Explore | Section | What you will find |
| :--- | :--- | :--- |
| **Orientation** | [System walkthrough](#system-walkthrough) · [What the application does](#what-the-application-does) | Core fraud, synthetic ATM scope and the recommended reading path |
| **Architecture** | [System architecture](#architecture) · [Technology stack](#technology-stack) | Existing implementation diagrams and a [technology-icon diagram gallery](#architecture-gallery) |
| **Engineering** | [Development approach](#development-approach) · [Repository structure](#repository-structure) | Specifications, quality gates and module responsibilities |
| **Run locally** | [Getting started](#getting-started) · [End-to-end testing](#end-to-end-testing) | Safe startup, live fraud decisions, synthetic ISO and React journeys |
| **Payment recovery** | [Payment reversal and recovery](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md) | Synthetic ISO reversal, signed authority evidence, JVM crash recovery and safe replay |
| **Verification** | [Automated testing and test management](#automated-testing-and-test-management) · [CI workflows](#ci-workflows-and-verification-responsibilities) | Configured GitHub Actions, execution evidence, BrowserStack and performance results |
| **Operations** | [Operations and observability](#operations-and-observability) | Prometheus, Grafana, tracing and documented limitations |
| **Assurance** | [Security and deployment considerations](#security-and-deployment-considerations) · [Scope not covered](#scope-not-covered) · [Further documentation](#further-documentation) | Explicit boundaries, proposed AWS design and deeper reference material |

<br>


## System walkthrough

**First-time route:** [Illustrated system walkthrough](docs/testing/system-walkthrough.md) → [Current engineering acceptance](docs/testing/current-acceptance.md) → [Assessor reproducibility checklist](docs/testing/assessor-reproducibility-checklist.md).

The walkthrough connects core fraud assessment, synthetic ATM transactions, maker–checker policy governance, signed-authority recovery, monitoring and quality evidence. TC-09-013 is closed only for its bounded synthetic recovery scope; TC-09-014 remains partially complete, with outstanding operational requirements deferred. Formal release approval is tracked separately. AWS is a proposed architecture, **not a deployed environment**.

<br>


## What the application does

<br>

### Fraud evaluation

The core service accepts categorized transaction assessments over REST and consumes event-driven transaction inputs. It evaluates configured rules, produces a decision and per-rule outcomes, persists the assessment in PostgreSQL, and exposes authenticated retrieval and reporting endpoints. Configurable weights and rule parameters support risk-oriented decisions; transaction and evaluation IDs allow traceability.

The **transactional outbox** commits a fraud evaluation and its pending event in one database transaction. A publisher delivers outbox records to Kafka with recovery and replay protection. Publication is **at least once**: downstream consumers remain responsible for deduplication and idempotent processing.

<br>


### Synthetic ATM payments

The ATM extension models a separate payment flow using synthetic ISO 8583 messages. A headless client submits a framed `0200` request to a loopback-only Java listener; the payment integration calls the live authenticated **ATM-V1 fraud-preflight API** through the gateway, produces a synthetic `0210` response, and persists the payment lifecycle and associated fraud evaluation in a **separate payment-demo database**.

ATM-V1 currently evaluates:

| ATM fraud rule | Purpose |
| --- | --- |
| `AMOUNT_THRESHOLD` | Check the configured amount threshold |
| `TIME_OF_DAY` | Apply configured time-of-day restrictions |
| `COUNTRY_BLOCKLIST` | Block configured terminal countries (the synthetic NG fixture exercises this rule) |

An approved policy assessment can proceed through the simulated authorization flow; a blocked assessment results in a synthetic decline. Missing required policy or unavailable fraud dependencies do **not** silently become approvals. Transaction identity conflicts, replay behaviour and selected dispense/reversal recovery states can be exercised separately.

**Important data distinction:** the core fraud engine writes `fraud_evaluations`; the ATM payment integration writes `payment_demo.payment_lifecycle` and related `payment_atm_fraud_evidence`. These are different domain records and different UI views.

<br>


### Fraud operations interface

Existing rule parameters can be changed through independent maker–checker approval without redeployment.

The React application is served behind an Express **backend-for-frontend (BFF)**. Development authentication uses Keycloak (OIDC) with role-based permissions and Redis-backed sessions. The UI includes:

- **Core evaluations:** find a newly created fraud assessment by evaluation UUID and inspect its decision and evaluated rules.
- **ATM transactions (live):** filter payment history by RRN, open a payment, and inspect its persisted authorization, issuer-response field, fraud verdict, correlation ID and actual rule outcomes.
- **ATM fraud controls:** inspect effective policy configuration and proposed changes.
- **Maker–checker approvals:** separate proposal and approval privileges; rejected, stale or unauthorized proposals must not change the effective policy.
- **Audit and monitoring views:** trace supported administrative, access and policy activity to retained evidence.

The payment-history API is **read-only** and is attached to the BFF only when the opt-in ATM history Compose overlay is used.

<br>


## Architecture

<br>

### Major components and data flow

![Fraud Rule Engine architecture showing React, Spring Cloud Gateway, Spring Boot fraud service, Keycloak, Java ATM integration, PostgreSQL, Redis, Kafka, OpenTelemetry, Jaeger, Prometheus, and Grafana technology icons](docs/architecture/fraud-rule-engine-technology-architecture.svg)

[View full-size technology architecture SVG](docs/architecture/fraud-rule-engine-technology-architecture.svg) · [Icon sources and attribution](docs/architecture/architecture-icon-sources.md)

<br>


### Gateway architecture — current and proposed

The running local application uses **Spring Cloud Gateway** with Spring WebFlux, Redis-backed rate limiting and Resilience4j circuit-breaker protection. **Amazon API Gateway is a proposed production edge**, not an installed replacement.

![Side-by-side architecture: current REST client to Spring Cloud Gateway and Spring Boot fraud service, compared with proposed Amazon API Gateway, VPC Link, internal ALB, Spring Cloud Gateway and private fraud service.](docs/architecture/gateway-current-vs-aws.svg)

[View full-size flow diagram](docs/architecture/gateway-current-vs-aws.svg)

The transitional design keeps existing Spring gateway routing, authentication integration, circuit breakers and rate limiting until equivalent responsibilities have been tested elsewhere. The [gateway modernization decision](docs/architecture/aws-production-reference.md#21-gateway-modernization-gap--current-vs-proposed) compares AWS HTTP API and REST API features. The production diagram is a **target design, not a deployed AWS environment**.

<br>


### Core evaluation path — from decision to event

![Core fraud evaluation: REST client, Spring Cloud Gateway, Spring Boot rules, PostgreSQL atomic evaluation and outbox, at-least-once Kafka publication, and authenticated React retrieval through Express BFF.](docs/architecture/core-fraud-evaluation-flow.svg)

[View full-size flow diagram](docs/architecture/core-fraud-evaluation-flow.svg)

A core assessment returns an explainable fraud decision. PostgreSQL stores the evaluation and outbox record in the same transaction; the publisher later sends events to Kafka. The **React Evaluations** view retrieves the persisted evaluation through the authenticated BFF and gateway using the evaluation UUID. Kafka delivery is at least once, so consumers own downstream deduplication.

<br>


### ATM transaction path — ISO request to live React history

![Synthetic ATM integration: ISO 0200, Java loopback listener, Spring gateway and ATM-V1 rules, separately persisted PostgreSQL fraud evidence, Java history API, Express BFF and React ATM Transactions.](docs/architecture/synthetic-atm-transaction-flow.svg)

[View full-size flow diagram](docs/architecture/synthetic-atm-transaction-flow.svg)

A synthetic ISO `0200` request invokes `POST /api/v2/atm/assessments` through the real gateway, producing an ATM-V1 decision before the Java payment listener returns a simulated `0210`. The payment lifecycle and separately linked fraud evidence are persisted in the **payment-demo** PostgreSQL database. The read-only history API exposes them to **React ATM Transactions** through the authenticated BFF. This is a synthetic payment workflow—not cash dispensing, settlement or issuer-network connectivity.

The gateway, fraud service and UI run in the primary Compose stack. The payment-demo database and private history API use a **separate Compose project and network**; `docker-compose.atm-live-ui.yml` connects the frontend to that network. A deterministic payment-fixture smoke test exists too, but **it injects a verdict rather than calling the live fraud service** and must not be confused with the end-to-end ATM path.

For design details, security decisions, event contracts and the proposed AWS production deployment, see [System Design](docs/DESIGN.md) and [AWS Production Reference Architecture](docs/architecture/aws-production-reference.md).

<br>


## Architecture gallery

These technology-icon overviews are embedded in their detailed guides. Use the previews to find the relevant architecture quickly; the accompanying Mermaid diagrams document the individual recovery, lifecycle and interaction steps.

| Preview | Explore the detailed architecture |
| :--- | :--- |
| <a href="docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md"><img src="docs/architecture/spec09-reversal-technology-map.svg" width="350" alt="Java, Spring Boot, PostgreSQL and React diagram for bounded synthetic reversal and independent authority"></a> | **[Synthetic ATM reversal and recovery](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md)** — independent authority, Ed25519 receipt verification, durable payment evidence, JVM crashes, correlated ISO `0430` replay and authenticated React read-back. **Synthetic test fixtures only.** |
| <a href="docs/testing/operational-runbook.md"><img src="docs/architecture/operational-observability-technology-map.svg" width="350" alt="Spring Boot, Prometheus, Grafana, Java and OpenTelemetry operational monitoring architecture"></a> | **[Operational monitoring and diagnostics](docs/testing/operational-runbook.md)** — implemented fraud-service scrape and dashboards plus [opt-in private payment telemetry (OA-02)](docs/testing/oa02-payment-prometheus-grafana-acceptance.md). |
| <a href="docs/architecture/aws-production-reference.md"><img src="docs/architecture/aws-reference-technology-map.svg" width="350" alt="Proposed AWS architecture using Amazon API Gateway, Spring Boot, PostgreSQL, Redis, Kafka and OpenTelemetry icons"></a> | **[AWS production reference](docs/architecture/aws-production-reference.md)** — proposed API Gateway → VPC Link → internal ALB → retained Spring Gateway, private workloads and managed data services. **Not deployed.** |

[Open the full illustrated system walkthrough](docs/testing/system-walkthrough.md) · [View technology-icon sources](docs/architecture/architecture-icon-sources.md)

<br>


## Technology stack

| Area | Technologies |
| --- | --- |
| Backend | Java 25, Spring Boot, Spring Security, JPA/Hibernate, Maven |
| APIs and payments | REST/JSON, API Gateway, synthetic ISO 8583 `0200/0210`, TCP framing |
| Messaging | Apache Kafka (KRaft), Schema Registry, Avro, transactional outbox |
| Persistence and cache | PostgreSQL 16, Redis 7 |
| Frontend / BFF | React 19, TypeScript, Vite, Node.js, Express |
| Identity and authorization | Keycloak OIDC, API keys, role-based access, maker–checker rules |
| Observability | Spring Actuator, Micrometer, Prometheus, Grafana, OpenTelemetry, Jaeger, structured logs |
| Testing | JUnit, Mockito, Testcontainers, Vitest, Playwright, BrowserStack, Locust |
| Delivery / infrastructure | Docker, Docker Compose, GitHub Actions; Terraform and Kubernetes/EKS reference assets |

<br>


## Development approach

Feature specifications define requirements, design constraints and acceptance criteria. Test cases are referenced in BrowserStack Test Management using stable source identifiers. Implementation and verification proceed through focused changes, automated tests and CI; unmet criteria are investigated and retested. Outstanding requirements remain recorded.

![Spec-driven engineering delivery lifecycle with Java, JUnit, GitHub Actions, and GitHub technology icons; from requirements and acceptance criteria to executable checks, review, evidence and merge](docs/architecture/spec-driven-development-lifecycle.svg)

[View the full-size development lifecycle diagram](docs/architecture/spec-driven-development-lifecycle.svg) · [Quality gates](docs/specs/04-spec-driven-development-quality-gates.md)

The diagram separates **test-case definitions** in BrowserStack Test Management from **actual test execution** (JUnit, integration tests and Playwright) and the **GitHub Actions CI evidence**. Failed criteria return to investigation and retesting; a skipped job is not a passing test.

| Example | Requirement and verification |
| --- | --- |
| [Spec 05](docs/specs/05-transactional-outbox.md) | Reliable fraud event publication; persistence and delivery tests |
| [Spec 09](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md) | Payment integrity and recovery; independent JVM and PostgreSQL tests |
| [Spec 12](docs/specs/12-maker-checker-iso-policy-acceptance.md) | Independent approval; authenticated browser and fresh ISO tests |
| [Spec 15](docs/testing/spec15-performance-disposition-2026-11-25.md) | Fraud preflight performance; Locust and resource gates |

See [quality gates](docs/specs/04-spec-driven-development-quality-gates.md), [engineering evidence](docs/testing/engineering-evidence.md) and [technology coverage](docs/testing/technology-coverage.md).

<br>


## Repository structure

| Path | Responsibility |
| --- | --- |
| `fraud-service/` | Fraud rules, ATM preflight, authentication, persistence and outbox |
| `api-gateway/` | External routing, resilience and rate limiting |
| `payment-integration-service/` | Synthetic ISO listener/client, payment lifecycle and read-only history API |
| `transaction-service/` | Event-driven transaction producer/integration components |
| `fraud-common/`, `schemas/` | Shared contracts, event/schema definitions |
| `frontend/` | React application, Express BFF, Keycloak fixtures and browser tests |
| `docker/`, `docker-compose*.yml` | Local dependencies, telemetry and opt-in runtime overlays |
| `load-tests/` | Isolated ATM fraud-preflight performance workload and evaluation |
| `scripts/` | Credential-safe local bootstrapping, ATM transaction runners and smoke tests |
| `docs/` | Architecture, specifications, operations, security, tests and reference designs |

<br>


## Getting started

<br>

### Prerequisites

- **Git**, **Python 3**, **Bash**, Docker Engine / compatible container runtime with **Docker Compose v2**.
- **Java 25** and **Maven** for host-side payment integration and full Java test runs.
- Enough local resources to run PostgreSQL, Redis, Kafka, Schema Registry, Keycloak, Java services and optional observability containers.
- Ports **8080** (gateway), **5173** (UI), **8180** (Keycloak), **5434** (payment-demo DB) and **19090** (temporary ATM listener) available when their components are used.

The examples assume a **fresh, isolated development checkout** with empty databases and no competing Compose stack. The primary Compose file uses a fixed development subnet and several published ports; do not run a second instance against existing containers or volumes.

<br>


### 1. Start the core fraud engine

```bash
git clone https://github.com/smtandabuzo/fraud-rule-engine.git
cd fraud-rule-engine

# Fresh checkout only; refuses to replace an existing .env.
test ! -e .env
python3 scripts/assessor-bootstrap.py
```

**Choose your path before starting containers:** For a **core fraud-only evaluation**, proceed with the commands below. For the **full ATM-to-UI journey**, first perform the fresh SYSTEM/payment credential preparation in [step 4](#4-enable-the-separate-synthetic-atmpayment-history-environment), then return here to start the services. The SYSTEM key must be available on the **first** fraud-service database initialization.

```bash
docker compose -f docker-compose.yml config --quiet
docker compose -f docker-compose.yml up -d --build --wait fraud-service api-gateway

curl -fsS http://127.0.0.1:8080/actuator/health
```

The bootstrap creates a private, gitignored `.env` containing development-only database, Kafka and core API credentials. Its legacy filename is retained for compatibility. **Do not re-run it on an initialized database.**

<br>


### 2. Verify core fraud assessment and retrieval

```bash
set -a
source .env
set +a
python3 scripts/submission-fraud-smoke.py
```

The smoke script checks the actual running fraud API: categorized assessment, durable retrieval and listing, and negative paths for missing authentication, duplicate transactions and malformed input. It prints safe synthetic IDs including `ASSESSOR_EVALUATION_ID=<UUID>` (a legacy output name); **keep the evaluation UUID** for the UI check below.

Expected successful outcome: a created evaluation can be retrieved with its decision and rule outcomes. This is a **core fraud transaction**, not an ISO ATM payment.

<br>


### 3. Start the operations UI

```bash
docker compose -f docker-compose.yml up -d --build --wait keycloak frontend
curl -fsS http://127.0.0.1:5173/healthz
```

Open **http://localhost:5173**. The local Keycloak realm is `fraud-local`, imported from `frontend/keycloak/`. For the isolated development realm, sign in as `local-admin` with the seeded password `local-only-password` (as configured in the local Keycloak Compose service). These are **development-only fixture credentials**; never use them in a shared or production deployment.

#### Assessor login — local Keycloak

After starting the local services, open the React application at **http://localhost:5173** to exercise OIDC login. For direct Keycloak administration in the disposable local lab, open **http://localhost:8180/admin/** and use the bootstrap administrator `local-admin` / `local-only-password` in the master realm. The application uses the separate `fraud-local` realm. Do not use the master administrator as a substitute for the application's independent maker and checker identities.

| Local application identity | Purpose | Fixture password |
| --- | --- | --- |
| `local-admin` | SSO_Admin | `local-only-password` |
| `local-approver` | SSO_Admin | `local-only-password` |
| `local-editor` | SSO_Editor | `local-only-password` |
| `local-user` | User | `local-only-password` |

These accounts are seeded fixtures for a fresh isolated lab; existing realm passwords may differ. Sign out between maker and checker sessions. Do not expose this development realm to the internet or reset an existing realm to recover fixture credentials.


Navigate to **Evaluations**, choose **Refresh core results**, then **Find evaluation by ID** using the `ASSESSOR_EVALUATION_ID` from the smoke test. Compare the UUID, transaction ID, decision and rule results with the API response. Searching an ATM RRN in this view will not find an ISO payment.

<br>


### 4. Enable the separate synthetic ATM/payment-history environment

The following is an **additional setup for a new lab**, not a restart procedure for an existing retained database. The ATM adapter requires a dedicated SYSTEM API key registered at initial fraud-service seeding and its own payment-demo PostgreSQL credential. If the fraud-service database is already populated, **do not introduce a new environment key and assume it rotates the persisted registration**. Follow the [Existing credential troubleshooting](docs/release/2026-11-17-local-atm-credentials.md) for an existing installation.

For a **brand-new full-stack setup**, perform the following **after creating `.env` in step 1, but before running the first `docker compose up`**. Use only if both the core fraud database and payment-demo database are empty. This is a one-time interactive operation:

```bash
# Confirm FRESH only when the fraud API-key database is truly EMPTY.
python3 scripts/local-secrets.py bootstrap --fresh-system-key
# Supply a new payment-demo PostgreSQL password when prompted.

# Copy the freshly generated SYSTEM key into the existing private .env
# WITHOUT displaying it; create an independent private BFF session secret.
python3 - <<'PY'
from pathlib import Path
import os
import secrets
import shlex
import stat

env = Path(".env")
store = Path(".local/atm-secrets.env")
assert env.is_file() and store.is_file()
assert not env.is_symlink() and not store.is_symlink()
assert stat.S_IMODE(env.stat().st_mode) == 0o600
assert stat.S_IMODE(store.stat().st_mode) == 0o600

lines = store.read_text().splitlines()
matches = [shlex.split(line.partition("=")[2])[0]
           for line in lines if line.startswith("API_KEY_PAYMENT_GATEWAY=")]
assert len(matches) == 1
existing = env.read_text()
assert not any(line.startswith(("API_KEY_PAYMENT_GATEWAY=", "SESSION_SECRET="))
               for line in existing.splitlines())

with env.open("a") as out:
    out.write("API_KEY_PAYMENT_GATEWAY=" + matches[0] + "\n")
    out.write("SESSION_SECRET=" + secrets.token_urlsafe(48) + "\n")
os.chmod(env, 0o600)
print("Private development API and session secrets configured; no values displayed.")
PY

# Provision a separate secret used by the read-only payment history adapter.
python3 scripts/setup-atm-live-history.py
```

Now return to **step 1** and start `fraud-service` and `api-gateway`. The first database initialization can seed the registered SYSTEM key. Then continue with the payment and UI services below. **Never run this fresh-credential sequence on an existing initialized database**; retain the registered credentials and database state instead.

The BFF/history integration requires the private `SESSION_SECRET` and `PAYMENT_HISTORY_API_TOKEN` values created above. The `setup-atm-live-history.py` helper refuses to replace an existing history token. Do not use Compose's development default session secret for environments shared beyond the lab.

With credentials provisioned and both Compose files available:

```bash
# Shell-local variables only; do not print protected secrets.
set -a
source .env
source .local/atm-secrets.env
set +a

# The payment Compose file creates the external network referenced by the UI overlay.
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
docker compose -f docker-compose.payment-demo.yml up -d --build --wait payment-history-api

# The frontend now joins both its root network and payment-history network.
docker compose -f docker-compose.yml -f docker-compose.atm-live-ui.yml \
  up -d --build --wait fraud-service api-gateway keycloak frontend

# Compile the local host-JVM payment integration.
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress

curl -fsS http://127.0.0.1:5173/healthz
bash scripts/local-atm.sh verify
bash scripts/local-atm.sh verify-blocked
```

The `verify` checks call the **real ATM-V1 fraud endpoint** with the registered SYSTEM identity. If they return 401 or report missing credentials, verify the stored SYSTEM credential; do **not** reset a persisted database or regenerate credentials to bypass registration.

**Existing development environment:** Start only missing services, retain `.env` and `.local/atm-secrets.env`, and follow the non-destructive [Deployment Guide](docs/DEPLOYMENT.md). Never use `docker compose down -v` on retained data.

<br>


## End-to-end testing

The two primary user journeys below use **real running services and durable records**, not mocked React fixtures.

<br>


### Journey A — REST fraud assessment → database → React

1. Run `python3 scripts/submission-fraud-smoke.py` with the provisioned core API key loaded as shown above.
2. Record its printed `ASSESSOR_EVALUATION_ID`.
3. Sign in to the UI, open **Evaluations**, refresh core results and search that exact UUID.
4. Confirm the decision, transaction identity, risk/rule details and authenticated retrieval match the smoke output.

**Success condition:** the result returned by the API is the same core persisted evaluation displayed in React.

<br>


### Journey B — synthetic ISO ATM transaction → fraud policy → PostgreSQL → React

Use the **live ATM history overlay** from Getting started step 4. Every `run` command requires a **new, never-used 12-character alphanumeric RRN**. Reusing an existing identity intentionally exercises replay/idempotency rather than creating a fresh assessment.

```bash
# First verify the actual provisioned SYSTEM key and expected policy.
bash scripts/local-atm.sh verify
bash scripts/local-atm.sh verify-blocked

# Example RRNs are synthetic; replace them if previously used in this DB.
bash scripts/local-atm.sh run DEMO00000001 00
bash scripts/local-atm.sh run-blocked DEMO00000002
```

The one-shot script starts and stops only its own loopback payment listener. In the UI, open **ATM transactions (live)** at **http://localhost:5173/#atm-transactions**, filter by each RRN and choose **View details**.

| Check | Approved transaction | Country-blocked transaction |
| --- | --- | --- |
| Synthetic ISO reply | `0210/00` | `0210/05` |
| Persisted authorization | `APPROVED` | `DECLINED` |
| Persisted issuer-response field | `00` | May be absent because issuer processing was not reached |
| Fraud evaluation | `ATM-V1 APPROVED` | `ATM-V1 BLOCKED` |
| Rule evidence | Only rules actually evaluated; expected nontriggered values | `COUNTRY_BLOCKLIST` triggered; no invented outcomes for skipped rules |
| Cross-system match | RRN, payment UUID and fraud correlation ID | Distinct RRN, payment UUID and correlation ID |

The ISO response code, persisted issuer-response value and fraud decision are **different fields**. The blocked case's `0210/05` does **not** mean an issuer `05` was necessarily persisted.

For stronger verification, cross-check the read-only payment/evidence join and the fraud-service log with the **same correlation UUID** using [Deployment Guide](docs/DEPLOYMENT.md) and the [local acceptance procedure](docs/submission/2026-11-20/09-operator-acceptance-2026-11-23-atm-history.md). Do not paste unredacted logs or connection credentials.

<br>


### Negative and recovery scenarios

For independent authority and forced JVM recovery, use the [illustrated recovery walkthrough](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md) with disposable fixtures, not the ordinary local listener.

#### Approved payment → confirmed reversal → React (isolated, reproducible)

**Use the existing hosted integration, not `local-atm.sh run-dispense-recovery`.** The local command stages a failed dispense and a **pending** intent; it does *not* create the independently confirmed reversal displayed in React. The end-to-end confirmed path is available in a **fresh, disposable GitHub Actions runner**; the ordinary retained local database is not wired to this opt-in authority path.

1. Open [Real Playwright E2E — Keycloak, ATM and maker–checker](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/playwright-real-integration.yml) → **Run workflow** → select the reviewed branch and dispatch (requires permission to run Actions). Record the exact run and checkout SHA. Alternatively, inspect the already successful [historical hosted run #45975479332](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332), without claiming it tested your current checkout.
2. In the workflow, **Real Keycloak + real Express BFF + persisted core and ATM acceptance** creates the original synthetic approved payment. **Confirm and replay original synthetic reversal against shared payment DB** runs the focused `confirmedReversalForHostedReactDemo` test with `REVERSAL_UI_DEMO=true`, verifies signed independent-authority evidence, committed `CONFIRMED` status and correlated `0430/00`, and writes a bounded `REV-UI PASS RRN=...` record.
3. **Verify confirmed reversal in authenticated React** runs Playwright `--grep 'REV-UI'` against the **same isolated payment database**. It finds the payment by its synthetic RRN and checks the original authorization remains `APPROVED` / issuer `00`, dispense is `FAILED`, reversal is `CONFIRMED`, and original fraud evidence remains associated.
4. Download **confirmed-reversal-evidence** from that successful run's **Artifacts**. Compare `backend.txt` with `original-approved.png`, `confirmed-row.png` and `confirmed-details.png`; capture the workflow run, checkout SHA, RRN and outcome. The original verified [artifact #15187446931](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931) is a reference example; artifact availability may expire.
5. For deliberate JVM termination and lost-acknowledgement recovery, use [Spec 09's disposable Maven/Testcontainers procedures](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md#5-reproduce-using-disposable-docker-and-maven), not a destructive experiment in the persistent local assessor database.

**Evidence boundary:** The authenticated React view demonstrates projected payment history, not a signed-receipt viewer or raw ISO trace. Correlated `0430/00`, receipt verification, replay stability and authority-effect uniqueness are asserted in backend tests and recorded evidence. No physical dispense or financial settlement takes place.


| Scenario | Entry point | Main assertion |
| --- | --- | --- |
| Conflicting transaction identity | `bash scripts/local-atm.sh run-conflict <NEW_RRN>` | Different amount against same transaction identity does not overwrite the original record |
| Simulated dispense failure | `bash scripts/local-atm.sh run-dispense-recovery <NEW_RRN>` | Durable failed-dispense and pending reversal intent; **does not issue an actual financial reversal** |
| Confirmed synthetic reversal | [Disposable authority tests and React verification boundary](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md#7-confirmed-reversal-and-react-verification) | Correlated 0430/00, durable CONFIRMED and stable replay; [hosted React verification PASS at recorded CI revision](docs/testing/spec09-synthetic-reversal-recovery-walkthrough.md#recorded-rev-ui-acceptance--27-november-2026) |
| Fraud-service unavailable | `run-unavailable`, **only with explicit isolated-environment opt-in** | Fail-closed / unavailable rather than fabricated approval |
| Historical payment without fraud evidence | Browser and integration acceptance fixtures | UI displays `UNAVAILABLE`, not an inferred approval |
| Policy changes and maker–checker controls | Authenticated UI and isolated integration tests | Independent identities, authorization, audit and stale-proposal rejection |

Use [Spec 09 recovery](docs/specs/09-payment-lifecycle-reversals-recovery.md), [Spec 11 browser checks](docs/specs/11-playwright-browser-functional-acceptance.md) and [Spec 12 maker–checker acceptance](docs/specs/12-maker-checker-iso-policy-acceptance.md) for exact preconditions. **Do not run outage, policy-mutation or database-reset scenarios against retained environments.**

<br>


## Automated testing and test management

The verification layers answer complementary engineering questions: does the system behave correctly, how does the HTTP fraud-preflight API perform under controlled load, and does the frontend behave consistently across supported browsers?

![Technology-branded verification layers: JUnit 5 and Vitest, Playwright, Locust, BrowserStack compatibility and separate test management, GitHub Actions execution evidence and bounded acceptance](docs/architecture/testing-verification-layers.svg)

[View full-size verification diagram](docs/architecture/testing-verification-layers.svg) · [Icon sources](docs/architecture/architecture-icon-sources.md#verification-layers-illustration)


| Suite | How to run / locate | What it verifies |
| --- | --- | --- |
| Java unit and integration | `mvn verify -B --no-transfer-progress` (Java 25; Docker/Testcontainers when required) | Rules, security, outbox, payment contracts, database behaviour |
| Frontend unit/BFF | `cd frontend && npm ci && npm test && npm run build` | React, TypeScript and BFF behaviour |
| Local isolated browser contract | [Playwright workflow](.github/workflows/playwright-browser.yml) | React with deterministic synthetic BFF responses; **not** real Keycloak/DB |
| Full isolated browser E2E | [Playwright real-services workflow](.github/workflows/playwright-real-integration.yml) | Real Keycloak + BFF + fraud service + PostgreSQL + fresh synthetic ATM transactions |
| Cross-browser compatibility | [BrowserStack workflow](.github/workflows/spec16-browserstack.yml) | Remote browser/platform contract checks; inspect each run's own outcome |
| Fraud-preflight load | [Spec 15 Locust workflow](.github/workflows/spec15-atm-benchmark.yml) | Manually dispatched, disposable HTTP `POST /api/v2/atm/assessments` benchmark; **not** ISO transaction TPS |

<br>


### CI workflows and verification responsibilities

The repository uses GitHub Actions for selective build verification, isolated integration checks, operational diagnostics, and targeted engineering probes. The illustration below groups the **configured workflows**, not historical outcomes or a live Actions dashboard.

#### GitHub Actions preview — configured verification workflows

<a href="docs/architecture/github-actions-workflow-overview.svg"><img src="docs/architecture/github-actions-workflow-overview.svg" alt="GitHub Actions workflow overview showing core CI, isolated Playwright, BrowserStack, Locust, monitoring and database-design checks" width="640"></a>

[View full-size workflow illustration](docs/architecture/github-actions-workflow-overview.svg) · [Open actual GitHub Actions runs](https://github.com/smtandabuzo/fraud-rule-engine/actions)

The image is a technology-branded **architecture illustration of the CI catalogue**, not a screenshot of an executed workflow. Actual pass/fail results belong to individual run pages and their retained test artifacts.

| Verification category | Configured workflow | Purpose and execution trigger |
| --- | --- | --- |
| **Core CI** | [CI](.github/workflows/ci.yml) | Selective Java and frontend verification, credential safeguards, infrastructure checks, and SVG/README references; PR, main push or manual. Individual jobs may skip when irrelevant. |
| **Clean checkout** | [Assessor fresh bootstrap](.github/workflows/assessor-fresh-bootstrap.yml) | Isolated fraud-core bootstrap and smoke tests; relevant PR or manual. |
| **Synthetic payment** | [Payment Demo Smoke](.github/workflows/payment-demo-smoke.yml) | Compose-based payment integration smoke; selected pushes or manual. |
| **Browser contract** | [Playwright browser contract](.github/workflows/playwright-browser.yml) | Isolated frontend contract checks without real backend/Keycloak; relevant PR or manual. |
| **Real browser E2E** | [Real Playwright integration](.github/workflows/playwright-real-integration.yml) | Keycloak, Express BFF, persisted ATM and maker–checker journeys; relevant PR or manual. |
| **Monitoring** | [Spec 13 operational monitoring](.github/workflows/spec13-operational-monitoring.yml) | Disposable Prometheus/Grafana and preflight telemetry checks; relevant PR or manual. |
| **Performance** | [Spec 15 Locust benchmark](.github/workflows/spec15-atm-benchmark.yml) | Disposable HTTP fraud-preflight benchmarking, **not ISO TPS**; manual only. |
| **Browser compatibility** | [Spec 16 BrowserStack](.github/workflows/spec16-browserstack.yml) | Remote browser contract compatibility; manual and narrowly triggered workflow change. |
| **Test-case management** | [BrowserStack inventory](.github/workflows/browserstack-testmanagement-inventory.yml) · [Duplicate reconciliation](.github/workflows/browserstack-reconcile-duplicates.yml) | Read-only case inventory and identity comparison; manual only. These do not execute browser tests. |
| **Additional quality** | [PIT mutation testing](.github/workflows/pit-mutation.yml) | Mutation testing; manual only. |
| **Deferred design probes** | [DFR evaluator ordering](.github/workflows/dfr-evaluator-order.yml) · [Historical catalogue](.github/workflows/dfr-historical-catalogue.yml) · [PostgreSQL privileges](.github/workflows/dfr-privileges.yml) | Disposable empirical probes for Spec 18 architecture, not activated runtime policy or production schema acceptance; relevant PR or manual. |
| **Migration packaging probe** | [I1A Flyway packaging](.github/workflows/i1a-flyway-packaging.yml) | Verifies packaging exclusion of test-scoped Flyway and probe files; relevant PR. |

**How to interpret the evidence:** Check the execution result, tested commit SHA, individual jobs and artifacts. The [verified main application CI run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46430724556) belongs to its recorded baseline; the [Playwright](#playwright-execution-evidence--verified-ci-captures), [Locust](#recorded-locust-benchmark--historical-synthetic-http-preflight) and [BrowserStack](#browserstack-test-case-catalogue-evidence) sections below explain separate tested windows. A configured workflow, skipped job or historical screenshot is not proof of a passing execution on the current commit.

### Playwright execution evidence — verified CI captures

**Does the system behave correctly?** Real-service browser tests exercise authentication, independent maker–checker governance and persisted synthetic payment evidence. The screenshots below illustrate actual executed payment journeys; they do not substitute for the CI assertions.

The [real Playwright E2E run #46269758560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46269758560) **PASSED** against exact checkout `feef25b18d2d8048bfaf25ad6bcfd5d4da4cfcdd`, using genuine Keycloak, React/BFF and synthetic persisted ATM payment services. The retained `confirmed-reversal-evidence` artifact contains **three actual Playwright-generated browser screenshots**: approved-payment detail (`PW-004/005-REAL`), confirmed-reversal history row (`REV-UI`) and confirmed-reversal detail (`REV-UI`). Login and maker–checker phases have executed CI assertions but **no retained screenshots in this artifact**.

#### Playwright preview — approved ATM fraud evidence

<a href="docs/testing/evidence/playwright-real/original-approved.png"><img src="docs/testing/evidence/playwright-real/original-approved.png" width="640" alt="Actual PW-004/005-REAL Playwright browser screenshot of approved ATM payment with persisted ATM-V1 fraud evidence"></a>

**What it demonstrates:** The executed **PW-004/005-REAL** test displays an approved synthetic ATM payment, issuer response `00` and persisted non-triggered ATM-V1 rule outcomes.

#### Playwright preview — confirmed reversal in transaction history

<a href="docs/testing/evidence/playwright-real/confirmed-row.png"><img src="docs/testing/evidence/playwright-real/confirmed-row.png" width="640" alt="Actual REV-UI Playwright browser screenshot of confirmed reversal history row"></a>

**What it demonstrates:** The executed **REV-UI** test finds an originally approved transaction with failed dispensing and confirmed reversal.

#### Playwright preview — reversal details retain original fraud decision

<a href="docs/testing/evidence/playwright-real/confirmed-details.png"><img src="docs/testing/evidence/playwright-real/confirmed-details.png" width="640" alt="Actual REV-UI Playwright browser screenshot of payment details showing confirmed reversal and original persisted fraud evidence"></a>

**What it demonstrates:** The executed **REV-UI** test confirms the original fraud decision and evidence remain readable after the synthetic reversal.

**Gallery viewing:** Click any preview for the **original full-size Playwright screenshot committed without pixel edits**. [Download the authentic Playwright screenshot evidence ZIP](docs/testing/evidence/playwright-real/Playwright_Authentic_Browser_Evidence.zip) and open its offline `index.html` for the full three-capture gallery and SHA-256 manifest (ZIP SHA-256 `7591350049bbc3dcfcca57727e97cb702e5ef47bd8512fae8357a6e3f8b9597f`). The [image inventory](docs/testing/playwright-genuine-browser-evidence.md) maps each capture to the actual historical test/run. **Not** native Playwright HTML-report publication. GitHub repository access may be required.

[**Authentic Playwright screenshot inventory and exact CI/test attribution**](docs/testing/playwright-genuine-browser-evidence.md) · [Curated Playwright assessment report](docs/testing/playwright-curated-assessment-evidence.md)

These three authentic captures were separately developer-approved for assessment evidence preparation on 29 November 2026 (private curated ZIP SHA-256 `747e7ec9c8a3fcfa981dedc56ba039689e6869db724865279bad1a3f5ddadbc0`). **Approved screenshot pixels are included as clickable 640px GitHub previews and in a downloadable offline gallery ZIP.** Independent recipient access/digest verification remains open; original native Playwright HTML reports are not included. Complete native Playwright HTML reports remain restricted.

### Application illustrations

These are historical **operator/developer views** of the running React application and its PostgreSQL payment-demo records. They show application functionality and persisted evidence, **not** screenshots produced by the real Playwright CI run. The first three images are original, unchanged pixels from the separately approved 29 November evidence ZIP. The system-audit view is a separately sourced, privacy-cropped historical screenshot.

#### Application preview — ATM transaction history — live payment states

<a href="docs/testing/evidence/application-illustrations/atm-live-history.png"><img src="docs/testing/evidence/application-illustrations/atm-live-history.png" width="640" alt="Historical React ATM Transactions screen with approved and declined payment entries, plus a failed-dispense payment whose reversal is pending."></a>

**What it demonstrates:** The React view makes separate authorization, issuer response, dispense and reversal states visible; the pending reversal shown is **not** a confirmed synthetic reversal.

#### Application preview — Payment details — persisted ATM fraud evaluation

<a href="docs/testing/evidence/application-illustrations/atm-payment-fraud-details.png"><img src="docs/testing/evidence/application-illustrations/atm-payment-fraud-details.png" width="640" alt="Historical React payment details illustrating a synthetic ATM payment and the separately persisted fraud evaluation."></a>

**What it demonstrates:** Payment details distinguish synthetic payment outcome from fraud decision and per-rule evidence.

#### Application preview — PostgreSQL — retained payment lifecycle records

<a href="docs/testing/evidence/application-illustrations/postgres-retained-payments.png"><img src="docs/testing/evidence/application-illustrations/postgres-retained-payments.png" width="640" alt="Original operator screenshot of payment-demo PostgreSQL payment_lifecycle rows in DBeaver."></a>

**What it demonstrates:** Database inspection shows durable synthetic lifecycle records; this is not independently attested CI or proof of external settlement.

#### Application preview — System audit — authenticated detail access and state

<a href="docs/testing/evidence/application-illustrations/react-system-audit-state-cropped.png"><img src="docs/testing/evidence/application-illustrations/react-system-audit-state-cropped.png" width="640" alt="Cropped historical React System audit screenshot showing login events, ATM_PAYMENT_DETAILS_VIEWED and expanded state information."></a>

**What it demonstrates:** The operations UI exposes recorded access and authentication events, actor roles, correlation identifiers and state details. The crop removes unrelated desktop/browser tabs; it is **not** an unmodified CI screenshot.

**Provenance and limitations:** The three original ATM/database images were developer-approved in a private package on 29 November 2026 (ZIP SHA-256 `f104882fd395fe7c7a7f2a88a41412c075defdbb97688ddca3e466e6bccfad3b`). The audit image was sourced separately and cropped to exclude unrelated desktop and browser content; it does **not** inherit the ZIP's approval or hash. Historical transaction rows may show a **PENDING** reversal; only the separately evidenced hosted confirmed-reversal tests establish `CONFIRMED` within their bounded synthetic scope. [Historical application evidence notes](docs/testing/application-operator-evidence.md) · [Genuine Playwright screenshot inventory](docs/testing/playwright-genuine-browser-evidence.md).

### Recorded Locust benchmark — historical synthetic HTTP preflight

**How does the fraud-preflight API behave under controlled load?** The benchmark measures client-facing HTTP latency, throughput and errors. The [operational interpretation](#performance-observations-and-operational-evidence) below connects these results to server and resource diagnostics without assuming request-level correlation.

The [assessor-facing performance evidence page](docs/testing/locust-assessor-report.md) records actual [Spec 15 run #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), exact tested checkout `33727d2d63b3ac1e87e48634f20d6990a74f876c`. At **10 users for 120 seconds**, the accepted stage measured **1,180 requests, zero failures, 9.912 HTTP requests/s, p95 110 ms and p99 130 ms**. The six genuine developer-reviewed screenshot crops are included as clickable previews and in a downloadable offline gallery ZIP; independent recipient-access verification remains open. The 5-user warmup HTML/CSV counts differ (140 versus 137 requests); neither is the acceptance baseline. **Not ISO payment TPS, physical ATM capacity or a current-commit benchmark.**

#### Locust preview — accepted 10-user request statistics

<a href="docs/testing/evidence/locust-spec15/steady-statistics-original-crop.png"><img src="docs/testing/evidence/locust-spec15/steady-statistics-original-crop.png" width="640" alt="Actual accepted 10-user Locust report statistics: 1180 HTTP fraud-preflight requests, zero failures"></a>

**What it demonstrates:** The actual accepted 10-user stage: 1,180 requests, 0 failures, 9.912 HTTP RPS, p95 110 ms and p99 130 ms.

#### Locust preview — requests per second

<a href="docs/testing/evidence/locust-spec15/steady-throughput-original-crop.png"><img src="docs/testing/evidence/locust-spec15/steady-throughput-original-crop.png" width="640" alt="Actual Locust Total Requests per Second chart from accepted 10-user stage"></a>

**What it demonstrates:** Measured client request throughput and failure rate over time, **not** ATM payment ISO TPS.

#### Locust preview — response-time percentiles

<a href="docs/testing/evidence/locust-spec15/steady-latency-original-crop.png"><img src="docs/testing/evidence/locust-spec15/steady-latency-original-crop.png" width="640" alt="Actual Locust Response Times chart with p50 and p95 temporal measurements"></a>

**What it demonstrates:** Historical p50/p95 response-time timeline; instantaneous percentiles are not the whole-stage aggregate percentile.

#### Locust preview — concurrent users

<a href="docs/testing/evidence/locust-spec15/steady-users-original-crop.png"><img src="docs/testing/evidence/locust-spec15/steady-users-original-crop.png" width="640" alt="Actual Locust Number of Users chart with ten virtual users"></a>

**What it demonstrates:** Ten virtual users during the accepted stage.

#### Locust preview — five-user warmup

<a href="docs/testing/evidence/locust-spec15/smoke-summary-original-crop.png"><img src="docs/testing/evidence/locust-spec15/smoke-summary-original-crop.png" width="640" alt="Actual five-user warmup Locust report showing 140 HTML requests and zero failures"></a>

**What it demonstrates:** An exploratory warmup; the original **HTML says 140 requests**, whereas its original CSV says **137**. Both show zero failures. The source disagreement is unresolved and **not** part of the accepted 10-user performance gate.

#### Locust preview — twenty-user exploratory stage

<a href="docs/testing/evidence/locust-spec15/exploratory-summary-original-crop.png"><img src="docs/testing/evidence/locust-spec15/exploratory-summary-original-crop.png" width="640" alt="Actual twenty-user exploratory Locust report statistics showing 870 requests and zero failures"></a>

**What it demonstrates:** A separate 20-user diagnostic observation (870 requests, zero failures), **not a certified capacity limit**.

**Gallery viewing:** Click any preview for the **authentic full-size report crop**. [Download the genuine Locust evidence ZIP](docs/testing/evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip) and open offline `index.html` for all six source crops and their SHA-256 manifest (ZIP SHA-256 `3086e55988250118535c9c5bdf8fb6d863639701ab7083ba9508744632166746`). The [performance report](docs/testing/locust-assessor-report.md) identifies the original run, CSVs, resource verdict and limitations. **No original native Locust HTML reports are included**. GitHub repository access may be required.

#### Reproduce the benchmark — optional

| Review route | Instructions |
| --- | --- |
| Review retained results | Inspect the visual evidence above and [performance report](docs/testing/locust-assessor-report.md); no execution required. |
| Execute dedicated benchmark | With repository access and workflow permission, use [Spec 15 Actions](https://github.com/smtandabuzo/fraud-rule-engine/actions/workflows/spec15-atm-benchmark.yml) and Run workflow. |
| Fork and run independently | If repository policy permits forking, enable Actions in the fork and dispatch the same workflow. Follow the [testing guide](docs/testing/README.md) for prerequisites. |

### BrowserStack test-case catalogue evidence

**Does the frontend behave consistently across supported browsers?** Compatibility execution and test-case management are complementary but distinct. The catalogue below documents requirements; the compatibility execution evidence follows it.

BrowserStack Test Management: the private Fraud Rule Engine — ATM project displayed **253 case records**. The evidence pack includes original full-size PNGs, readable crops and an offline HTML gallery. It is published as a [GitHub evidence prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-browserstack-catalogue-2026-11-28); reviewers with access to this private repository do **not** need BrowserStack credentials.

#### BrowserStack preview — browser journeys and maker–checker

<a href="docs/testing/evidence/browserstack/bs-catalogue-readable-01.png"><img src="docs/testing/evidence/browserstack/bs-catalogue-readable-01.png" width="640" alt="Actual BrowserStack Test Management page showing PW browser test cases and maker-checker entries"></a>

**What it demonstrates:** [Browser journeys and maker–checker](docs/testing/browserstack-testmanagement-authentic-ui-2026-11-28.md) — PW-001, PW-002, PW-008, PW-009 and MC policy-governance cases.

#### BrowserStack preview — signed evidence and recovery

<a href="docs/testing/evidence/browserstack/bs-catalogue-readable-04.png"><img src="docs/testing/evidence/browserstack/bs-catalogue-readable-04.png" width="640" alt="Actual BrowserStack catalogue page showing TC-09 signed evidence, audit and authority test cases"></a>

**What it demonstrates:** [Signed evidence and reversal recovery](docs/testing/browserstack-testmanagement-authentic-ui-2026-11-28.md) — TC-09 signed authority, audit, tampering and recovery test-case definitions.

#### BrowserStack preview — resilience and ISO correlation

<a href="docs/testing/evidence/browserstack/bs-catalogue-readable-09.png"><img src="docs/testing/evidence/browserstack/bs-catalogue-readable-09.png" width="640" alt="Actual BrowserStack catalogue page showing original ISO correlation and fenced-recovery test cases"></a>

**What it demonstrates:** [Resilience and ISO correlation](docs/testing/browserstack-testmanagement-authentic-ui-2026-11-28.md) — original ISO identity checks, fenced writes and evidence replay.

**Gallery viewing:** Click a preview to open its larger authentic crop in GitHub; the detailed evidence index contains all nine. Download and extract the ZIP to inspect the **unaltered full-screen originals** and offline `index.html` gallery.

These are genuine case-list screenshots, **not execution results**. Titles containing `CI PENDING` are historical case names, not a current CI disposition. The historical [backend-case CSV](docs/browserstack-import/backend-github-testcases.csv) and [browser/maker–checker CSV](docs/browserstack-import/browser-github-testcases.csv) remain source-ID migration records, not alternative screenshot illustrations.

The last independently verified inventory counted **253 active records** (226 backend, 21 newly imported and six prior automated browser records), including **six duplicated logical PW IDs** awaiting archive confirmation. The [read-only inventory](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45430693414) and [test-run association reconciliation](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45587958484) provide independent evidence of those counts and the original cases' execution history. **These are historical snapshots; do not infer the current active count without a fresh inventory.**

Executable Java/Playwright suites remain in the repository, and GitHub Actions supplies execution results. For detailed mapping and how to inspect the original case records without BrowserStack credentials, see the [testing guide](docs/testing/README.md).

The accepted isolated ten-user HTTP fraud-preflight benchmark is documented in [Spec 15 measured evidence](docs/testing/spec15-performance-disposition-2026-11-25.md) (p95 110 ms, p99 130 ms, 0% errors at its tested revision). It does not establish production payment throughput or AWS capacity.

<br>


#### Browser compatibility execution and retained Safari evidence

The [Spec 16 evidence prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) provides a [downloadable ZIP](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-spec16-2026-11-27/Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip) (SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`) containing real historical Safari PW-003 screenshots and provenance; it is **not** a screenshot of the accepted 24/24 matrix. See [Spec 16 acceptance](docs/specs/16-browserstack-compatibility-acceptance.md) for the separately verified 24/24 CI run. The evidence requires no BrowserStack login; private-repository GitHub access may still be necessary.

<br>



### Acceptance summary

| Verification layer | Recorded result | Boundary |
| --- | --- | --- |
| Real-service Playwright | PASS for cited historical run | Synthetic payment and authenticated journeys; screenshots cover selected tests only |
| Locust | 1,180 requests, zero failures, p95 110 ms, p99 130 ms | Historical 10-user HTTP preflight, not ISO TPS |
| BrowserStack compatibility | 24/24 PASS in cited Spec 16 run | Synthetic browser contracts, not live payment certification |
| BrowserStack catalogue | 253 historical case records | Definitions, not execution; six duplicate logical PW IDs awaiting archive confirmation |

See [current engineering acceptance](docs/testing/current-acceptance.md) and [submission scope](docs/testing/assessor-submission-2026-11-30.md) for remaining boundaries. Independent recipient access and clean-checkout verification remain open.

## Operations and observability

After starting the relevant services, these local interfaces are available:

| Interface | Address |
| --- | --- |
| React operations application | http://localhost:5173 |
| API Gateway health | http://localhost:8080/actuator/health |
| Keycloak development identity | http://localhost:8180 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 |
| Jaeger trace UI | http://localhost:16686 |

Start optional observability containers through the primary Compose stack:

```bash
docker compose -f docker-compose.yml up -d prometheus grafana jaeger
docker compose -f docker-compose.yml ps
```

Follow matching synthetic evaluation/payment identifiers across HTTP responses, durable records and **available** fraud-service traces. The evidence below is linked rather than duplicated as large screenshots:

| Observability evidence | Existing verification | What it does *not* establish |
| :--- | :--- | :--- |
| [Prometheus — Spec 13](docs/specs/13-atm-prometheus-grafana-acceptance.md) | [Isolated operational CI #45224806747](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45224806747) confirmed live `up{job="fraud-service"}=1`, fraud verdict counters and latency histograms; the Spec 13 document records historical operator screenshots. | Final ISO response, dispense or reversal metrics |
| [Grafana — Spec 13](docs/specs/13-atm-prometheus-grafana-acceptance.md#operator-local-reconciliation--24-november-2026-non-destructive) | Recorded operator screenshots and CI datasource queries confirmed ATM preflight verdict-rate and latency panels. | Payment lifecycle or production load-performance acceptance |
| [Jaeger / OpenTelemetry — Spec 14](docs/specs/14-opentelemetry-structured-logging-acceptance.md) | Operator-observed [gateway → fraud-service trace and safe structured-log correlation](docs/specs/14-opentelemetry-structured-logging-acceptance.md#operator-local-trace-and-json-log-evidence--24-november-2026). | Full payment JVM/authority/BFF distributed tracing |

**Payment monitoring boundary:** [OA-01A](docs/testing/oa01a-payment-iso-metrics.md) and [OA-01B](docs/testing/oa01b-authority-lifecycle-metrics.md) implement process-local Micrometer metrics. The [default Prometheus configuration](docker/prometheus/prometheus.yml) retains the fraud-service scrape. Merged [OA-02 (PR #138)](https://github.com/smtandabuzo/fraud-rule-engine/pull/138) adds a disabled-by-default private host payment exporter, an [opt-in Compose overlay](docker-compose.payment-metrics.yml), and the Synthetic Payment Lifecycle Grafana dashboard for ISO, authority, reconciliation, replay and failure metrics. Hosted confirmed-reversal observability and all ten operator-local functional checkpoints, including restart recovery, passed; scoped firewall rollback was verified. Metrics are process-wide, reset on JVM restart, and are not an authoritative payment ledger. Hosted disposable reversal evidence does not populate local Grafana. See the [OA-02 acceptance and reproduction guide](docs/testing/oa02-payment-prometheus-grafana-acceptance.md) for prerequisites and evidence boundaries. Latest hosted artifact inspection and operator-local runtime cleanup passed; independent review and final integrated release verification remain outstanding under [issue #137](https://github.com/smtandabuzo/fraud-rule-engine/issues/137). Existing local dashboards and passwords are development-only.

### Performance observations and operational evidence

Locust measures the client-facing experience. Prometheus/Micrometer and retained gateway diagnostics help investigate where latency and resource pressure may arise. These are complementary observations, not a single correlated request trace.

| Performance observation | Supporting operational evidence | Interpretation |
| --- | --- | --- |
| Client-facing p95/p99 | [Locust report](docs/testing/locust-assessor-report.md) | Accepted historical 10-user stage: 110/130 ms |
| Server-side fraud-preflight latency | [Spec 13](docs/specs/13-atm-prometheus-grafana-acceptance.md) | Micrometer duration histograms and Prometheus/Grafana panels; separate observation windows |
| JVM heap and process CPU | [Spec 15 measured evidence](docs/testing/spec15-performance-disposition-2026-11-25.md) | Resource samples and benchmark gates, not production sizing |
| Gateway versus service latency | [Spec 15 diagnostics](docs/testing/spec15-performance-disposition-2026-11-25.md) | Bounded comparison used to investigate overhead and contention |
| Circuit-breaker behaviour | [Spec 15 diagnostics](docs/testing/spec15-performance-disposition-2026-11-25.md) and [operational runbook](docs/testing/operational-runbook.md) | Resilience4j protection and retained diagnostic observations; not proof of every transition in the accepted load window |

### Jaeger / OpenTelemetry — distributed tracing evidence

Operator-local captures from 24 November 2026 demonstrate trace discovery and cross-service propagation for the synthetic ATM preflight.

#### Jaeger preview — gateway trace search

<a href="docs/testing/evidence/jaeger/jaeger-search.png"><img src="docs/testing/evidence/jaeger/jaeger-search.png" width="640" alt="Jaeger gateway trace search showing 20 returned traces"></a>

The search shows 20 returned traces, including gateway health checks; it does not represent 20 ATM assessments.

#### Jaeger preview — gateway to fraud-service trace timeline

<a href="docs/testing/evidence/jaeger/jaeger-timeline.png"><img src="docs/testing/evidence/jaeger/jaeger-timeline.png" width="640" alt="Jaeger timeline showing gateway HTTP POST and nested fraud-service ATM assessment and rule spans"></a>

The expanded trace shows **391.29 ms, two services, 11 spans and depth five**, including the gateway HTTP client span, fraud-service POST /api/v2/atm/assessments, security and rule spans. Click either preview for the full-size readable crop. Cropping removes unrelated desktop/browser chrome and notification areas; measurements are unchanged.

These are historical operator observations, not CI or Locust-correlated traces. The local runtime revision was not independently attested. See [Spec 14 operator acceptance](docs/specs/14-opentelemetry-structured-logging-acceptance.md#operator-local-trace-and-json-log-evidence--24-november-2026) for provenance and limitations.

Do not subtract percentiles across different observation windows or infer direct request-level correlation. Jaeger traces support individual request investigation where available; the historical load evidence does not establish a joined trace for every Locust request.

### Grafana evidence — Synthetic payment lifecycle

Click each preview to open the original PNG. Hosted and operator-local captures are separate environments; metrics are aggregate process observations, not a payment ledger.

#### Grafana preview — Hosted confirmed reversal

[<img src="docs/testing/evidence/oa02/oa02-hosted-confirmed-reversal-2026-11-28.png" alt="Hosted confirmed reversal" width="640">](docs/testing/evidence/oa02/oa02-hosted-confirmed-reversal-2026-11-28.png)

Isolated hosted reversal: positive ISO 0420 request and response-write observations, authority and reconciliation activity. Processing p95 is not visibly plotted; PostgreSQL assertions establish durable effects.

#### Grafana preview — Operator-local payment activity

[<img src="docs/testing/evidence/oa02/oa02-operator-local-01-payment-activity-2026-11-28.png" alt="Operator-local payment activity" width="640">](docs/testing/evidence/oa02/oa02-operator-local-01-payment-activity-2026-11-28.png)

Fresh approved ISO traffic and positive scrape and request/response observations.

#### Grafana preview — Operator-local dashboard coverage

[<img src="docs/testing/evidence/oa02/oa02-operator-local-02-dashboard-coverage-2026-11-28.png" alt="Operator-local dashboard coverage" width="640">](docs/testing/evidence/oa02/oa02-operator-local-02-dashboard-coverage-2026-11-28.png)

Sparse p95 approximately 794–802 ms is not a benchmark; unexercised authority/reconciliation/replay/failure panels show No data, not zero.

#### Grafana preview — Operator-local exporter outage

[<img src="docs/testing/evidence/oa02/oa02-operator-local-03-exporter-outage-2026-11-28.png" alt="Operator-local exporter outage" width="640">](docs/testing/evidence/oa02/oa02-operator-local-03-exporter-outage-2026-11-28.png)

Payment scrape drops to zero availability; fraud monitoring and database readiness were checked separately.

#### Grafana preview — Operator-local exporter recovery

[<img src="docs/testing/evidence/oa02/oa02-operator-local-04-exporter-recovery-2026-11-28.png" alt="Operator-local exporter recovery" width="640">](docs/testing/evidence/oa02/oa02-operator-local-04-exporter-recovery-2026-11-28.png)

Sustained scrape recovery after approximately 14:59; fresh request and reset counter verified separately. No local confirmed reversal claimed.

<br>


## Security and deployment considerations

- Authentication and authorization are enforced through separate API-key and OIDC/BFF paths. Maker–checker changes require authorized, independent actors; audit records and current policy must be checked independently of browser presentation.
- Fraud, payment and audit evidence should never include real card data, PINs, secrets or unmasked customer identifiers. Use only synthetic fixture values for this lab.
- Preserve existing volumes and registered credentials on restarts. Do not assume that replacing an environment variable rotates a persisted API-key hash; never delete database rows to make a test pass.
- The local Compose setup uses development defaults, a fixed subnet and non-production identity settings. The [AWS production reference](docs/architecture/aws-production-reference.md) describes a **proposed** multi-AZ architecture, while [Spec 17](docs/specs/17-aws-kubernetes-readiness-audit.md) identifies controls needed before a production deployment.
- The synthetic ATM simulator is intentionally **not** a certified financial switch. Real issuers, device protocols, settlement and physical cash dispense require separate implementation, certification and testing. Signed synthetic authority reconciliation is verified in disposable fixtures, not enabled in ordinary local startup.

<br>


## Scope not covered

Creation of additional rule instances and immutable policy publication ([Spec 18](docs/specs/18-dynamic-fraud-rule-management.md)) are deferred; they are not implemented submission capabilities. No real issuer integration, physical ATM cash dispensing, financial settlement or deployed AWS environment is claimed. The ATM integration is synthetic, and the AWS architecture is a proposed reference design.

## Further documentation

- [Documentation index](docs/README.md) — role-based navigation.
- [System design](docs/DESIGN.md) — service responsibilities, schemas and decisions.
- [Deployment and verification](docs/DEPLOYMENT.md) — safe local operation, credentials, payment database and troubleshooting.
- [Testing guide](docs/testing/README.md) — test catalogue, CI evidence, browser and load testing.
- [Specifications](docs/specs/) — contracts and acceptance requirements.
- [AWS production reference architecture](docs/architecture/aws-production-reference.md) — target components, security and resilience.
- [Architecture decisions](docs/adr/) and [cost-conscious hosting ADR](docs/ADR-006-hybrid-low-cost-hosting.md) — design trade-offs.
