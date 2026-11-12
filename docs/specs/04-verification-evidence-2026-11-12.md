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


## Live browser and API verification — 2026-11-12 (developer-observed)

These checks were performed by the developer against the **running Docker Compose stack** (not the stopped Podman containers). Docker reported nine running application containers, including healthy PostgreSQL, fraud-service, API gateway and frontend. PostgreSQL reported a normal shutdown in its logs before the Docker/Podman engine mismatch was identified. The prior environment note about no container operations refers only to the earlier evidence update, not to this subsequent manual runtime verification.

| Check | Status | Evidence and limits |
| --- | --- | --- |
| Real Keycloak browser login/logout | PASS — manual smoke | Developer used the frontend and signed in with the proposer and a distinct approver (`local-approver`); browser audit view showed sign-in/out events. This does not independently prove PKCE/state rejection or Redis session storage. |
| Maker-checker self-approval prevention | PASS — manual smoke | Original proposer attempting to approve their own proposal received HTTP 403; proposal remained PENDING. |
| Independent proposal approval | PASS — manual smoke | Distinct approver approved proposals via browser; UI showed APPROVED and `RULE_APPROVED` audit entries. Original observed proposal IDs: `867ece10-de68-497e-ae73-46e7dbc690c1` and `26ba5f46-779a-4110-a346-38112d4f85b9`. These observations do not establish all database-level audit snapshot/correlation/UTC invariants. |
| Approved rule configuration persisted | PASS — live PostgreSQL read | `docker-compose exec -T postgres ... psql` queried `rule_config` joined to `rule_config_parameters`: `AMOUNT_THRESHOLD`, `enabled=t`, `weight=50`, `param_key=threshold`, `param_value=599000`, `updated_at=2026-11-12 13:40:08.209455+00`. Developer confirmed **599000** was the latest approved proposal threshold. |
| Runtime threshold equality | PASS — live API | `POST http://localhost:8080/api/v1/evaluations/assess` with a valid `X-API-Key`, amount **599000**: `AMOUNT_THRESHOLD.triggered=false`, score 0; overall `APPROVED`, riskScore 0. Evaluation ID `5ca9846d-903d-48b1-96cf-52cd92593571`; evaluated `2026-11-12T15:52:01.430523669Z`. |
| Runtime threshold exceeded | PASS — live API | Same API, amount **599001**: `AMOUNT_THRESHOLD.triggered=true`, score 50, reason `Amount 599001 exceeds threshold of 599000`; overall `FLAGGED`, riskScore 50. Evaluation ID `0fea8139-ca0e-4947-b301-032ce323a7ec`; evaluated `2026-11-12T15:52:02.191141993Z`. |
| Live Redis-backed BFF session and invalid OIDC state | NOT VERIFIED | Successful browser login/logout alone does not prove Redis session persistence, invalid-state rejection, logout invalidation in Redis, or automated callback coverage. |
| Rule configuration persistence across fraud-service restart | NOT RUN | Runtime evaluations were performed against the currently running service; no restart verification is claimed. |

The two API responses each returned nine per-rule results; only `AMOUNT_THRESHOLD` triggered in the second evaluation. The terminal printed `jq: parse error: Invalid numeric literal` **after** each valid JSON response because the command piped `curl -w 'HTTP ...'` non-JSON status text into `jq`. This is a CLI formatting error, not evidence of an API failure. The HTTP status codes for these two POST requests were not captured in the provided output.

### Acceptance-criteria reconciliation (current evidence)

- **Supported by evidence:** 20 workflow regression tests; PR-ready wrapper fail-closed negative probes; Java/frontend verification; CI #82; three PostgreSQL audit mutation-rejection tests; four fraud-service integration tests; live maker-checker smoke; approved-rule persistence and runtime threshold boundary.
- **Still open or only partially supported:** installed Conductor runtime syntax and all four workflow semantics beyond tested cases; exact JaCoCo percentage/report inspection; IntelliJ inspections; full audit actor/state snapshots, correlation IDs, UTC and secret absence; real Redis-backed session persistence, PKCE/state rejection and logout invalidation; automated OIDC/Redis lifecycle; specs 01–03 checkbox-by-checkbox reconciliation; PIT mutation score.
- **Security limitation:** local PostgreSQL `frauduser` is a superuser; tests do not establish tamper resistance against privileged database actors.
- **Merge decision:** draft PR #1 remains open. No production-readiness claim and no merge approval are implied by these passing functional tests.


