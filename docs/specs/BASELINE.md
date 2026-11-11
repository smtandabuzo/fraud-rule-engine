# Fraud Rule Engine Baseline

> **Purpose:** A working snapshot of the system contracts, delivery setup, in-progress changes, known gaps, and recommended follow-up work. Use it as project context; it is not a claim that every listed change is complete or every gap is resolved.

## Contents

- [1. System overview and module contracts](#1-system-overview-and-module-contracts)
- [2. Infrastructure and CI/CD](#2-infrastructure-and-cicd)
- [3. In-progress changes and identified gaps](#3-in-progress-changes-and-identified-gaps)
- [4. Recommended task backlog](#4-recommended-task-backlog)

## 1. System overview and module contracts

### Modules and events

| Module or contract | Responsibility |
|---|---|
| `fraud-common` | Owns Kafka topics and Avro contracts. |
| `transaction-service` | Accepts transactions and publishes `transaction.received`. |
| `fraud-service` | Consumes and evaluates transactions, persists immutable evaluation records, publishes decisions, and exposes the REST API. |
| `api-gateway` | Provides reactive external ingress. |
| `frontend/` | The uncommitted frontend adds a React UI and Node/Express BFF. |

| Event | Contract and producer |
|---|---|
| `TransactionReceived` | `TransactionReceived.avsc` carries transaction, customer, account, and merchant identifiers; amount as a precision-preserving decimal string; currency and location; optional IP; and `occurredAt` (timestamp-millis). `transaction-service` publishes it to `transaction.received`. |
| `FraudEvaluationCompleted` | `FraudEvaluationCompleted.avsc` carries evaluation, transaction, and customer IDs; decision (`APPROVED`, `FLAGGED`, or `BLOCKED`); risk score; and `evaluatedAt`. `fraud-service` publishes it to `fraud.evaluation.completed`. |

Avro classes are generated from `fraud-common/src/main/avro/`. Schema Registry compatibility is `BACKWARD`, per ADR-0001.

### Evaluation API

| Endpoint | Behavior | Authorization |
|---|---|---|
| `POST /api/v1/evaluations/assess` | Synchronously assesses a transaction and returns `201`; duplicate transaction IDs conflict. | `FRAUD_ANALYST`, `RISK_MANAGER`, `ADMIN`, or `SYSTEM` |
| `GET /api/v1/evaluations/{evaluationId}` | Reads an evaluation, subject to customer-scope filtering. | `FRAUD_ANALYST`, `RISK_MANAGER`, `ADMIN`, `SYSTEM`, or `AUDITOR` |
| `GET /api/v1/evaluations` | Returns paginated evaluations, subject to customer-scope filtering. | `FRAUD_ANALYST`, `RISK_MANAGER`, `ADMIN`, `SYSTEM`, or `AUDITOR` |
| `GET /api/v1/evaluations/stats` | Returns decision counts and average score. | `RISK_MANAGER` or `ADMIN` |

### Rule and key APIs

| Endpoint | Behavior | Authorization |
|---|---|---|
| `/api/v1/rules` | Lists active rules. | `RISK_MANAGER` or `ADMIN` |
| `/api/v1/rules/stats` | Reports total and active rule counts by category. | `RISK_MANAGER` or `ADMIN` |
| `GET /api/v1/rules/{ruleName}/config` | Reads a rule's tunable weight, enabled state, and parameters. | `RISK_MANAGER` or `ADMIN` |
| `PUT /api/v1/rules/{ruleName}/config` | Updates a rule's tunable weight, enabled state, and parameters. | `RISK_MANAGER` or `ADMIN` |
| `/api/v1/admin/keys` | Provisions and lists API keys. | `ADMIN` |
| `/api/v1/admin/keys/{clientName}/rotate` | Rotates a client's API key. | `ADMIN` |
| `/api/v1/admin/keys/{clientName}/status` | Activates or deactivates a client's API key. | `ADMIN` |

The service validates API keys, roles, and customer scope. The gateway checks only for API-key presence.

### Gateway and frontend boundaries

- **Gateway:** WebFlux/Spring Cloud Gateway routes `/api/**` to `fraud-service`, adds correlation IDs and a gateway marker, applies Redis per-key token-bucket rate limiting (200 replenish / 500 burst), circuit-breaking with a structured 503 fallback, and retries transient failures for `GET` requests only. Do not introduce Spring MVC in this module.
- **Frontend/BFF:** React/Vite calls same-origin BFF routes. Express handles OIDC/PKCE, server-side Redis sessions, CSRF checks, SSO-role permissions, and backend API calls. The API key stays in BFF environment variables; the browser receives an HttpOnly session cookie. Dashboard evaluation metrics link to all or filtered, paginated evaluation rows, with per-evaluation rule breakdowns; the active-rule metric links to the rules table. Workspace navigation highlights the selected section with distinct color-coded borders. The current working tree includes rule proposals, approval/rejection actions, and a system audit view covering successful SSO sign-ins/sign-outs plus rule/API-key changes; ordinary page views and dashboard reads are not recorded. These use role-gated BFF routes. The UI currently fetches only the first 100 proposals and audit events. Automated Keycloak/Redis end-to-end session tests remain a verification gap; the user has confirmed a successful interactive SSO sign-in.

### Rule and evaluation invariants

- `FraudRule` implementations are independent Spring components and execute concurrently on virtual threads.
- Load rule configuration and weights through `RuleConfigService`.
- Cap total scores at 100 and map decisions as follows: `APPROVED` 0–29, `FLAGGED` 30–69, and `BLOCKED` 70–100.
- Deduplicate Kafka redeliveries by transaction ID. Failed evaluations must never silently approve.

## 2. Infrastructure and CI/CD

### Infrastructure

| Area | Baseline |
|---|---|
| Terraform / AWS | Provisions a three-AZ VPC (public/private subnets, NAT/IGW), EKS and managed nodes (OIDC/KMS), AWS Load Balancer Controller with IRSA, Multi-AZ PostgreSQL RDS, ACM/Route 53 certificate validation, WAF v2, and ECR repositories with scan-on-push and a 10-image lifecycle. |
| Terraform state | Remote S3 state and DynamoDB locking are documented as recommended bootstrap steps. |
| Terraform apply | Uses two passes because Helm/Kubernetes providers need the created EKS endpoint. |
| Local runtime | Compose configuration supplies PostgreSQL, Redis, Kafka, Schema Registry, Jaeger, the services, Keycloak, and the React/Express frontend container by default. Kafka UI uses explicit host mappings for Kafka and Schema Registry on the Podman network. The rebuilt frontend and fraud-service containers are running healthy through Podman Compose; frontend `/healthz`, UI HTTP 200, and BFF login redirect have been verified. Keycloak discovery, Kafka UI topic listing, and attached PostgreSQL/Pact volumes were verified previously. The user confirmed interactive SSO sign-in before the latest sign-in audit instrumentation; the changed callback has not yet been exercised against the running stack. |
| Kubernetes | Manifests and deploy scripts run the service stack. |
| Secrets | Inject secrets; never commit them. |

### CI and quality gates

- `.github/workflows/ci.yml` runs frontend `npm ci`, Vitest, and the Vite build; Terraform init without a backend, recursive format check, and validation; Java 25 Maven verify with JaCoCo reports/artifacts; and PIT mutation testing.
- Pact contracts are published and verified. Deployment gates run when broker secrets are configured.
- `fraud-service/pom.xml` enforces at least **80% JaCoCo line coverage** at bundle level during `mvn verify`.
- The PIT job targets Java 22 bytecode because the pinned PIT/ASM version cannot parse Java 25 class files. The normal build remains Java 25.

Run the Terraform checks from `terraform/`:

```sh
terraform init -backend=false
terraform fmt -check -recursive
terraform validate
```

## 3. In-progress changes and identified gaps

> The items in this section describe the current working-tree delta and known limitations; they should not be read as completed, committed functionality.

### Rule analytics

The uncommitted `FraudRuleCategory`, `RuleStatsResponse`, `FraudRuleEngine.allRules()`, category metadata, and `GET /api/v1/rules/stats` extend the service contract. Focused query/controller tests cover active-versus-all counts, unknown-category fallback, and role denial; existing rule-metadata response fixtures were updated.

Category increments now use `Map.merge` with `Long::sum`, and the service tests assert zero entries for every category, mixed active/disabled counts, and unknown/null-name fallback. The full category-stat behavior is covered in `docs/specs/01-harden-in-progress-delta.md`; IntelliJ inspection and the Maven coverage gate remain unverified.

### Frontend and BFF

The frontend adds SSO login, role-permission mapping, a dashboard with actionable transaction metrics and per-evaluation rule details, rule-change proposals, approval/rejection actions, and a read-only system audit view. Its BFF forwards these through authenticated, CSRF-protected routes and records successful SSO sign-in/sign-out. API-key administration mutations remain backend-only; their changes are included in audit events. The workspace navigation uses distinct selected-state border colors for rules, proposals, system audit, and evaluations.

Rule and API-key audits use JPA entities/repositories and a JPA-startup initializer for PostgreSQL append-only triggers; do not add Flyway. Proposal workflow rows are mutable state, while each successful proposal transition is recorded in immutable audit rows. See `docs/specs/02-dual-control-audit.md` for the precise contract and outstanding persistence verification.

### Compose and local setup

The Compose delta adds Keycloak and the React/Express frontend-BFF to the default stack, with static container IPs/host mappings. The BFF uses internal Compose service endpoints while preserving Keycloak's browser-facing `localhost:8180` issuer. Kafka UI maps both Kafka and Schema Registry explicitly. Podman Compose startup initially failed because a host Vite process occupied port `5173`; after stopping that specific process, the default stack started. The rebuilt frontend and fraud-service containers were recreated without dependencies and both report healthy. Frontend `/healthz` returned `UP`, `/` returned HTTP 200, and `/auth/login` returned a 302 to the public Keycloak authorization URL. The frontend healthcheck was changed to use `wget` because Podman split the inline Node expression into invalid command arguments. Keycloak discovery previously returned `200`, and Kafka UI's topic API returned `200` with `transaction.received` and `transaction.received.DLT`. The PostgreSQL and Pact named volumes retained their names, creation timestamps, mountpoints, and database-container attachments; no volumes were removed or pruned. The user confirmed interactive SSO sign-in before the latest sign-in audit instrumentation. The new mocked callback tests pass, but the updated callback and Redis-backed session have not yet been exercised against the running stack. The transaction-service container reports unhealthy because its image healthcheck cannot connect to localhost:8080; its application health and intended healthcheck port still need investigation. Verify that the fixed subnet does not collide with host networks. Keep the existing risk-management API key in the root `.env`; do not rotate it while reusing the database volume. Ensure local `.env` and `frontend/.env.local` files, generated `dist`, and build artifacts remain untracked or ignored as appropriate. Do not remove persistent database volumes.

### CI and dependency changes

Frontend tests/build are now gated, Spring Cloud is upgraded from 2024.0.1 to 2025.0.0, and README/ADR setup notes changed. Confirm the dependency upgrade against the Spring Boot 3.5.3 baseline. Keep the Java-22 PIT workaround isolated from the Java-25 production build.

### Test gaps

- Vitest HTTP tests cover BFF routes with stub sessions and mocked upstream calls, including CSRF, role checks, error handling, API-key non-leakage, and mocked valid OIDC callback audit forwarding. The user confirmed successful interactive SSO sign-in before the latest callback instrumentation; a real Keycloak authorization-code/PKCE exchange and Redis-backed session lifecycle for the updated code remain unverified.
- The PostgreSQL Testcontainers append-only tests cover update/delete/truncate but have not yet completed successfully with the current Podman/Testcontainers API configuration. The Maven verify/JaCoCo gate and IntelliJ inspections also remain pending.
- Audit persistence tests should verify each action type and confirm that raw API keys/hashes never enter before/after snapshots.
- Podman Compose runtime checks verified frontend health/UI responses, the public Keycloak discovery/login redirect, Kafka UI topic loading, and the names, creation timestamps, mountpoints, and database-container attachments of the PostgreSQL/Pact volumes. The user confirmed successful interactive sign-in before audit callback instrumentation; verify the rebuilt callback and Redis-backed session lifecycle against the running stack.

### Explicit product gaps

The evaluation audit trail remains separate from the system-change audit. The first 100 system audit events and proposals are displayed without interactive pagination. API-key management has no frontend write interface. These are documented scope boundaries; add pagination or key-management UI only through a separately scoped decision.

## 4. Recommended task backlog

1. **Complete verification for specs 01/02.** Run Java unit/slice tests, the 80% JaCoCo verify gate, IntelliJ inspections, and the PostgreSQL append-only Testcontainers suite using the Podman-compatible API configuration.
2. **Complete Compose authentication verification.** Verify that the instrumented OIDC callback records sign-in, sign-out records after state validation, and Redis sessions continue to work; the rebuilt frontend and fraud-service containers are healthy, but the updated real callback remains unverified.
3. **Close integration and audit evidence gaps.** Add real Keycloak/Redis session-flow coverage if release-required; verify persisted audit fields/action types and prove key material is absent from snapshots.
4. **Maintain documented UI boundaries.** The current first-page-only proposal/audit display and backend-only API-key administration are explicit scope limits; create a separate spec before expanding them.
5. **Validate remaining delivery changes.** Run the prescribed Terraform checks and confirm the Spring Cloud/Boot version pairing; keep local secrets and generated outputs out of version control.
