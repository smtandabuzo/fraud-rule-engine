# Task 02: Immutable System-Change Audit & Dual-Control Proposal/Approval Workflow

## Status
- **Phase:** Backend and UI implementation present -> Persistence/integration verification pending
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

## Implementation and Verification Notes
- The current working tree contains JPA entities/repositories, proposal/audit services and controllers, the schema initializer, API-key audit calls, BFF sign-in/sign-out audit forwarding, and React proposal/audit views.
- `POST /api/v1/audit-events/activity` accepts only `USER_SIGNED_IN` or `USER_SIGNED_OUT`, requires the BFF's risk-manager/admin API key, and derives the actor and role snapshot from trusted BFF headers. Sign-in is not established locally if recording fails; sign-out is completed, but returns an explicit 503 after clearing the local session if audit persistence fails.
- Unit/slice tests cover proposal creation, approval/rejection, self-approval denial, endpoint authorization, and audit route contracts. The PostgreSQL Testcontainers append-only test covers update/delete/truncate but still requires a successful run against a compatible container runtime; previous execution was blocked by the Testcontainers/Podman API-version mismatch.
- The rebuilt `fraud-service` image has been deployed through Podman Compose and reports healthy. The frontend image was also deployed; `/healthz` returns `UP`, the UI returns HTTP 200, and `/auth/login` redirects to the public Keycloak authorization endpoint. Real OIDC callback, sign-in/sign-out audit persistence, and Redis-backed session behavior have not been verified against the running stack.
- Frontend route tests use mocked sessions/upstream calls. They do not prove the real Keycloak/Redis session flow. Frontend tests/build have passed; full Maven verification and the JaCoCo gate remain pending.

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
- [ ] PostgreSQL Testcontainers append-only tests pass for audit-row update/delete/truncate using the Podman-compatible Testcontainers API configuration.
- [x] Frontend tests/build cover BFF CSRF/role behavior, SSO audit-event forwarding, proposal/audit routes, and dashboard transaction navigation.
- [x] Focused Java and BFF tests verify accepted sign-in/sign-out types, reject unsupported activity types, enforce writer authorization, persist immutable actor snapshots, and forward events only on valid OIDC callbacks.
- [ ] Verify actor/roles, correlation IDs, timestamps, state snapshots, and absence of raw API keys/hashes in persisted audit records against PostgreSQL.
- [ ] Track real OIDC/PKCE plus Redis-backed session tests separately if they are required beyond the current route-level test scope.
