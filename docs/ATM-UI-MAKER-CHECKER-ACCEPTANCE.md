# 20 November — ATM Fraud Rule Maker–Checker UI Acceptance (isolated synthetic environment)

**Status: NOT YET OPERATOR VERIFIED.** This is an executable test plan, not evidence of a successful end-to-end demonstration. The selected assessment remains the **Fraud Rule Engine Service with its ATM Fraud Detection Extension**. Keep the already verified 20 November local payment demo distinct from this rule-administration acceptance.

## Safety and prerequisites

1. **Use a separate disposable Docker host or isolated Docker context**, not the owner's existing ATM demo: root Compose publishes fixed ports and reserves a static `10.89.0.0/24` network. Merely changing `COMPOSE_PROJECT_NAME` on the same Docker host does **not** guarantee isolation.
2. Use a fresh checkout with both the role-alignment change from [PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19) **and** the signed-actor change from [PR #26](https://github.com/smtandabuzo/fraud-rule-engine/pull/26), after their exact-head tests and integration are accepted. This temporary `test/atm-ui-trusted-maker-checker` branch contains both changes for **pre-merge CI inspection only**; it is not proof of a running combined browser stack. Do **not** claim a combined deployment from tests on either branch alone.
3. Run `python3 scripts/assessor-bootstrap.py` only on the fresh checkout (never overwrite an existing `.env`); it generates local RISK_MANAGER and `ACTOR_ASSERTION_SECRET` values. The fraud-service and frontend must see the **same** private assertion secret. Never commit, paste or log the contents. Use only local Keycloak demo identities: `local-admin` (SSO_Admin), `local-approver` (SSO_Admin), `local-editor` (SSO_Editor). Do not share or reuse actual financial/customer data.
4. Start services from this dedicated host using `docker compose -f docker-compose.yml up -d --build --wait frontend` and confirm `docker compose -f docker-compose.yml ps frontend keycloak api-gateway fraud-service postgres redis` reports healthy. Application UI is on **http://localhost:5173**; local Keycloak provider uses **http://localhost:8180**. These HTTP developer endpoints must **never be exposed to public networks**.
5. Record the exact tested `git rev-parse HEAD` and timestamp. Confirm all services run **that revision**, not an old Docker image or browser bundle. Do not use a saved payment RRN to test a new fraud decision.

## Acceptance sequence — browser evidence (capture sanitized screenshots, not secrets)

| ID | Actor / UI action | Required evidence and outcome | Status |
| --- | --- | --- | --- |
| **UI-01** | Browser profile A: sign in as `local-admin`. | Valid Keycloak sign-in; `/bff/session` reflects admin's OIDC subject/roles. Profile A alone has its own cookie and CSRF token. | **OPEN** |
| **UI-02** | Browser A: navigate to **Rule change proposals**, inspect `AMOUNT_THRESHOLD`. | The form shows actual DB-backed parameters; record **before** config `enabled`, `weight` and `threshold` without sensitive transaction data. Do not infer defaults from seed code. | **OPEN** |
| **UI-03** | Independent browser profile C: sign in as `local-editor`. | Editor sees no proposal form or approval controls. BFF must return **403** on attempted proposal/config/proposal-list routes, including a valid-CSRF attempt; **zero upstream configuration writes**. | **OPEN** |
| **UI-04** | Browser A: propose an allowed, small synthetic threshold change, e.g. from current value to a **different valid decimal**. | Proposal `PENDING`; current effective config **unchanged**. Immutable audit includes `RULE_PROPOSED` with verified A identity. Use a disposable DB so approval cannot change the owner's real demo decisions. | **OPEN** |
| **UI-05** | Browser A: try approving its own pending proposal (UI shows disabled action); independently test backend negative enforcement. | UI disables self-approval; backend denies direct self-approval **without config mutation or approval audit**. Merely hiding a button does not prove server-side enforcement. | **OPEN** |
| **UI-06** | Browser profile B: sign in as distinct `local-approver` and approve A's proposal. | B's independently verified OIDC subject differs from A; valid CSRF; **signed actor assertion** accepted by backend; proposal `APPROVED`, effective config reflects approved values and `RULE_APPROVED` audit records distinct IDs. | **OPEN** |
| **UI-07** | Negative rule-change proposals. | Invalid params HTTP **400**, stale baseline HTTP **409**, rejected proposal never becomes effective; record no unauthorized or unexpected mutation. | **OPEN** |
| **UI-08** | Browser A/B: inspect audit. | Correct immutable `RULE_PROPOSED` and `RULE_APPROVED` or `RULE_REJECTED` events, correct actor IDs and proposal reference; no API keys or assertion signature values displayed. | **OPEN** |

**Separate follow-up, not included in the above PASS:** [TC-ATM-OPS-012](ATM-OPERATIONS-TEST-CASES.md) must independently prove the newly approved configuration changes the verdict of a **fresh** synthetic ISO `0200`, while replay of an earlier persisted RRN remains unchanged. Maker–checker UI proof alone does not establish this.

## Evidence reconciliation and stop conditions

- BFF permission tests on [PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19) cover editor denial, risk/admin forwarding and CSRF using **stub sessions**, not real OIDC/Redis. Browser verification remains mandatory.
- Backend `CurrentActorContextTest` in [CI #811](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44321906587) ran **10 tests, 0 failures** at commit `350d889`. Newer PR #26 changes require their own exact-head verification; tests alone do not substitute for browser/DB evidence.
- If **PR #26** is not integrated, the current backend trusts unsigned `X-Actor-ID` headers. **Do not mark UI-05/UI-06 as secure maker–checker PASS** in that state, even if UI controls appear correct.
- If BFF/frontend and backend use different `ACTOR_ASSERTION_SECRET` values, stop; do **not** weaken HMAC verification or turn off CSRF to make the demo pass.
- The known dev-dependency [full npm audit issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11) remains **OPEN**. Record `npm ci`, `npm test -- --run`, `npm run build` results separately; keep the full audit **red** until repaired or formally dispositioned. No deployment or production security signoff is implied.
- Save non-sensitive screen captures and **status only** responses: test revision, synthetic proposal ID, before/after configuration, distinct sanitized actor labels, HTTP code, audit action and whether DB changed. Do not publish credentials, session cookies, actual OIDC tokens, HMAC values, real customer/account/card identifiers, or raw ISO/card fields.

**Acceptance decision rule:** Mark each row **OPERATOR VERIFIED** only after actual browser/BFF/backend results are captured. CI-only implementation evidence remains **CI VERIFIED**. End-to-end **NO GO** if a second human can be impersonated by headers, same actor can approve its own change, or a failed proposal alters the effective ATM policy.
