# Spec 16 — BrowserStack ATM UI compatibility acceptance

**Workstream:** 6/7. **Status (25 November 2026): COMPOSITE BROWSER-CONTRACT ACCEPTANCE PASS — 24/24** at SHA `efe9e8a12ce4dedbdb82c9c12d43f530495ef6f3`, [GitHub Actions #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573). Windows Chrome 6/6, Android Chrome 6/6, macOS Safari 6/6, iOS Safari 6/6. This is one successful GitHub Actions acceptance gate aggregating seven separate SDK processes, not a single 24-case BrowserStack SDK invocation. Synthetic React/BFF fixture coverage **does not** establish live Keycloak, ISO 8583 or PostgreSQL acceptance.

**Authentic screenshot distribution:** The [evidence-only prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) provides a [downloadable ZIP asset](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-spec16-2026-11-27/Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip) (SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`). Its real screenshots cover historical Safari PW-003 2/2 and a historical GitHub dispatch failure; they do **not** depict all 24 accepted cases. [Evidence manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md). GitHub release attachment and digest verified; independent reviewer download remains to be recorded.

## Accepted composite full matrix #45651645573 — 24/24 PASS (25 November 2026)

[GitHub Actions #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573), PR #108 merged SHA `efe9e8a12ce4dedbdb82c9c12d43f530495ef6f3`, manually dispatched `full`: **SUCCESS; 24 passing assertions across four platforms**. [BrowserStack Automate build reference returned by the SDK](https://automate.browserstack.com/dashboard/v2/builds/1bb23295511957c7a269ef9571ccced6b628340e).

| Platform | Scenarios | Result |
| --- | --- | --- |
| Windows Chrome | PW-003, PW-004, PW-005, PW-006, PW-007, PW-010 | **6/6 PASS** |
| Android Chrome | Same six | **6/6 PASS** |
| macOS Safari | Same six | **6/6 PASS** |
| iOS Safari | Same six | **6/6 PASS** |
| **Total** | 24 distinct platform–scenario executions | **24/24 PASS** |

**Execution structure:** The workflow first executed the 18 desktop/Android scenarios in one BrowserStack SDK process (`18 passed`). It then started **six additional fresh SDK processes**, one per iOS scenario, each reporting `1 passed`. Credential-free configuration tests, frontend dependency audit, build, isolated fixture contract, credential cleanup and execution manifest upload also passed. No retries or acceptance assertions were bypassed.

**Evidence-provenance caveat:** All seven SDK process termination messages in this GitHub Actions job returned the **same BrowserStack Automate build URL** shown above, with different session identifiers. Thus, describe the evidence as **seven independent SDK processes under a single reported BrowserStack build reference**, not seven verified distinct BrowserStack builds and not one contiguous 24-case SDK execution. GitHub Actions #45651645573 is the authoritative aggregate gate. Interpret the aggregate using the GitHub Actions execution log and actual BrowserStack test list where accessible. The [authentic screenshot manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) describes separate historical captures, not the full matrix. The previously failed 18/24 and 21/24 runs remain unchanged as historical failures.

**Scope:** CI-only synthetic React + deterministic BFF routes; session bootstrap and intra-document hash navigation on remote Safari, with cold-start deep-link behavior tested in local Chromium. This does **not** substitute for real Keycloak maker–checker, signed actor assertions, ISO transactions, durable PostgreSQL evidence, reversal/recovery coverage or a deployed production AWS stack.

## Full matrix #45650225525 — 21/24 PASS, iOS context errors (25 November 2026)

[GitHub Actions #45650225525](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45650225525), SHA `9c4057ed87816c38dd54232f0f15d4a256cae4f7`: **21 passed, 3 failed**; [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/b3e8e4e4603377de6669abf9510e74295b7e7ce7). Windows Chrome 6/6, Android Chrome 6/6, macOS Safari 6/6, iOS Safari 3/6. iOS PW-004, PW-006 and PW-010 failed at `browser.newContext` with `Only one browser context is allowed`, before functional assertions ran.

**Proposed remediation:** change only the manual `full` workflow: first run all 18 non-iOS cases together, then run each of six iOS scenarios in a distinct BrowserStack SDK process and remote session, with no automatic retries. The resulting acceptance gate is one composite **GitHub Actions run aggregating seven separate BrowserStack executions**, **not one BrowserStack Automate build with 24 results**. Preserve each build link for execution provenance. This was the historical remediation proposal; the accepted composite run above supersedes its pending status. Earlier failed matrices remain historical failures. Separate isolated iOS PW-004/PW-006 passes were reported but their run IDs were not verified here.

## Focused Safari remaining #45645105128 — 6/8 PASS (25 November 2026)

[GitHub Actions #45645105128](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45645105128), merged PR #106 SHA `bb679610aed4f82ee6574b660884cee58f71982a`, opt-in `safari_remaining`: **6/8 PASS, 2 FAIL**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/cfae77f8c60a3f9c65b1d511e2bba474b41fe9c3).

| Platform | PW-004 | PW-005 | PW-006 | PW-007 |
| --- | --- | --- | --- | --- |
| macOS Safari | PASS | PASS | PASS | PASS |
| iOS Safari | **FAIL** | PASS | **FAIL** | PASS |

- **iOS PW-004:** test reached the 60-second timeout; teardown reported `browserContext.close: expect.toBeVisible: Target page, context or browser has been closed`. The precise stalled UI assertion is not identified by this log. It must remain **unaccepted**, not classified as a proven React defect.
- **iOS PW-006:** `browser.newContext` failed with an invalid browser-context response object in the BrowserStack SDK. This is a remote context/session failure before a functional result can be established.
- Other six cases passed, demonstrating the revised hash navigation and DOM class-token checks on macOS and iOS. These PASS results do not retroactively change the earlier full matrix's 18/24 outcome.

**Controlled next step:** CI workflow now supports manual `ios_pw004` and `ios_pw006` modes. Each runs exactly one scenario on iOS Safari with its own new GitHub Actions/BrowserStack execution, to determine whether successive remote `newContext` calls caused the earlier failure. Run them separately only after ordinary PR CI passes. No retries, assertion removals, new browser permissions, timeouts increases or production changes. A clean isolated PASS would establish the named individual scenario only; the original full 24-case run remains failed and requires another full run for comprehensive acceptance. Preserve execution evidence of both outcomes.

## Full compatibility matrix #45642118528 — 18/24 PASS, six Safari cases remain (25 November 2026)

[GitHub Actions #45642118528](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45642118528), main SHA `ac98068fc5e8bd86a7ab3359f80ae713065c3511`, manually dispatched `full` matrix: **18/24 PASS, 6 FAIL**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/0bfe8f47d06111c2613f2316c4b81634643be8c4).

| Platform | PASS | FAIL | Failing cases |
| --- | ---: | ---: | --- |
| Windows Chrome | 6 | 0 | None |
| Android Chrome | 6 | 0 | None |
| macOS Safari | 3 | 3 | PW-004 (detached View details click / 60s timeout), PW-005 and PW-006 (RRN filter fill / 60s timeout) |
| iOS Safari | 3 | 3 | PW-004 (only one browser context allowed), PW-005 (unsupported `toHaveClass()`), PW-007 (BrowserStack frame/loadstate error during `newContext`) |

All four platforms passed **PW-003** in this full run. The Safari PW-004/005/006 cases still issued a second full-document `page.goto` after the synthetic fixture redirect; macOS click/fill logs show navigation in progress or a detached control. The Safari-specific safe same-document hash routing accepted in PW-003 had not yet been propagated to those cases.

**Focused follow-up (proposed test/runner correction, not acceptance):** reuse the initial fixture document for PW-004/005/006/010 and keep the editor role's already-loaded root in PW-007; replace three Safari-unsupported class matchers with browser DOM class-token assertions, preserving the same evaluation status requirements. A new manual `safari_remaining` option runs only PW-004, PW-005, PW-006, PW-007 on macOS and iOS Safari (8 scoped executions), rather than consuming the full 24-case matrix again. Local Chromium continues to exercise cold-start navigation. **iOS browser-context/session initialization errors are still unexplained** and must be separately classified if they recur; the navigation and matcher changes do not prove a fix for those driver errors.

**Acceptance boundary:** retain the full run's actual FAIL outcome. Review and pass PR-local CI before any paid retest. No production React, BFF, auth, payment/ISO, assessor database or performance threshold changes. A passing subset does not retroactively convert the earlier 18/24 build into a 24/24 PASS.

## Accepted focused Safari smoke #45640319158 — 2/2 PASS (25 November 2026)

[GitHub Actions #45640319158](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45640319158), PR #104 merged SHA `42847d0e5087c8aecd02033a74f3c5bfde364381`, manual `safari_smoke`: **2/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/7cd9ac9214c315377df3c258d07cf5515a1a811a).

| Platform | Scenario | Result | Reported duration |
| --- | --- | --- | --- |
| macOS Safari | PW-003 | **PASS** | 5.1 s |
| iOS Safari | PW-003 | **PASS** | 7.1 s |

- Both remote Safari platforms exercised CI-only synthetic BFF sessions, the ATM-history connected state, expected fixture RRN `E2E000000001`, active navigation and viewport-intersection assertions.
- PR #104 avoids a second full-document navigation on the remote Safari fixture path: the initial fixture bootstrap loads `/`, then the test changes `window.location.hash` in the same document. This verifies **in-document hash navigation**, **not cold-start deep-link navigation** on remote Safari. Local Chromium retains the separate fresh-page direct-link test.
- Previous failed Safari runs below remain unchanged as **historical execution evidence**. This passing smoke **supersedes their current PW-003 status only**; it does not convert the old 24-case full-matrix failure to PASS.
- The full four-platform, six-scenario-per-platform matrix remains **NOT REVERIFIED after PR #104**. A new opt-in `full` execution is required before claiming comprehensive browser compatibility, and its actual case-level results must be recorded separately.
- This scope is synthetic React/BFF browser compatibility. It does **not** independently validate real Keycloak identities, PostgreSQL evidence persistence, ISO 8583 transaction handling or the production AWS reference architecture.

## Safari smoke #45633489590 — repeated macOS document loss (25 November 2026)

[GitHub Actions #45633489590](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45633489590), PR #103 merged SHA `46e821f14f4543e2711f6e84ced408dd4e803057`, `safari_smoke`: **1/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/0069b5ff0d2aaf1dd162084c715e07fdcae3e8da).

- **iOS Safari PW-003 PASS**, **macOS Safari PW-003 FAIL**. The previous DOM/viewport diagnostics were retained.
- macOS recorded all application bootstrap and payment BFF responses as `200`, and the separate direct synthetic BFF probe confirmed three fixtures including the expected RRN. Yet the failure-time DOM and Playwright locators both reported **zero root elements and an empty document body**; `document.readyState=complete` and `document.hidden=false`.
- Main-frame navigation events recorded `/ (no hash)`, `/ (#atm-transactions)`, `/ (#atm-transactions)`. Neither those events nor the empty document prove which component caused the replacement. The original test bootstraps the fixture cookie at `/__spec16/fixture` (HTTP redirect to `/`), then issues a second `page.goto('/#atm-transactions')`.
- **Next controlled hypothesis:** on the CI-only remote browser fixture path for **PW-003**, keep the already loaded application document and set `window.location.hash` directly, then verify the hash and existing connected-state / RRN / navigation / viewport assertions. This avoids a second explicit full-document `page.goto` while exercising the application's real `hashchange` handler. Local Chromium still tests a fresh-page deep link. This is **not equivalent evidence for cold-start deep linking on remote Safari**; retain that distinction.
- **Retest gate:** first run ordinary PR CI. If merged, run a focused `safari_smoke` only when justified by this code-path change. Do not alter production state, fixture data, security gates or the assessor database, and do not claim macOS accepted until an actual remote PASS.

## Safari smoke #45631181251 — app BFF requests passed, macOS DOM absent (25 November 2026)

[GitHub Actions #45631181251](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45631181251), SHA `8f73600f3b12012f3f0c9f98b61d4e3ad784308f`, `safari_smoke`: **1/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/17fe27da2ba0983316a66cc4c4d68bce138f7d7a).

- **iOS Safari PW-003 PASS**. macOS Safari **PW-003 FAIL** at the 20-second application-connected-state assertion.
- The macOS browser's observed application requests returned `200` for `/bff/session`, `/bff/dashboard`, `/bff/proposals`, `/bff/rule-configs`, `/bff/audit-events`, and `/bff/atm/payments` (twice); an independent BFF probe also returned three synthetic payments with the expected fixture RRN.
- A failure-time browser DOM probe returned `rootPresent=false`, `appShellPresent=false`, `loadingScreenPresent=false`, `loginScreenPresent=false`, and `historyPanelFound=false`, despite `document.hidden=false` and the expected hash. Observed main-frame navigation count was `3`. This contradicts earlier successful heading observation and suggests a frame/document transition or remote-driver context difference; cause **not established**.
- **Diagnostic follow-up only:** on failed PW-003, capture sanitized main-frame navigation paths and hashes (never full URLs), document readiness, DOM root/section counts from both browser JS and Playwright locators. Preserve current assertions and avoid changing production React behavior, browser transport, timeout limits or assessor data.
- **Next gate:** verify PR CI, then run focused Safari smoke from the merged SHA only if further paid remote execution is justified; do not claim macOS or full-matrix compatibility from this run.

## Safari smoke #45629507179 — macOS application state not established (25 November 2026)

[GitHub Actions #45629507179](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45629507179), merged PR #101 SHA `6fc439580f1a724c6ef55dcfa3ff933d7a8b2650`, manual `safari_smoke`: **1/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/807f674134e904f345cc3b2f5e35ea759fbeea67).

- **iOS Safari PW-003 PASS**: the portable DOM assertion and original synthetic payment-row/navigation/viewport assertions completed.
- **macOS Safari PW-003 FAIL**: timed out waiting for the `connected` DOM state. Test-only diagnostic: `{"httpStatus":200,"rowCount":3,"expectedFixturePresent":true,"uiState":{"visibilityState":"visible","hidden":false,"hash":true,"statusClass":null,"statusText":null,"historyPanelFound":false}}`.
- The direct fetch only establishes that the fixture is reachable; it does **not** prove the React application received payment history. Visibility gating is not supported as an explanation in this run (`hidden=false`).
- Application source review: initial `App` rendering depends on `getSession()`, `getDashboard()`, and `Promise.all([getProposals(), getRuleConfigs(), getSystemAuditEvents()])`. If these fail or stall, payment-history polling may never mount. The failure diagnostic found no `.atm-feed-status`, but the reason remains unproven.
- **Next focused test-only diagnostic:** capture status codes and known route names for the browser application's own synthetic BFF responses, count main-frame navigations, and record only booleans for app-shell/loading/login/error-overlay presence. Do not log request bodies, cookies, headers, query parameters, email addresses, transaction details or other secrets. Retain every current assertion and CI security gate.
- **Acceptance boundary:** macOS remains FAIL; no new production fix is justified until app bootstrap or polling evidence identifies the failure. After relevant PR CI and review, use a focused manual `safari_smoke` (not a paid full matrix).

## Safari smoke #45627750763 — fixture data available; macOS UI remains open (25 November 2026)

[GitHub Actions #45627750763](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45627750763), SHA `0035e9b2a121675a2a705f151cfa78a373b46489`, manual `safari_smoke`: **0/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/0069b5ff0d2aaf1dd162084c715e07fdcae3e8da).

- macOS Safari: `connected` status assertion passed, but expected synthetic RRN `E2E000000001` did not become visible within 20 seconds. Read-only browser diagnostic `{"httpStatus":200,"rowCount":3,"expectedFixturePresent":true}` proves the test's **separate** direct fixture request can retrieve the rows. It does **not** prove React's polling request fired or completed.
- iOS Safari: BrowserStack remote driver rejected `expect(locator).toHaveClass()` as unsupported, a test-runner regression. Prior run #45625870141 passed iOS PW-003 with the previous compatible matcher.
- Source inspection: React ATM history polling deliberately skips requests while `document.hidden` is true and refreshes on `visibilitychange`; whether macOS BrowserStack reports hidden has **not yet been established**.
- **Focused follow-up:** request browser foreground using Playwright's `page.bringToFront()`, assert the stable `connected` class through native DOM evaluation with `expect.poll`, and, if any connected/row assertion fails, log only synthetic fixture response metadata and redacted browser visibility/status state. Never infer success from the direct BFF probe alone.
- **Retest:** relevant PR CI, then focused Safari PW-003 on the merged SHA; preserve transaction-row/navigation/viewport checks and the original performance/security gates. macOS remains **FAIL** until remote PASS; iOS's prior PASS is historical, not a current-run PASS.

## Safari smoke #45625870141 — iOS PW-003 PASSED, macOS transient feed-status assertion (25 November 2026)

[GitHub Actions #45625870141](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45625870141), SHA `1b3a8fabe7976a206d0f257d50b81559514fb9e8`, manual `safari_smoke`: **1/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/37aed153d1266618b686342dd5a7595e6ecfde15).

- iOS Safari **PW-003 PASS**: session bootstrap, ATM History heading, live-feed display, expected fixture row, navigation and portable viewport-intersection assertion.
- macOS Safari **PW-003 FAIL**: heading rendered but exact `Live feed connected` text was not visible within 20 seconds. Since the failure preceded the payment-row check, the synthetic row-response diagnostic did **not** execute; payment-history rendering remains unverified on macOS.
- Source inspection shows the 3-second polling loop sets `atmFeedLoading` on every request, temporarily changing the visible feed status to `Checking for new transactions…` while retaining the `connected` CSS class if history exists. The exact-text assertion can therefore race polling. The root cause of the macOS failure has not yet been conclusively established.
- **Focused test-only correction:** assert the stable DOM `connected` status class, then independently require synthetic RRN `E2E000000001` and preserve existing failure diagnostics. Do not increase timeouts, bypass row verification, change production polling or reduce acceptance criteria.
- **Retest:** relevant PR CI first, then focused manual `safari_smoke` from the merged SHA. Keep macOS unaccepted until actual PASS; only then consider full four-platform matrix.

## Safari smoke #45623043283 — transport recovered; UI verification still failing (25 November 2026)

[GitHub Actions #45623043283](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45623043283), merged PR #98 SHA `e708cacf3e778da99028ea929e57795acc9abda7`, manual `safari_smoke`: **0/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/fa6f3002b27dddc3b2ecc3161ec6d547d072aa60).

- Both remote platforms passed the synthetic session bootstrap and progressed to the React UI assertions after the `bs-local.com` change, supporting a transport improvement.
- macOS Safari displayed the ATM History heading and connected-feed status but did not show expected synthetic RRN `E2E000000001` within 20 seconds. Whether the browser received the payment data was **not proven** in this run.
- iOS Safari reached the final assertion, where BrowserStack rejected Playwright's `toBeInViewport()` as unsupported; preceding heading, feed, row and navigation assertions succeeded.
- **Follow-up:** preserve the RRN check and print only a synthetic HTTP status, row count and expected-fixture-presence boolean if it fails. Replace the unsupported iOS matcher with a native browser DOM-rectangle viewport-intersection assertion. This is a portability correction, not acceptance, and does not skip either assertion.
- **Retest gate:** run cheap CI first, then a focused manual 2-platform `safari_smoke` from the merged SHA. No full matrix until this passes. Keep Safari **FAIL/UNVERIFIED**.

## Safari smoke #45620960885 — transport failure confirmed (25 November 2026)

[GitHub Actions #45620960885](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45620960885), SHA `d06236461698da6a3ebfd28f1895bbe589b16af6`, `safari_smoke`: **0/2 PASS**. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/ee1261675c99b186826ace1c041b131a33cb7cc4).

- macOS Safari: `page.goto: Could not connect to the server` for `http://localhost:5173/__spec16/fixture?case=admin`.
- iOS Safari: synthetic `/bff/session` probe returned network-error sentinel `0` instead of HTTP `200`.
- CI credentials, audit, build, local synthetic BFF contract, SDK setup, cleanup, and artifact upload all succeeded.
- **Cause not yet proven:** BrowserStack Local remote routing vs host handling. The previous localhost change did not fix Safari.
- **Focused candidate (this PR):** remote browser origin `http://bs-local.com:5173`, explicit Vite `allowedHosts: ["bs-local.com"]`, and local host-header bootstrap validation. BrowserStack documents `bs-local.com` for iOS Safari Local Testing. The CI-only Vite process continues to bind `127.0.0.1` and the fixture remains fail-closed.
- **Acceptance:** first verify replacement local fixture contract in CI, then manually dispatch `safari_smoke` at the merged SHA. Keep both Safari platforms **FAIL/UNVERIFIED** until a genuine remote 2/2 PASS; do not run the paid full matrix or weaken the existing assertions.

## Safari retry #45420276873 — BrowserStack Local transport failure (24 November 2026)

[GitHub Actions #45420276873](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45420276873), main SHA `8c75eb6b05d60a969ac1641aaad975a6a147b32e`, **0/2 tests passed**; [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/46db2a8d4964a431c64536685113bbc22824fc42).

- The CI-hosted synthetic fixture server's local contract passed.
- macOS Safari reported `page.goto: Could not connect to the server` for `http://127.0.0.1:5173/__spec16/fixture?case=admin`.
- iOS Safari reported `Remote browser must establish isolated synthetic BFF session`, expected HTTP 200, actual sentinel 0 (browser fetch network error).
- This run is evidence of a **remote private-host transport problem**, not an authenticated user-flow or ATM policy failure. Root cause remains unproven.
- Follow-up hypothesis: using literal `127.0.0.1` as remote browser baseURL targets the device's own loopback rather than the CI host. BrowserStack's documentation describes private URLs through **BrowserStack Local** and uses `localhost` in local testing examples. The focused candidate changes only the BrowserStack Playwright baseURL to `http://localhost:5173` and enables SDK `browserStackLocalOptions.forcelocal: true` to route the private site through the tunnel. The guarded CI-only fixture server and fail-closed tests remain unchanged.
- **Retest policy:** first run the 2-case manual `safari_smoke` after green CI and reviewed merge. Do not mark macOS/iOS or the full four-platform matrix PASS without new remote evidence. Do not rerun the full 24-case matrix while this private-host connectivity check is unresolved.

## Safari focused retry #45418117491 — FAILED (24 November 2026)

[GitHub Actions #45418117491](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45418117491), `main` at `55b1108f70a1747b3f6693ce893349801ec15692`, **0/2 passed** on `safari_smoke`: macOS Safari PW-003 failed with missing ATM History heading; iOS Safari PW-003 failed with missing/stale heading. The isolated server-side BFF contract passed before the remote tests, but that only proves loopback fixture behavior on the runner, **not** the browser's fixture session. [BrowserStack build](https://automate.browserstack.com/dashboard/v2/builds/75712f20ca019a893599e008dd2dcebe1a0aec94).

**New focused hypothesis:** remote Safari's browser context `addCookies()` with a loopback URL might not establish the session seen by the isolated Vite server. This remains a hypothesis, not a proven cause. Proposed correction uses a synthetic, same-origin `/__spec16/fixture?case=...` endpoint returning an HTTP 302 with an HttpOnly, SameSite=Lax cookie, followed by explicit in-browser `/bff/session` status verification. The local contract now verifies response status, cookie flags and rejects invalid fixture modes **before** spending BrowserStack minutes. No production auth mechanism is changed, and the fallback remains 401, not an inferred admin. Keep Safari as FAIL until a fresh remote run proves otherwise.

## Full-matrix failure and targeted Safari correction — 24 November 2026

**Run:** [#45414354117](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45414354117), commit `4cbb6c49093ac5da8c1995c3649080a646eb3bde`, conclusion **FAIL**. BrowserStack [build](https://automate.browserstack.com/dashboard/v2/builds/2adb0e459c405fae3a989391e1bf584d6cdb5994): **13/24 passed, 11/24 failed**.

| Remote platform | Browser-contract results |
| --- | --- |
| Windows Chrome | 6/6 PASS |
| Android Chrome | 6/6 PASS |
| macOS Safari | 1/6 PASS, 5 FAIL |
| iOS Safari | 0/6 PASS, 6 FAIL |

Safari failures primarily report missing or stale ATM panels, payment rows and RRN filter controls, as well as element timeouts. This indicates that the deterministic BFF setup or rendering/navigation must be investigated on WebKit; **no conclusive root cause or browser compatibility PASS has been established**. A plausible failure mode is remote WebKit's browser-side `page.route()` request interception not applying consistently; that hypothesis is being tested, not asserted as proven.

**Focused correction candidate:** the BrowserStack-only Playwright configuration now starts a CI-guarded loopback Vite server that answers synthetic `/bff/**` requests directly. The same fixtures are shared with local Chromium tests. Per-test synthetic roles/error states are set via browser-context cookies; no real Keycloak, backend, DB or credentials are involved. A local CI contract gate validates 401/no fixture, 200/admin, 403/editor, 503/disconnected, approved/blocked data and a synthetic access response **before** BrowserStack minutes are used. Browser-side request mocking remains in the existing isolated local Chromium contract suite.

**Retest boundary:** until a new BrowserStack run exercises this correction, Safari remains **FAIL/UNVERIFIED**, and the complete four-platform matrix remains **FAIL**. Do not reclassify a green build or Chrome smoke as Safari acceptance. Spec 15 performance remains separately failing.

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