### Redis-backed logout smoke test — developer-observed, 2026-11-12

- Developer opened `http://localhost:5173/bff/session` after application logout. Screenshot showed `{"error":"UNAUTHENTICATED","message":"Sign in is required."}`. HTTP response status was not independently captured; response body confirms BFF unauthenticated handling.
- `docker-compose exec -T redis redis-cli --scan --pattern 'fraudops:sess:*' | wc -l` returned **3** before and **2** after logout. The one-key reduction is consistent with Redis-backed session destruction, but the specific browser cookie/session ID was not correlated with the removed key, and concurrent expiry/activity cannot be ruled out.
- **PASS — manual unauthenticated-after-logout smoke; PASS — observed Redis session count decrease.** **PARTIAL — Redis-backed lifecycle** until key-level correlation, refresh persistence and invalid OIDC state/PKCE callback coverage are verified. No secrets, cookie values or session payloads were recorded.


### Unsolicited OIDC callback rejection — developer-observed, 2026-11-12

- In a new incognito browser window, developer visited `http://localhost:5173/auth/callback?code=invalid&state=invalid` without first starting an OIDC login.
- Screenshot displayed exactly: `The sign-in session expired. Start sign-in again.` This matches the BFF `/auth/callback` guard when `req.session.oidc` is absent.
- **PASS — manual rejection of callback with no login-flow session.** The HTTP status code was not captured from the browser screenshot (source code specifies 400). This does **not** test mismatched `state` during an active login, PKCE verifier enforcement, or automated OIDC callback integration coverage.


### Active-login invalid callback smoke test — developer-observed, 2026-11-12

- Developer started OIDC login in an incognito browser, reached the Keycloak login screen, and in the same incognito session requested `http://localhost:5173/auth/callback?code=invalid&state=incorrect-state`.
- Browser response body: `{"error":"UPSTREAM_FAILURE","message":"The requested service is temporarily unavailable."}`. Earlier `/bff/session` response in that incognito session was `{"error":"UNAUTHENTICATED","message":"Sign in is required."}`.
- **PASS — no authentication established by invalid callback; rejection observed.** **PARTIAL — precise invalid-state handling:** because both the authorization code and state were intentionally invalid, the generic error response does not isolate which validation failed. The screenshot does not show the HTTP status, though the current general Express error handler specifies 502.
- **Follow-up defect:** expected client-error handling for invalid OIDC callback (e.g. 400) is masked as generic `UPSTREAM_FAILURE`/502 by the BFF error handler. A targeted regression test and narrowly scoped error mapping should be considered; do not claim this proves PKCE or exhaustive state validation.


### Frontend regression verification after OIDC callback correction — developer-run, 2026-11-12

- Following BFF callback guard commit `5490a984e629ee267b313a8b9152fc2d7a7d10f7` and regression tests commit `b676d2f144fb858bb735a55b73ddaafa60e109ee`, developer ran `cd frontend && npm test -- --run && npm run build` locally.
- Vitest v4.1.12: **3 test files passed, 26 tests passed, 0 failed** (`server/authorization.test.js`: 4; `server/index.test.js`: 17; `src/App.test.tsx`: 5). TypeScript `tsc -b` succeeded; Vite v6.4.6 production build succeeded (30 modules transformed).
- The stderr `Connection refused` is from the intentional upstream transport failure test; the test passed and verifies safe 502 mapping.
- **PASS — local automated frontend tests and production build.** **NOT YET VERIFIED — live browser behavior with the updated running BFF image**; rebuilding the frontend container and rerunning the invalid-state browser callback is still required. CI for these new commits is not claimed.

## Environment and provenance

- Repository: `smtandabuzo/fraud-rule-engine`
- Feature branch: `spec/04-conductor-verification-hardening`
- Date: 2026-11-12
- Local runtime: Java 25 Temurin (developer-provided `JAVA_HOME`), Maven, npm, Conductor 0.1.45; exact npm/Node versions were not captured in the supplied output.
- CI environment: GitHub-hosted Ubuntu runners; Java 25 configured in workflow, Node 20 configured for frontend. Successful run #82 is the authoritative hosted CI result.
- No Docker Engine or Podman containers were started, modified or removed as part of this evidence update.

## Next execution boundary

