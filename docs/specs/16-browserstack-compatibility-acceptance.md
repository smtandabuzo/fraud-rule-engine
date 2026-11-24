# Spec 16 — BrowserStack ATM UI compatibility acceptance

**Workstream:** 6/7. **Status:** WINDOWS CHROME SINGLE-SCENARIO SMOKE PASSED (GitHub CI); FULL FOUR-PLATFORM MATRIX NOT RUN. This is intentionally independent of Spec 15's open latency failure.

## Verified initial Windows Chrome smoke — 24 November 2026

- **GitHub Actions:** [#45412795042](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45412795042), conclusion **SUCCESS**, one attempt; completed on `main`.
- **Exact tested SHA:** `8e454db8fd91af779299b6aa806322b51c121d88` (PR #68 squash merge).
- **Job:** `Synthetic React ATM UI on BrowserStack`, successful.
- **Explicit successful step:** `Run selected synthetic ATM UI compatibility contract on remote browsers`. Credential checks, npm audit, TypeScript/build, SDK install, private configuration, credential deletion, and artifact upload also succeeded.
- **GitHub artifact:** `spec16-browserstack-manifest-45412795042` (artifact ID `14930506031`; GitHub reports 14-day retention through **8 December 2026**). The exact archived `environment.txt` declares `test_mode=smoke`, `platforms=Windows Chrome only; PW-003`, and synthetic React BFF browser-contract scope.
- **What this proves:** the one-scenario Windows Chrome BrowserStack step returned success at the recorded SHA. **Not yet independently inspected:** BrowserStack dashboard session ID, device-level screenshots/recording, precise per-test Playwright log details. Do not claim these fields or all-device certification from the GitHub manifest alone.
- **Disposition:** **PASS — Windows Chrome initial smoke only.** The remaining platform/scenario matrix is **NOT_RUN** until a separate manual `test_mode=full` execution is recorded.

## Scope and explicit limitations

The workflow supports **manual opt-in** and one narrowly gated **single initial Chrome smoke on the approved main merge**. The one-time push trigger requires this workflow file to be modified and the unique commit marker `spec16-browserstack-smoke-trigger-20261124`; ordinary future pushes do not launch remote sessions. This BrowserStack Automate/Playwright test of the existing isolated React ATM browser-contract suite (`frontend/e2e/atm-history.spec.ts`). It uses deterministic fake BFF responses, fake user roles and synthetic RRNs. The tests verify navigation, display of approved/blocked/unknown evidence, role-based UI visibility, and disconnected-state presentation. **They do not demonstrate** production device support, true Keycloak login, BFF authorisation, persistence, ATM ISO traffic, maker-checker signing or accessibility conformance. Those require separate real-services and dedicated accessibility evidence.

The test runner launches only the frontend dev UI on loopback inside a fresh GitHub-hosted environment and connects BrowserStack through its Local tunnel. Do **not** expose an operator's existing Keycloak, BFF, PostgreSQL or payment service to BrowserStack, and do not substitute real bank/card data for the synthetic BFF fixture. BrowserStack may provide its own remote logs/recordings; only public/synthetic fixture content is permitted in this test environment.

## Platform matrix (proposed, subject to actual account/platform availability)

| Platform | Browser | Test role | Acceptance |
| --- | --- | --- | --- |
| Windows 11 | Chrome latest | Desktop ATM history/navigation | ALL selected synthetic cases PASS |
| macOS Sequoia | Safari / WebKit compatible BrowserStack capability | Desktop WebKit compatibility | ALL selected synthetic cases PASS |
| Samsung Galaxy S23 Ultra, Android 13 | Chrome | Responsive touch/mobile | ALL selected synthetic cases PASS |
| iPhone 15, iOS 17 | Safari | Responsive WebKit/mobile | ALL selected synthetic cases PASS |

The BrowserStack SDK's compatibility matrix and installed version may not support every browser/OS/device combination. **UNSUPPORTED/NOT_RUN is never PASS**. Correct capabilities as a focused follow-up based on the actual SDK response; do not silently delete required platforms to obtain a green workflow.

## Manual execution

1. A repository administrator stores `BROWSERSTACK_USERNAME` and `BROWSERSTACK_ACCESS_KEY` as **GitHub Actions secrets**. Never put them into PR text, `.env`, screenshots or tracked YAML.
2. The reviewed squash merge containing the one-time trigger marker runs **one Windows Chrome `PW-003` smoke test** on `main`. Subsequent checks use GitHub Actions → **Spec 16 BrowserStack browser-contract compatibility** → **Run workflow** → `main` and explicitly select `smoke` or `full`. No PR event runs BrowserStack; ordinary pushes without the marker do not run it. External sessions may consume account minutes.
3. The workflow refuses missing credentials or retained checkout environment, performs `npm ci`, the existing **non-waived** `npm audit --audit-level=moderate`, and the production build. It then installs BrowserStack SDK and Playwright into the ephemeral runner without changing the application's committed `package-lock.json`.
4. A Python helper writes an owner-readable-only `frontend/browserstack.yml` from CI secrets. Default smoke mode enables only Windows 11 Chrome and one existing `PW-003` scenario; full mode enables the proposed four-platform matrix. The configuration is not committed or uploaded and is removed even when a test fails. The SDK starts the Local tunnel and tests the Vite site only.
5. Inspect the exact run ID, SHA, per-platform success/failure counts and BrowserStack Automate sessions. Record unsupported capabilities/connection failures explicitly. A nonzero exit or incomplete matrix is **FAIL/BLOCKED**, not accepted evidence.

**Reproducibility limitation:** the current prototype temporarily installs a BrowserStack SDK version resolved at workflow runtime. It records SDK version in CI output; a reviewed lockfile or pinned compatible SDK version is needed before declaring fully reproducible automation.

## Evidence and fail-closed completion gates

- [ ] Exact-commit manual workflow is executed and BrowserStack sessions are available.
- [x] Initial Windows Chrome smoke GitHub run completed successfully with saved synthetic scope manifest. BrowserStack session ID/dashboard link **not yet captured**. A smoke PASS is **not** a full compatibility PASS.
- [ ] After separately opting into `full`, all four platform/browser cases are supported and executed; report per-platform case totals.
- [ ] Existing audit/build and synthetic browser assertions pass; no reduced security thresholds.
- [ ] Synthetic-only fixture boundaries are honoured. No real passwords/session cookies, customer identifiers, PIN/PAN, ISO payloads, persistent payment records or access tokens leave the environment.
- [ ] Native mobile viewport issues are tested and corrected rather than suppressing assertions.
- [ ] Link actual GitHub run, BrowserStack dashboard build/session identifiers and failing-case classification, without embedding credentials.
- [ ] Record any outstanding real-service/browser-accessibility work separately.

## Performance acceptance remains RED

**Spec 15 run #45403872519, SHA `a15db63459651f11180a2b9abbdca27cf7eba59b`, did not pass:** 10 users, 1,002 completed requests, 8.44 HTTP responses/s, 0% failed, **client p95 1,800 ms > 750 ms**, **p99 2,300 ms > 1,500 ms**. Prometheus resource monitoring passed. This benchmark is **FAIL** until a fresh verified benchmark meets all original predeclared thresholds, including <=1% failure rate. BrowserStack passing does not alter that verdict.

## Next workstream: AWS/Kubernetes readiness (7/7)

After BrowserStack setup and initial verification, independently audit existing `k8s/`, `terraform/` and `docker-compose.yml` against readiness, secrets, deployment dependency and resource budgets. Do not apply changes to an actual AWS account or claim proven capacity without an accepted performance baseline. Use a separate focused PR with static validation and no paid cloud provisioning.
