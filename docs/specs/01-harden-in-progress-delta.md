# Task 01: Harden In-Progress Rule Category Analytics & Frontend/BFF Delta

## Status
- **Phase:** Implementation present; Maven/CI and frontend verification passed; IntelliJ inspections remain unverified; JaCoCo line coverage is 90.04% (696/773 lines, developer-supplied CI #99 CSV)
- **Target Layer:** `all` (`fraud-service` + `frontend`)

## Implementation and Verification Notes
- Rule-category behavior is implemented with zero-valued entries for every category, `OTHER` fallback for unknown/null names, and distinct total versus active counts. Unit tests cover empty registries, mixed active/disabled rules, and fallback cases; controller tests cover role-gated access.
- The BFF tests use Vitest with Node's HTTP server/fetch (no Supertest dependency), a stub session middleware, and mocked upstream fetch. They cover CSRF rejection, permission checks, upstream failures, API-key forwarding without response leakage, and proposal/audit forwarding. They do **not** run a real Keycloak authorization-code/PKCE exchange or a Redis-backed session lifecycle.
- Dashboard total/flagged/blocked metrics navigate to paginated evaluation results; transaction rows expand into the evaluation's rule-result breakdown. The active-rules metric links to the rules table. Workspace navigation indicates the selected section with a distinct color-coded border. Vitest interaction coverage verifies filtering, detail retrieval, and navigation selection.
- Frontend tests/build have passed. Developer-run Maven clean verify reported 274 tests (0 failures/errors; 2 skipped) and the configured JaCoCo gate passed; hosted CI #99 also passed Build, Test & Coverage. The exact line-coverage percentage and IntelliJ inspection of modified Java classes have not been supplied. The targeted test command alone would not establish the coverage gate.

## Scope
- **Modules:** `fraud-service`, `frontend`
- **Key Entry Points (Use IntelliJ MCP Lookup):**
  - Java: `FraudRuleCategory`, `RuleStatsResponse`, `FraudRuleEngine`, `FraudRuleQueryService`, `FraudRuleController`
  - Java Tests: `FraudRuleQueryServiceTest`, `FraudRuleControllerTest`
  - Frontend/BFF: `frontend/server/` (Express BFF routes, CSRF/session middleware), `frontend/src/` (navigation/UI labels, Vitest suites)

## Requirements
1. **Eliminate Null Unboxing & Harden Rule Category Stats (`fraud-service`):**
   - Fix the IntelliJ inspection warning for possible null unboxing when incrementing category counts in `FraudRuleQueryService`.
   - Ensure `GET /api/v1/rules/stats` returns all `FraudRuleCategory` entries (including zero-count categories) and gracefully handles unknown/unmapped rules.
   - Add unit and controller slice tests verifying zero-count categories, active vs. disabled rule combinations, unknown category fallback, and `RISK_MANAGER` / `ADMIN` role enforcement.
2. **Align UI/BFF Contract & Add BFF Integration Tests (`frontend`):**
   - Audit uncommitted UI navigation/buttons against `docs/specs/BASELINE.md`—remove or clearly label any non-wired write/approval/key-management actions so the UI does not imply unimplemented features.
   - Add Vitest BFF HTTP integration tests (using Node HTTP/fetch; Supertest is optional) verifying CSRF rejection on state-changing routes, SSO role permission enforcement, upstream error handling, and proof that the backend API key never leaks into browser responses. Clearly distinguish stub-session route tests from real OIDC/Redis integration coverage.
   - Keep the dashboard metrics and workspace navigation actionable: total/flagged/blocked evaluations open the corresponding evaluation list, active rules open the rules list, and transaction rows expose full rule-result details.

## Constraints & Guardrails
- Keep `FraudEvaluationEntity` immutable and append-only.
- Keep authorization and customer-scope checks in service/security layers, never in controllers or repositories.
- Keep OIDC sessions server-side and backend API keys strictly in BFF environment variables.
- Maintain >= 80% line coverage in `fraud-service`.

## Out of Scope
- Do NOT implement the full dual-control proposal/approval persistence workflow yet (deferred to `docs/specs/02-dual-control-audit.md`).
- Do NOT modify `api-gateway` or `fraud-common` Avro schemas.
- End-to-end OIDC/PKCE, Keycloak realm import, and Redis session-store integration tests are not part of this focused BFF route-test scope; track them separately if required for release readiness.

## Verification Criteria
- [ ] `mvn -pl fraud-common,fraud-service test -am -B` passes and IntelliJ inspection reports no warnings on modified classes.
- [x] Maven `verify` passed the configured `fraud-service` >=80% JaCoCo line-coverage gate (developer-run PR-ready gate and hosted CI #99); 90.04% line coverage confirmed (696/773 lines, developer-supplied CI #99 CSV). The separately worded module-specific command was not independently evidenced.
- [x] `cd frontend && npm test && npm run build` passes, including BFF audit-event and dashboard transaction-navigation coverage.
- [ ] Add/track a separate integration test for actual OIDC callback/PKCE and Redis-backed session creation, persistence, and logout if those flows are release acceptance criteria.