The existing PostgreSQL append-only Testcontainers tests have now passed. Next, verify maker-checker/audit snapshots and live OIDC/Redis BFF flows, while retaining the explicit warning about the superuser development database role. Inspect current test coverage and configuration before executing further integration tests; do not modify persistent volumes or merge the draft PR.

### OIDC callback correction — verified in browser and regression tests, 2026-11-12

- During an active but unauthenticated Keycloak login flow, the developer opened `/auth/callback?code=invalid&state=incorrect-state` in the same incognito browser session. The updated BFF returned `{"error":"INVALID_OIDC_CALLBACK","message":"The sign-in response could not be verified. Start sign-in again."}`. Chrome DevTools Network showed **HTTP 400** for the callback document. **PASS — live invalid-state rejection and expected error response.** This supersedes the earlier 502 result for this specific scenario, but does not prove exhaustive OIDC or PKCE enforcement.
- After synchronising the feature branch, the first frontend test run produced **29/30 passing** because the unsolicited-callback test stub lacked a `req.session` object. Commit `10dca31827e64c99a14f3e4c3a0aee7a292030ce` corrected the test fixture without changing production code. The developer subsequently reported **3/3 test files and 30/30 tests passing**. **PASS — current frontend regression suite.**
- Frontend production build and Docker image build succeeded. Docker Compose V1 failed recreating the container with a `ContainerConfig` error; Compose V2 was used for recovery and the updated BFF behavior was observed in the browser. Latest hosted CI has not been independently verified.
- **Remaining:** latest-commit CI, full Redis/OIDC lifecycle and PKCE checks, other specification reconciliation and documented security limitations. Draft PR #1 remains open and unmerged.

### Latest hosted CI verification — run #99

- GitHub Actions CI run **#99**, ID `43260800202`, associated with evidence commit `62f7490a9c89286824b1803d8ba3ab291df8a5b4`, completed with **conclusion: success**.
- All four jobs completed successfully: **Build, Test & Coverage**; **Frontend Build & Tests**; **Terraform Format & Validate**; **Mutation Testing (PIT)**.
- **PASS — hosted CI at this commit.** PIT job success does not establish a specific mutation score; inspect PIT reports before reporting a percentage. Subsequent commits, if any, require their own CI verification.
- Remaining live checks include authenticated Redis-backed session persistence across browser refresh, complete OIDC/PKCE lifecycle coverage, and specification reconciliation. Draft PR #1 remains unmerged.

### Authenticated browser session continuity — developer-observed

- After signing in through Keycloak, the developer refreshed the Fraud Operations dashboard in the browser.
- Developer confirmed all three outcomes: **dashboard remained accessible**, **user remained signed in without a Keycloak redirect**, and **the same user identity remained displayed**.
- **PASS — live authenticated session continuity across browser refresh.** This observation supports session persistence in the running stack but does not by itself prove Redis persistence across a BFF restart, key-level correlation, or end-to-end PKCE enforcement. No cookie, session ID, or credential values were recorded.

### Authenticated session continuity across BFF restart — developer-observed

- Before the test, `docker compose ps frontend redis` showed `fraud-rule-engine-frontend-1` healthy (33 minutes uptime) and `fraud-rule-engine_redis_1` healthy (3 hours uptime).
- Developer was instructed to keep the authenticated browser session open, run `docker compose restart frontend` without restarting Redis, wait for frontend recovery, and refresh the existing browser tab. Developer subsequently confirmed **dashboard accessible**, **still signed in without Keycloak redirect**, and **same user identity displayed**.
- **PASS — authenticated session continuity following the instructed frontend-only restart scenario (developer-reported).** This is strong evidence consistent with external Redis-backed session persistence, but no post-restart container-status output or Redis key-to-session correlation was captured. It does not independently prove PKCE enforcement or all OIDC lifecycle paths. No session tokens or credentials recorded.

### Existing audit-event field completeness — developer-run read-only SQL

- Developer queried `system_audit_events` grouped by `action_type`, counting missing/blank `actor_id` and `correlation_id`, SQL/JSON null `actor_roles` and `before_state`/`after_state`, and null `occurred_at`, with earliest/latest timestamps.
- Results: `RULE_APPROVED` **2**, `RULE_PROPOSED` **2**, `USER_SIGNED_IN` **13**, `USER_SIGNED_OUT` **10**: **27 events total**. Every group reported **0** missing actors, correlations, roles, states and timestamps under the query's predicates. Earliest and latest event times were displayed with PostgreSQL `+00` offset.
- **PASS — inspected audit-field completeness across 27 existing rows.** This does not validate snapshot business correctness, role array/object content, correlation propagation, secrets absent from JSON, or immutable snapshots over time. PostgreSQL `timestamptz` and `+00` display alone do not prove application UTC configuration. Previously executed append-only mutation tests and maker-checker smoke are not repeated.

