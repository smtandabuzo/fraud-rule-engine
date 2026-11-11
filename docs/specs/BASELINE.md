# Fraud Rule Engine Baseline

## 1. System Overview & Module Contracts

### Modules and event contracts

| Module | Contract |
|---|---|
| `fraud-common` | Owns Kafka topic constants and authoritative Avro schemas. Generate Java classes from `.avsc`; do not edit generated classes. |
| `transaction-service` | Publishes `TransactionReceived` to `transaction.received`. The schema carries transaction/customer/account/merchant identifiers, decimal-string amount, currency/location, optional IP, and timestamp-millis `occurredAt`. |
| `fraud-service` | Consumes transactions, evaluates rules, persists immutable evaluations, publishes `FraudEvaluationCompleted` to `fraud.evaluation.completed`, and serves REST APIs. The completed event carries evaluation/transaction/customer IDs, decision, score, and timestamp-millis `evaluatedAt`. `transaction.received.DLT` is also defined. |
| `api-gateway` | Reactive Spring Cloud Gateway/WebFlux ingress; do not add Spring MVC. |
| `frontend` | React/Vite UI served by a Node/Express BFF; browser requests use same-origin BFF routes. |

Schema Registry compatibility is backward per ADR-0001. Evaluation is idempotent by transaction ID; failed consumer work propagates to Kafka error handling rather than silently approving. Rules are independent Spring components, configured through `RuleConfigService`, and run concurrently. Scores cap at 100: 0-29 APPROVED, 30-69 FLAGGED, 70-100 BLOCKED.

### REST and gateway contracts

- Evaluations: `POST /api/v1/evaluations/assess`; `GET /api/v1/evaluations`, `/{evaluationId}`, and `/stats`. Listing is paginated and supports decision/customer filters; customer scope is enforced in service/security layers. Assessment returns 201; duplicate transaction IDs conflict.
- Rules: `GET /api/v1/rules`, `/configs`, `/stats`, and `/{ruleName}/config`; `PUT /api/v1/rules/{ruleName}/config` creates a proposal rather than applying a direct update. Proposal routes list, approve, reject, and submit changes under `/api/v1/proposals` and `/api/v1/rules/{ruleName}/proposals`.
- Administration/audit: `/api/v1/admin/keys` provisions/lists keys and rotates or changes status; `/api/v1/audit-events` reads events and `/activity` records user activity. Endpoints are role-gated in the service.
- Gateway routes `/api/**` to fraud-service, adds `X-Gateway-Source`, generates/propagates `X-Correlation-ID`, rejects missing/blank API-key headers, and leaves key validation and role enforcement to fraud-service. Redis token bucket is 200 replenish / 500 burst; circuit breaking has a structured fallback; transient retries are limited to GET.
- BFF owns OIDC/PKCE, Redis-backed server sessions, CSRF and SSO-role checks, and backend API calls. The backend API key remains in server environment; the browser receives an HttpOnly session cookie. UI includes evaluation/rule views, proposals, and a read-only system audit view.

## 2. Infrastructure & CI/CD

- Terraform provisions a three-AZ VPC, EKS and managed nodes, KMS/OIDC, Load Balancer Controller with IRSA, Multi-AZ PostgreSQL RDS, ACM/Route 53 validation, WAF v2, and three ECR repositories with scan-on-push and a 10-image lifecycle. Helm/Kubernetes provider dependencies require the documented two-pass apply. Remote S3 state and DynamoDB locking are documented as bootstrap guidance.
- Local Compose defines PostgreSQL, Redis, Kafka/Schema Registry, Jaeger, gateway/services, Keycloak, frontend/BFF, Kafka UI, Pact Broker, and monitoring. The user manages containers and images with Podman Desktop. Run Compose only through a Docker-compatible context/connection targeting Podman Desktop's engine; never target a separate Docker Engine or independently build, pull, remove, or otherwise manage images/containers. Ask the user to start required services/profile when runtime services are needed.
- `.github/workflows/ci.yml` gates frontend npm tests/build, Terraform init/format/validate, Java 25 Maven verify with JaCoCo artifacts, and PIT mutation testing (compiled at Java 22 due to PIT/ASM bytecode support). Pact publication/provider verification/deployability steps are conditional on broker secrets. No deployment job is defined in this workflow.
- `fraud-service` Maven verify enforces at least 80% JaCoCo line coverage at bundle level. Use Java 25 for normal Maven verification. Terraform checks run from `terraform/`: `terraform init -backend=false`, `terraform fmt -check -recursive`, and `terraform validate`.

## 3. Current In-Progress Changes & Identified Gaps

- Snapshot status: `.conductor/workflows/backfill-specs.yaml` is `AM` (staged empty add, unstaged content); feature-dev, generate-baseline, and pr-ready workflows plus `.github/copilot-instructions.md` are modified but unstaged. The SQL migration is `AD` (staged add, unstaged deletion), so it exists in the index but not the current working tree. Three screenshots are untracked.
- No application Java, Avro, gateway, frontend, Terraform, or GitHub Actions workflow source is changed in this snapshot. Existing product features should not be described as uncommitted work; the current delta is workflow/instruction automation and the conflicting SQL staging state.
- The PR-ready and feature-dev workflows route failed checks to a repair step, but their re-verification steps do not route on a nonzero exit. PR summary prints `PR Verification Passed` unconditionally. A still-failing rerun can therefore be reported as success. The baseline writer warns over 150 lines but does not enforce the limit. No workflow-specific tests/validation are included in the snapshot.
- The staged SQL migration conflicts with the documented no-Flyway/JPA-initializer approach. It also omits `USER_SIGNED_IN`/`USER_SIGNED_OUT` from its action constraint although the BFF emits those events, and its trigger covers update/delete but not truncate; the current JPA initializer installs update/delete and truncate triggers. Resolve index/worktree state and choose one persistence strategy before shipping.
- Existing BFF tests use mocked OIDC/upstream flows; they do not prove a live Keycloak authorization-code/PKCE exchange and Redis session lifecycle. IntelliJ inspections reported no issues in the inspected evaluation controller, gateway filters/config, BFF entry point/UI, and Terraform root file; this is not a substitute for build/runtime gates.

## 4. Recommended Task Backlog

1. Resolve the staged-versus-working-tree migration conflict. Keep persistence consistent with the JPA initializer/no-Flyway rule; align audit action coverage and append-only guarantees, then verify the PostgreSQL persistence tests.
2. Make every workflow re-verification failure terminate as failed; emit a success summary only after all required gates pass. Add YAML/workflow validation and enforce the baseline line limit rather than warning only.
3. Run focused Java tests, then Java 25 `mvn verify` and the 80% JaCoCo gate; run frontend tests/build and Terraform init/format/validate. Use Podman Desktop-compatible Testcontainers settings where PostgreSQL integration tests require a container.
4. Verify the updated BFF callback and Redis-backed session lifecycle against Keycloak, in addition to the mocked tests; retain server-only API-key handling and CSRF/role protections.
5. Reconcile workflow/instruction changes with the repository's operational conventions, and confirm only intended screenshots and generated artifacts remain untracked before merging.
