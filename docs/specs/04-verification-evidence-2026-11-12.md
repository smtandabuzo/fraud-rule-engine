# Specification 04 — Verification evidence (2026-11-12)

## Scope and evidence policy
This record separates observed local command output (provided by the developer), GitHub-hosted CI results (checked through GitHub Actions), and integration checks that have not been run. A successful CI job does not by itself prove live PostgreSQL, OIDC or Redis behaviour.

## Verified results

| Gate | Status | Evidence | Limits |
| --- | --- | --- | --- |
| Workflow static/runtime-status regression suite | PASS | Developer ran `python3 -m unittest discover -s tests/workflows -p 'test_*.py'`: 20 tests, 0 failures/errors, 0.054s | Static/unit tests are not live service integration tests |
| PR-ready Java gate | PASS | Developer ran `python3 scripts/verify-pr-ready.py`; Conductor `full_java_verify` ran Java 25 Maven `verify`, exit 0, 69.33s | Java warnings were printed; see underlying Maven reports for coverage figures |
| PR-ready frontend gate | PASS | Same invocation: `npm ci`, `npm audit --audit-level=moderate`, `npm test -- --run`, `npm run build`; exit 0, 6.61s | BFF tests identify stub sessions, not real OIDC/Redis |
| PR-ready terminal interpretation | PASS | Wrapper printed `PASS: Verified Java, frontend, PR summary, and successful termination`; event log `/tmp/conductor/conductor-fraud-rule-engine-pr-ready-20261112-132315-8e2580a1.events.jsonl` | Wrapper protects against Conductor 0.1.45 incorrectly returning success after a failed terminal |
| Failed Java and frontend retries | PASS | Developer executed isolated negative probes; wrapper rejected both with exit 1 | Fixture-based negative paths, not real Maven/npm failures |
| Maven test discovery | PASS | Earlier developer-run Maven clean verify: 274 tests reported, 0 failures, 0 errors, 2 skipped; fraud-service 245, transaction-service 9, api-gateway 20 | Skipped tests remain skipped |
| GitHub Actions CI #82 | PASS | [Run #82](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43209705452): all four jobs succeeded | CI is not evidence of live SSO/Redis or PostgreSQL policy enforcement |

### CI #82 job evidence

- `Frontend Build & Tests`: success (job 131153875835). The workflow includes npm install, moderate-or-higher dependency audit, tests and build.
- `Terraform Format & Validate`: success (job 131153876353).
- `Mutation Testing (PIT)`: success (job 131153876559). This proves job success, **not a specific mutation score**.
- `Build, Test & Coverage`: success (job 131153876607).

CI #82 uploaded these artifacts, available from the run while retained:
- `surefire-reports` (artifact 13941385009)
- `jacoco-report` (artifact 13941030280)
- `pit-mutation-report` (artifact 13939993978)
- `pact-contracts` (artifact 13939279727)

Previous CI runs #79–#81 failed at the frontend dependency audit on the committed vulnerable Vitest dependency chain. CI #82 is the first confirmed green run after the dependency fix.

## Outstanding / blocked evidence

| Requirement | Status | Required proof |
| --- | --- | --- |
| PostgreSQL append-only audit enforcement (UPDATE, DELETE, TRUNCATE) | PASS — runtime rejection tested in disposable PostgreSQL 16 Testcontainer | `SystemAuditEventAppendOnlyTest`: 3 run, 0 failures, 0 errors, 0 skipped, 8.829s. Does not establish resistance to privileged database-role tampering. |
| Maker-checker and immutable audit snapshots | BLOCKED — no live database evidence supplied | End-to-end database assertions for transitions, actor/state snapshots, correlation IDs and UTC timestamps |
| Real Keycloak OIDC authorization-code + PKCE callback | BLOCKED — no live SSO evidence supplied | Browser/BFF callback flow against running Keycloak, including rejected invalid state and successful session |
| Redis-backed session lifecycle and logout | BLOCKED — no live Redis evidence supplied | Verify session persistence in Redis, cookie security, logout invalidation and activity/audit forwarding |
| Specs 01–03 outstanding checkboxes | OPEN | Reconcile each checkbox against exact test, log, report or blocker; do not infer completion from CI green |
| Mutation score | NOT ASSESSED | Inspect uploaded PIT report before claiming a percentage |

## Local integration evidence added after CI #82

- PostgreSQL 16 local instance: `system_audit_events` and `system_change_proposals` exist; `prevent_system_audit_event_mutation()` unconditionally raises `system_audit_events is append-only`; UPDATE/DELETE and TRUNCATE triggers are both enabled (`tgenabled = O`).
- Developer ran existing `SystemAuditEventAppendOnlyTest` using Testcontainers against a disposable PostgreSQL instance. Surefire output: **Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 8.829 s**. This proves the three mutation-rejection tests ran and passed, rather than being skipped.
- Persistent development database connection uses `frauduser` with `is_superuser=on`, a separate hardening concern. The passing tests do **not** prove a superuser cannot disable or replace triggers. Restricted runtime roles and their permissions remain unverified.
- Local Redis responded `PONG`; Keycloak `fraud-local` OIDC discovery endpoint returned HTTP 200. Neither result proves BFF login, PKCE callback, session persistence or logout.

- Developer subsequently ran `FraudServiceIntegrationTest` against disposable PostgreSQL and Redis Testcontainers (Kafka publisher mocked). Surefire output: **Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 20.82 s**. Tests cover Spring context loading, assessment HTTP 201, missing API key HTTP 401, and duplicate transaction HTTP 409. Combined with audit tests: **7 tests executed, 0 failures/errors/skips**. This does not prove real Keycloak login or BFF session persistence.

## Environment and provenance

- Repository: `smtandabuzo/fraud-rule-engine`
- Feature branch: `spec/04-conductor-verification-hardening`
- Date: 2026-11-12
- Local runtime: Java 25 Temurin (developer-provided `JAVA_HOME`), Maven, npm, Conductor 0.1.45; exact npm/Node versions were not captured in the supplied output.
- CI environment: GitHub-hosted Ubuntu runners; Java 25 configured in workflow, Node 20 configured for frontend. Successful run #82 is the authoritative hosted CI result.
- No Docker Engine or Podman containers were started, modified or removed as part of this evidence update.

## Next execution boundary

The existing PostgreSQL append-only Testcontainers tests have now passed. Next, verify maker-checker/audit snapshots and live OIDC/Redis BFF flows, while retaining the explicit warning about the superuser development database role. Inspect current test coverage and configuration before executing further integration tests; do not modify persistent volumes or merge the draft PR.
