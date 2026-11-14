# Task: <Short Feature or Fix Name>

## Scope
- **Target Layer:** `java` | `frontend` | `all`
- **Modules:** e.g., `fraud-common`, `fraud-service`, `transaction-service`, `api-gateway`, `frontend`

## Key Entry Points (For IntelliJ MCP Lookup)
- List exact class names, Avro schemas, or React components to inspect first (e.g., `FraudRuleEngine`, `RuleConfigService`, `frontend/src/App.tsx`).

## Requirements
- [ ] Requirement 1 (concrete behavior, API contract, or rule score threshold)
- [ ] Requirement 2

## Constraints & Guardrails
- Avro schemas: Edit `.avsc` in `fraud-common/src/main/avro/` only; keep backward compatible.
- `fraud-service`: Keep `FraudEvaluationEntity` immutable/append-only; preserve idempotency on duplicate `transaction.received` events.
- `api-gateway`: Strictly reactive (WebFlux); never introduce Spring MVC.
- `frontend`: Keep API keys and OIDC session handling inside the Node/Express BFF.

## Out of Scope
- Explicitly list files or modules the agent must NOT touch in this task.

## Acceptance & Test Criteria
- [ ] Unit/slice tests added or updated in matching JUnit 5 / Vitest test suites.
- [ ] Edge cases covered (null inputs, duplicate events, boundary rule scores).

- [ ] Verify sensitive payment/customer data is masked or omitted in application logs, contextual fields and exception paths; link automated tests and CI evidence, and document any limitations.

## Mandatory specification closure gate

Follow [SPEC-CLOSURE-GATE.md](SPEC-CLOSURE-GATE.md). A specification cannot be marked complete unless its test-case catalogue, automated tests, verification evidence, and known limitations accurately reflect the implementation on the target branch. Record the exact head SHA and latest CI run; do not equate green CI with complete acceptance.
