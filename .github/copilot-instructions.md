# Copilot Instructions

## Build & Verification
Run commands from the repository root unless noted. Use Java 25 (`JAVA_HOME=/home/sazi/.sdkman/candidates/java/25-tem`) for all Maven commands.
- **Full Java verify (tests + 80% JaCoCo gate in `fraud-service`):** `JAVA_HOME=/home/sazi/.sdkman/candidates/java/25-tem mvn verify -B --no-transfer-progress`
- **Fast Java unit/slice tests (no Docker):** `JAVA_HOME=/home/sazi/.sdkman/candidates/java/25-tem mvn -pl fraud-common,fraud-service,transaction-service,api-gateway test -am -B --no-transfer-progress`
- **Single Java test:** `JAVA_HOME=/home/sazi/.sdkman/candidates/java/25-tem mvn -pl fraud-service -am -Dtest=<ClassName> -Dsurefire.failIfNoSpecifiedTests=false test`
- **Frontend (Vitest + Vite):** `cd frontend && npm test -- --run && npm run build`
- **Containers and images:** The user manages containers and images with Podman Desktop. `docker compose` is acceptable only when its Docker-compatible connection/context targets Podman's engine managed by Podman Desktop; never start or target a separate Docker Engine. Do not independently build, pull, remove, or otherwise manage images/containers. When local services are needed, tell the user which services/profile to start.

## Architecture & Module Boundaries
- **Modules:** `fraud-common` (Kafka topics, authoritative `.avsc` Avro schemas), `transaction-service` (publishes `transaction.received`), `fraud-service` (evaluates rules, persists evaluations, REST API, publishes `fraud.evaluation.completed`), `api-gateway` (reactive Spring Cloud Gateway/WebFlux ingress).
- **`fraud-service` layers:** Controllers (HTTP, validation, mapping) -> Domain services (`FraudEvaluationService` for commands, `FraudEvaluationQueryService` with `@Transactional(readOnly = true)` for reads) -> Rule engine -> Repositories/Specifications. Keep authorization and customer-scope checks in service/security layers, never in controllers or repositories.
- **Gateway vs. Service:** `api-gateway` handles correlation IDs, rate limiting, circuit breaking, and API-key presence (strictly reactive—never add Spring MVC). `fraud-service` validates API keys, roles, and customer scope.
- **Frontend & BFF:** React UI served by a Node/Express BFF. Keep OIDC sessions server-side and backend API keys strictly in BFF env vars, never in browser code.

## Non-Negotiable Conventions
- **Avro schemas:** Edit `.avsc` files in `fraud-common/src/main/avro/` and run `generate-sources`; never edit generated Java classes. Keep schemas backward compatible and name events as completed facts (e.g., `TransactionReceived`).
- **Fraud rules:** Implement `FraudRule` as independent Spring `@Component` beans (evaluated concurrently on virtual threads; never coordinate across rules). Total score caps at 100 (`0–29` APPROVED, `30–69` FLAGGED, `70–100` BLOCKED). Persist/cache tunable weights and thresholds via `RuleConfigService`; never hard-code them.
- **Audit & Idempotency:** `FraudEvaluationEntity` is immutable and append-only; never mutate past evaluations. Deduplicate Kafka `transaction.received` redeliveries by unique transaction ID. Route transient consumer failures to retry/DLT—never silently approve failed evaluations.
- **Testing:** Match existing JUnit 5, Mockito, Spring MVC/JPA slice, Testcontainers (Java), and Vitest (frontend) patterns.