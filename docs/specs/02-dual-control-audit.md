# Task 02: Immutable System-Change Audit & Dual-Control Proposal/Approval Workflow

## Status
- **Phase:** Implementation complete for the documented backend/UI scope; PostgreSQL append-only integration verification **PASSED (3/3)**. Remaining checks are explicitly identified below and do not invalidate that result.
- **Target Layer:** `all` (`fraud-service` + `frontend`)

## Scope
- **Modules:** `fraud-service`, `frontend`
- **Key Entry Points (Use IntelliJ MCP Lookup):**
  - Java: `RuleConfigService`, `FraudRuleController`, `SystemChangeProposalController`, `SystemAuditEventController`, `ApiKeyAdminService`, `SecurityConfig`, JPA entities/repositories, `SystemAuditEventSchemaInitializer`
  - Frontend/BFF: `frontend/server/index.js` (Express BFF routes + CSRF/session middleware), `frontend/src/` (rule/admin views and API client)

## Persistence and Contract Decisions
- Use JPA/Hibernate schema evolution only (`ddl-auto`); do not introduce Flyway or SQL migration files. `SystemAuditEventSchemaInitializer` installs PostgreSQL append-only triggers after JPA creates the audit table.
- `SystemAuditEventEntity` is immutable. Proposal rows are mutable workflow state; each successful transition must append a separate immutable audit event. Successful SSO sign-in/sign-out events are also recorded; ordinary page views and dashboard reads are intentionally excluded. The database guard must reject audit-row `UPDATE`, `DELETE`, and `TRUNCATE`.
- Rule proposals are available through both `POST /api/v1/rules/{ruleName}/proposals` (201) and the compatibility route `PUT /api/v1/rules/{ruleName}/config` (202); both create `PENDING` proposals and neither applies the rule change. Approve/reject return the resulting proposal; self-approval is denied with 403, and invalid repeated transitions conflict with 409.
- API-key provision/rotation/status changes are audited, but API-key administration UI/BFF write routes are not required here. Never place raw API keys, key hashes, or credentials in audit snapshots.
- Rule configuration and API-key administration are global resources; customer/tenant scoping is not applicable to these operations. Apply domain-service role checks and four-eyes enforcement (in addition to endpoint authorization); preserve customer-scope checks on customer-scoped APIs.
- The current UI fetches the first 100 proposals and first 100 audit events; interactive pagination and API-key administration UI are not included in this task.

## Verification status for assessment