### Governance audit snapshot structure — developer-run read-only SQL

- Developer grouped existing `RULE_PROPOSED` and `RULE_APPROVED` audit rows, checking JSON object types, presence of `ruleName`, `enabled`, `weight`, `parameters` in both `before_state` and `after_state`, and inequality of the two snapshots.
- `RULE_PROPOSED`: **2/2** valid JSON object pairs, **2/2** before-field complete, **2/2** after-field complete, **2/2** changed snapshots.
- `RULE_APPROVED`: **2/2** valid JSON object pairs, **2/2** before-field complete, **2/2** after-field complete, **2/2** changed snapshots.
- **PASS — structural checks for all four existing governance-event snapshot pairs.** Not proof of business-transition semantic correctness, historical immutability beyond separately tested UPDATE/DELETE/TRUNCATE rejection, or absence of secrets in JSON. Do not repeat the existing maker-checker or audit mutation tests.

### Audit snapshot sensitive-field-name screening — developer-run read-only SQL

- Developer ran a recursive JSONB traversal over `before_state` and `after_state` of existing `system_audit_events`, including nested objects and arrays. It counted objects containing keys matching case-insensitive patterns for password, secret, token, API key, authorization, cookie, session ID, key hash, and credential; no JSON values were printed.
- Results: `RULE_APPROVED` **0**, `RULE_PROPOSED` **0**, `USER_SIGNED_IN` **0**, `USER_SIGNED_OUT` **0** suspicious objects. Previous query established **27 existing events** across these four types.
- **PASS — no matching credential-related JSON key names in the inspected records.** This is a heuristic screening result, not proof that secrets cannot appear under innocuous keys, in free-text values, in other tables/logs, or in future records. No API-key administration audit events were present in this sample. Source inspection shows `ApiKeyAdminService.keyState` selects metadata rather than raw key/hash, while `SystemChangeProposalService` includes configurable rule parameters without generic sensitive-value filtering. No application behaviour changed.

### Existing JaCoCo and PIT CI reports — run #99, no new tests executed

- Inspected GitHub Actions run `43260800202` (2026-11-12) artifact inventory and job logs. Existing artifact IDs: JaCoCo `13962833467` (`jacoco-report`, 402248 bytes), PIT `13964510461` (`pit-mutation-report`, 140876 bytes); neither expired at inspection.
- JaCoCo `Build, Test & Coverage` job `131331220884`: JaCoCo 0.8.13 generated the report and executed `check`; log states **`All coverage checks have been met.`** Thus the configured >=80% line gate passed. **Exact overall JaCoCo line-coverage percentage is not printed in the inspected log and remains unverified until report XML/CSV is read.**
- PIT `Mutation Testing (PIT)` job `131331221257`: log states **287 mutations generated, 213 killed (74% mutation score), 43 with no coverage, 87% test strength, 609/723 lines covered (84%) for mutated classes only, 656 test executions**. The PIT-specific 84% must not be represented as overall JaCoCo coverage.
- The JaCoCo ZIP artifact was downloaded via GitHub connector as `jacoco-report-run99.zip`, but report XML contents could not be parsed in the available runtime; no exact JaCoCo percentage is asserted. No build or test was rerun. These CI artifacts correspond to run #99 and do not prove checks on later documentation commits.

### Exact JaCoCo line coverage — developer-supplied CI #99 CSV

- Developer supplied `jacoco.csv` contents for Fraud Service (56 class rows). Summed `LINE_MISSED=77` and `LINE_COVERED=696`, giving **696 / (696 + 77) = 90.04%** line coverage (773 executable lines in the report). This exceeds the configured 80% minimum by **10.04 percentage points**.
- Source: developer-pasted JaCoCo CSV; arithmetic computed from its class rows. This is distinct from PIT's 84% coverage of mutated classes. Existing PIT CI #99 job log: **74% mutation score (213/287 killed), 87% test strength**.
- No tests rerun. Values apply to the existing CI #99 report, not necessarily later commits.
