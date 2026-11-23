# Spec 11 — Playwright browser functional acceptance

**Workstream:** 1 of 7 (Playwright → Maker–checker → Prometheus/Grafana → OpenTelemetry/logging → Locust → BrowserStack → AWS/Kubernetes readiness). **Status: IN PROGRESS**, never mark workstream complete merely because mock-backed tests pass.

## Objective

Provide a small reproducible Chromium browser regression suite for the existing Fraud Operations React UI while preserving the distinction between **browser-contract checks with deterministic mock BFF responses** and **real Keycloak / Express BFF / Java / PostgreSQL / synthetic ISO end-to-end evidence**.

Do not create new fraud decisions, payment identities in retained databases, live payment transactions or rule proposals in the operator environment.

## Initial deliverables

- `frontend/playwright.config.ts` — real Chromium UI test configuration and failure traces/screenshots.
- `frontend/e2e/atm-history.spec.ts` — deterministic isolated BFF fixtures in each Playwright context. In this first PR: navigation, approved payment, blocked country, historical evidence absent, editor UI restriction and disconnected history.
- `.github/workflows/playwright-browser.yml` — opt-in path scoped PR/dispatch CI; audit existing frontend lockfile, launch Vite, install Chromium and run browser tests. Temporary pinned test-runner install without changing the app lockfile is **not** the eventual fully locked end-to-end build.
- No credentials, real payment RRNs or financial/customer data in fixtures, traces or uploaded reports.

## Acceptance cases

| ID | Browser behavior | Initial evidence gate |
| --- | --- | --- |
| PW-001 | Real Keycloak login, distinct authenticated users, logout | **DEFER to integrated isolated deployment**, not mocked |
| PW-002 | Exact core evaluation UUID and rules | Next focused browser PR |
| PW-003 | `/#atm-transactions` navigates to live panel | Isolated Chromium browser-contract test |
| PW-004 | Approved payment shows persisted fraud assessment, separate issuer `00`, three not-triggered rules | Isolated Chromium browser-contract test |
| PW-005 | Fraud-blocked payment shows issuer not persisted, triggered country, no fabricated unevaluated rule | Isolated Chromium browser-contract test |
| PW-006 | Historical payment missing evidence shows `UNAVAILABLE` (not fabricated approval) | Isolated Chromium browser-contract test |
| PW-007 | Editor role hides privileged ATM history UI | Mocked UI only; **actual BFF 403 verification is still OPEN** |
| PW-008 | Real signed identity maker→checker | **DEFER to Workstream 2**, independent Keycloak users + disposable policy DB |
| PW-009 | Forbidden self-approval and unsigned/forged assertion | **DEFER to Workstream 2**, actual HTTP 403 and zero DB writes |
| PW-010 | Payment-history HTTP 503 shows disconnected state | Isolated Chromium browser-contract test; real upstream dependency failure later |

## Mandatory gates

1. CI runs the test suite on the PR's **exact head SHA**; record number passed/failed, artifact links and revision. The browser tests do **not** prove real SSO sessions or database persistence.
2. Existing Vitest, TypeScript build and npm security audit remain enforced. Never suppress audit findings to get green browser CI.
3. Browser test artifacts must not reveal OIDC tokens, cookies, secrets, PAN, PIN, accounts or raw ISO messages. All mock fixtures use clearly synthetic E2E-only identifiers.
4. Only test the real live BFF/Keycloak integration in an isolated, disposable Compose project, not the operator's retained assessor PostgreSQL or effective rule policy.
5. CI must not use `docker compose down -v` against any retained deployment.
6. Keep future PRs focused, including tests/documentation/evidence updates; see [SPEC-CLOSURE-GATE](SPEC-CLOSURE-GATE.md).

## Remaining work to CLOSE Spec 11

- Complete PW-001/PW-002 and actual Keycloak+authenticated BFF/DB execution for the critical scenarios, with signed-identity actor negative checks handled in Workstream 2.
- Retain actual evidence of independent frontend BFF behavior and a new synthetic ATM RRN in a disposable environment; don't assert browser mocks as a terminal→DB→UI proof.
- Pin browser runner dependencies in a reviewed lockfile and exercise a local reproducible command.
- Record accessibility, cross-browser compatibility (Workstream 6) and consent/credential-handling boundaries.
- Record exact final CI/workflow SHA and test results. Tests in this PR may close **only the initial mock-backed browser-contract portion**.

## After Workstream 7: bounded resilience demonstrations

**Two presentations, not new production subsystems:** (1) one existing synthetic reversal/restart/recovery scenario illustrating uncertain `0430/91` and no fictitious financial compensation, and (2) one existing **fraud-service Spec 05** outbox commit-before-publish process-crash/retry proof with consumer-owned deduplication. Document evidence and do not build a new payment-owned outbox or trusted reversal authority merely to satisfy this demo roadmap.