**Verified (PASS):** PostgreSQL Testcontainers audit append-only enforcement (UPDATE, DELETE and TRUNCATE rejected; 3/3 tests, zero failures/errors/skips); live maker-checker self-approval rejection (HTTP 403) and distinct-user approval; 27 existing audit events with complete fields under the recorded SQL predicates; all four existing governance events with before/after JSON object snapshots and expected rule fields; zero credential-related JSON key-name matches in the existing audit snapshots. Maven `verify` and the configured JaCoCo gate passed; the exact JaCoCo line coverage is 90.04% (696/773 lines, developer-supplied CI #99 CSV).

**Partially verified:** Audit snapshot content has been checked for structure, field presence and differences, not full business-transition semantics. The credential-key screening cannot detect secrets under innocuous names or prove future-event safety. No live API-key administration audit events were present in the sampled database.

**Still outstanding:** PKCE-specific enforcement, automated end-to-end OIDC/Redis lifecycle coverage, and the JaCoCo line coverage (90.04% confirmed from CI #99 CSV). These are distinct from the **completed PostgreSQL append-only integration tests**.

Detailed command output, provenance and limitations: `docs/specs/04-verification-evidence-2026-11-12.md`.

## Implementation and Verification Notes
- The current working tree contains JPA entities/repositories, proposal/audit services and controllers, the schema initializer, API-key audit calls, BFF sign-in/sign-out audit forwarding, and React proposal/audit views.
- `POST /api/v1/audit-events/activity` accepts only `USER_SIGNED_IN` or `USER_SIGNED_OUT`, requires the BFF's risk-manager/admin API key, and derives the actor and role snapshot from trusted BFF headers. Sign-in is not established locally if recording fails; sign-out is completed, but returns an explicit 503 after clearing the local session if audit persistence fails.
- Unit/slice tests cover proposal creation, approval/rejection, self-approval denial, endpoint authorization, and audit route contracts. PostgreSQL Testcontainers append-only tests executed successfully: 3 tests, 0 failures/errors/skips (UPDATE/DELETE/TRUNCATE rejection). The earlier Podman API mismatch was resolved for this test run.
- The earlier Podman Compose health checks remain recorded. Later developer-run checks used Docker Compose V2: real Keycloak browser login, sign-in/out audit persistence (13 sign-ins, 10 sign-outs), invalid-state callback HTTP 400, Redis logout count decrease, authenticated refresh continuity and BFF-only restart continuity were observed. These manual results do not prove PKCE or complete automated OIDC/Redis integration.
- Frontend route tests use mocked sessions/upstream calls. They do not prove the real Keycloak/Redis session flow. Frontend tests/build passed (latest reported 30/30 Vitest). Maven `verify` and configured JaCoCo gate passed; exact JaCoCo line coverage is 90.04% (696/773 lines, developer-supplied CI #99 CSV).

## Requirements
1. **Append-Only System-Change Audit Log (`fraud-service`):**
   - Introduce an immutable, append-only `SystemAuditEventEntity` (JPA entity/repository plus PostgreSQL triggers installed by the JPA startup initializer; no Flyway) recording actor ID, actor roles, action type (`USER_SIGNED_IN`, `USER_SIGNED_OUT`, `RULE_PROPOSED`, `RULE_APPROVED`, `RULE_REJECTED`, `KEY_PROVISIONED`, `KEY_ROTATED`, `KEY_STATUS_CHANGED`), target resource ID, before/after JSON state, correlation ID, and UTC timestamp. Do not include raw API keys or hashes in snapshots. Do not log routine page views or dashboard reads.
   - Expose read-only paginated audit query endpoint `GET /api/v1/audit-events` restricted to `AUDITOR`, `RISK_MANAGER`, and `ADMIN`.
   - Record only successful, verified SSO sign-in/sign-out through `POST /api/v1/audit-events/activity`; restrict writes to `RISK_MANAGER`/`ADMIN` API keys, derive actor identity/roles from the BFF's authenticated actor headers, and accept no activity types beyond `USER_SIGNED_IN` and `USER_SIGNED_OUT`.
2. **Dual-Control Proposal & Approval Workflow (`fraud-service`):**
   - Ensure `PUT /api/v1/rules/{ruleName}/config` and `POST /api/v1/rules/{ruleName}/proposals` create a `PENDING` change proposal rather than immediately mutating `RuleConfigService`; retain their respective 202 and 201 responses.
   - Add `POST /api/v1/proposals/{proposalId}/approve` and `POST /api/v1/proposals/{proposalId}/reject` requiring `RISK_MANAGER` or `ADMIN`; reject non-pending state transitions with 409. A rejection reason is optional.
   - Enforce four-eyes separation in the domain service layer: reject self-approval (`approverId == proposerId`) with `403 Forbidden` and record every successful proposal transition in the immutable audit log. Repeated transitions from a non-pending state return `409 Conflict`.
3. **BFF & UI Wiring (`frontend`):**
   - Add authenticated, CSRF-protected BFF routes for listing proposals, submitting rule-change proposals, approving/rejecting proposals, and viewing audit events—keeping the backend API key strictly in BFF env vars.
   - Update React UI views to submit proposals, prevent self-approval actions in the UI, and display the immutable audit log. The current view shows the first 100 rows; pagination and key-management UI are explicitly out of scope.

## Constraints & Guardrails
- Keep `FraudEvaluationEntity` and `SystemAuditEventEntity` strictly immutable and append-only (no SQL `UPDATE`/`DELETE` paths).
- Enforce authorization and four-eyes self-approval checks in the domain service layer, never solely in controllers or UI; apply tenant/customer scope where the target resource is scoped (these rule and API-key operations are global).
- Maintain >= 80% line coverage in `fraud-service` (`mvn verify`).

## Out of Scope
- Do NOT alter `fraud-common` Avro schemas (`TransactionReceived`, `FraudEvaluationCompleted`) or `api-gateway` WebFlux routing.

## Verification Criteria
- [ ] `mvn -pl fraud-common,fraud-service test -am -B` passes with unit/slice tests covering self-approval rejection, dual-control transitions, and audit endpoint authorization.
- [ ] `mvn -pl fraud-common,fraud-service verify -am -B` passes the `fraud-service` 80% JaCoCo line-coverage gate.
- [x] PostgreSQL Testcontainers append-only tests passed for audit-row UPDATE/DELETE/TRUNCATE rejection (3/3, zero failures/errors/skips; compatible runtime).
- [x] Frontend tests/build cover BFF CSRF/role behavior, SSO audit-event forwarding, proposal/audit routes, and dashboard transaction navigation.
- [x] Focused Java and BFF tests verify accepted sign-in/sign-out types, reject unsupported activity types, enforce writer authorization, persist immutable actor snapshots, and forward events only on valid OIDC callbacks.
- [ ] PARTIAL — PostgreSQL checks found 27/27 existing events with nonblank actor/correlation and non-null role/state/timestamp fields; 4/4 governance events had expected before/after JSON rule keys and changed snapshots; recursive credential-related JSON key-name screening returned zero. Semantic correctness, values stored under benign keys, and live API-key administration audit events remain unverified.
- [x] Real OIDC/PKCE and Redis-backed session testing is tracked separately: manual Keycloak login, invalid-state HTTP 400, logout and session continuity passed; PKCE-specific enforcement and automated full-lifecycle integration remain open (see Spec 04 evidence).
