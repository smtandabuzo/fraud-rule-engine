# Spec 12 — Maker–checker signed identity and fresh ISO policy impact

**Workstream:** 2 of 7. **Status: ISOLATED CI ACCEPTED (23 November 2026); operator-local replay NOT PERFORMED.** This extends [Spec 11](11-playwright-browser-functional-acceptance.md); it does not replace the previously merged Keycloak/BFF/ATM browser suite.

## Scope and invariants

- Only an entirely fresh GitHub-hosted runner with no existing containers, Docker volumes or local .env credentials may execute policy mutations. Never run `MC-PRE` against the operator's retained database. Isolated services: Keycloak, Redis session store, Express BFF, Java gateway/fraud engine, PostgreSQL, read-only payment-history API and existing loopback synthetic ATM service.
- Keep the ordinary real Playwright integration test read-only with respect to effective rule policy. The maker–checker suite uses its **own** config, workflow, and two-phase invocation surrounding a genuine synthetic ATM ISO request.
- Maker `local-admin` and checker `local-approver` must be **distinct Keycloak OIDC subject IDs** (not merely differently labelled sessions). Editor is a third login with restricted roles. The BFF signs verified actor assertions; Spring checks signature, caller identity and role. Browser never receives the signing secret or API key.
- No raw ISO/card/customer data, token, cookie, session, secret, full browser trace or screenshots in public artifacts. Real-service Playwright tracing, screenshots and video are disabled.
- Preserve the already observed **approved** R100 withdrawal from the initial default policy (`AMOUNT_THRESHOLD.threshold=50000` ZAR). The approved policy change lowers the threshold to `50` ZAR, causing a **new, independent RRN** at R100 to receive synthetic `0210/05`, payment DECLINED/issuer SQL NULL, persisted ATM-V1 fraud BLOCKED evidence, and the genuinely triggered `AMOUNT_THRESHOLD` rule. This is not an issuer decline, settlement, hardware dispense or real payments test.

## Test matrix

| ID | Observable requirement | Evidence gate |
| --- | --- | --- |
| MC-001 | Two real independent Keycloak admin identities | Read separate `/bff/session` subjects; distinct `id` values and `SSO_Admin` roles |
| MC-002 | Signed actor boundary; forged header rejected | Valid CI-only RISK_MANAGER API key plus invented X-Actor-ID/roles/timestamp **without** HMAC to real gateway must return HTTP 403, without policy modification |
| MC-003 | Editor forbidden from proposing despite valid CSRF | Third real Keycloak Editor session; POST `/bff/rules/AMOUNT_THRESHOLD/proposals` = HTTP 403 |
| MC-004 | Invalid ATM threshold rejected early | POST malformed `threshold=-1` = HTTP 400; original config unchanged |
| MC-005 | Pending and four-eyes approval | Maker proposes 50, policy stays 50000 while pending; maker self-approval = 403, checker approval = 200 with different proposer/approver UUID; effective threshold becomes 50 |
| MC-006 | Rejected change does not activate | Maker proposal 70, checker rejects, status REJECTED; effective policy unchanged |
| MC-007 | Stale proposal cannot overwrite newer approved state | Propose 60 before approval of 50; after approval stale 60 returns HTTP 409, remains PENDING and effective policy remains 50 |
| MC-008 | Audit traceability | RULE_APPROVED and RULE_REJECTED event target identifiers equal the actual proposal UUIDs |
| MC-009 | Approved config changes a **fresh** ATM ISO transaction | New unused RRN through existing TCP loopback synthetic ATM V2 returns response 05; durable payment DECLINED, issuer code NULL; independent PostgreSQL JOIN shows BLOCKED + AMOUNT_THRESHOLD TRIGGERED |
| MC-010 | Authenticated React shows actual governed outcome | Same new RRN visible in real admin UI with distinct payment and fraud lifecycle sections, persisted ATM-V1 evidence and triggered AMOUNT_THRESHOLD |
| MC-011 | Historical payment is not retroactively rewritten | Previously persisted approved RRN remains APPROVED/issuer 00 after policy revision; verify with read-only SQL (separate from fresh ISO request) |

**Accept MC-001–011 only when the exact PR-head CI run proves each.** Other concurrency and 3DS/issuer certification tests remain governed by their own specifications. No automation may change any retained assessor database or effective configuration.

## Implementation boundaries

- [`frontend/e2e/integration/maker-checker.spec.ts`](../../frontend/e2e/integration/maker-checker.spec.ts) — two phases, real Chromium, no route mocks, distinct authenticated OIDC contexts.
- [`frontend/playwright.maker-checker.config.ts`](../../frontend/playwright.maker-checker.config.ts) — isolated config, no token-bearing artifacts.
- [`.github/workflows/maker-checker-atm.yml`](../../.github/workflows/maker-checker-atm.yml) — fresh runner; starts actual disposable services and accepts only matching real persisted SQL and ISO outcomes. Existing Spec 11 browser tests remain an independent required gate.
- Follow-up after Workstream 7 remains two bounded demos of already implemented reversal/recovery and Spec 05 fraud-service transactional outbox; neither calls for a new payment-owned outbox or real issuer authority.

## Spec 12 activity-audit extension — focused PR #44

**Scope:** the browser's ATM *View details* action and BFF administrative permission denials are now explicitly auditable. This is **not** a claim that every navigation, filter or read-only page request is tracked. Business `RULE_PROPOSED`, `RULE_APPROVED` and `RULE_REJECTED` events remain authoritative in the Java transaction and must not be duplicated by the UI.

| ID | Requirement | Evidence to accept |
| --- | --- | --- |
| MC-AUD-001 | Authenticated ATM detail view is durably recorded | Before revealing the detail panel, React obtains same-origin CSRF token and sends POST to BFF, which matches supplied UUID/RRN against private payment-history API. Fraud service persists `ATM_PAYMENT_DETAILS_VIEWED` for exactly that UUID with server-derived signed OIDC subject. React displays details **only after HTTP 204**. |
| MC-AUD-002 | Denied administrative action recorded, but not applied | Authenticated Editor POST against proposal/approval/rejection routes must receive HTTP 403 after durable `RULE_ACTION_DENIED` with bounded logical target (`RULE_PROPOSAL_CREATE` etc.) and signed Editor subject. Rule config remains unchanged and no `RULE_PROPOSED`/approved transition is fabricated. |
| MC-AUD-003 | Audit failure fails closed | Missing payment history, incorrect UUID/RRN, failed audit write or invalid CSRF must not reveal details or mutate policy. BFF responds with explicit safe error and no secrets. |
| MC-AUD-004 | React system audit shows real persisted events | Real Keycloak Playwright run reads `/bff/audit-events` after a payment detail view and denied proposal, then confirms the event and matching target in React's system audit view. |
| MC-AUD-005 | Privacy and access controls | Only bounded action types and validated UUID/logical target are written, with actor/roles taken from verified backend identity; no PAN, raw ISO, customer payload, browser-supplied actor, secret or session cookie is persisted. |

**Status:** isolated real-service CI acceptance PASS on PR #44 exact head `dd6bb657ef596dfef01e16080380f0a391e12911`. The real maker-checker and browser workflows passed. Standalone Java unit-test execution was not independently established from the three reviewed browser/integration workflow logs (Docker image builds there skip Maven tests). These events use the existing append-only `system_audit_events` schema; no migration or operator environment changes. Access to ATM payment details is a privileged auditable operation; view-only navigation and RRN filtering remain intentionally outside the first activity-audit slice.

## Evidence register

| Evidence | Status |
| --- | --- |
| Spec 11 real Keycloak/BFF/fraud/ATM integration PR #42 | PASSED and merged, independent baseline |
| Spec 12 isolated two-user policy and negative-path browser test | **PASSED** — [maker-checker CI #45207774890](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45207774890), MC-PRE |
| Spec 12 triggered fresh ISO and independent DB join | **PASSED** — same run, MC-POST and independent SQL |
| PR #44 merged into `main` | **CONFIRMED** — merge commit `0f71e01c20bd8950d600a5b000ebd04fa285ec3e` on 23 November 2026 |
| Isolated Chromium browser contract | **PASSED** — [CI #45207774332](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45207774332) |
| Real Keycloak/BFF/ATM browser integration | **PASSED** — [CI #45207774426](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45207774426), four Playwright cases |
| MC-AUD-001–005 (audited detail access, denial, fail-closed and UI display) | **CI ACCEPTED** — maker-checker Playwright persisted-event assertions and Java/BFF automated coverage; separate operator-local replay not performed |
| Standalone Java unit-test gate on exact PR head | **NOT INDEPENDENTLY VERIFIED** in the reviewed three workflows; container Maven packaging used `-DskipTests` |
| Retained assessor database / manual local operator run | **NOT PERFORMED**, deliberately outside disposable CI scope |

## Acceptance disposition — 23 November 2026

**Decision: ACCEPT Spec 12 isolated CI workstream and close the implementation/CI acceptance slice.** The exact PR head `dd6bb657ef596dfef01e16080380f0a391e12911` has successful independent maker-checker, isolated browser-contract and real Keycloak/BFF/ATM workflows. GitHub PR #44 was merged as `0f71e01c20bd8950d600a5b000ebd04fa285ec3e`. Logs explicitly report `MC-PRE PASS`, `MC-POST PASS`, and four real-service integration browser tests passed. The maker-checker Playwright checks inspect persisted `RULE_ACTION_DENIED` and `ATM_PAYMENT_DETAILS_VIEWED` records through the backend and verify their display in the React System Audit section.

**Scope limitation:** All policy-changing tests ran in a fresh disposable runner. The operator's retained assessor database was not modified or inspected, and an independent manual local replay was not carried out. This closure does not certify physical ATM dispense, issuer settlement, reversal/recovery, authoritative-outcome reconciliation or unresolved frontend dependency findings. Standalone exact-head Java unit-test execution was not established by these workflow logs; these isolated workflows built their Java Docker images with Maven tests skipped. Avoid treating those tests as independently verified here.

**Evidence:** [PR #44](https://github.com/smtandabuzo/fraud-rule-engine/pull/44) (closure audit comment); [maker-checker run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45207774890); [browser contract run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45207774332); [real-service browser run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45207774426).


## Operator-local audit and payment evidence — 23–24 November 2026

**Additional evidence (not a repeat of the isolated CI maker/checker mutation suite):** the operator supplied authenticated React browser screenshots against the retained local lab. On 23 November an admin opening an existing payment detail caused `ATM_PAYMENT_DETAILS_VIEWED` events observed at **19:41:32** and **19:42:16** SAST with the exact displayed payment UUID as audit target. On 24 November the operator successfully ran `SYNMON000001` and `SYNMON000002`, opened their real React payment detail views and showed:

- `SYNMON000001`: authorization **APPROVED**, persisted issuer `00`, ATM-V1 fraud **APPROVED**, no evaluated rule triggered; payment UUID `f9107d3b-10f4-3757-9e89-293453a183f1`.
- `SYNMON000002`: authorization **DECLINED**, persisted issuer code **not present**, ATM-V1 fraud **BLOCKED**, `COUNTRY_BLOCKLIST` **TRIGGERED**; payment UUID `89783ae8-13e1-3319-9303-e1e3d8e05016`.
- System Audit showed fresh `ATM_PAYMENT_DETAILS_VIEWED` entries at **09:39:29** (blocked payment) and **09:39:40** (approved payment), both with matching target payment UUID and authenticated `SSO_Admin` actor. The local React feed displayed **Live feed connected**.

**Disposition:** **MC-AUD-001 and payment-access portion of MC-AUD-004 OPERATOR-BROWSER PASS** on local evidence (also CI accepted). Browser-only evidence does **not**, by itself, independently certify PostgreSQL durability across restart or prove all actor-HMAC internals; those have existing isolated automated integration gates. The specific `RULE_ACTION_DENIED` negative path (MC-AUD-002), stale/rejected proposals and fresh policy-changing maker/checker are **CI ACCEPTED but not rerun locally**: deliberately avoid changes to the retained local policy. The operator's earlier 12 November original maker/checker evidence remains accepted and should not be repeated unnecessarily.

**Provenance:** supplied screenshots `Screenshot from 2026-11-24 09-39-24.png`, `09-39-34.png`, `09-39-49.png`, and `09-41-32.png`, plus the 23 November screenshots; **images not committed** to GitHub. Operator-reported checkout SHA from `git rev-parse HEAD` on 24 November 2026: `d3a54fcc19bb1f140a31ef3b9e7dc21f3633e355` (runtime image provenance not independently attested). The reproducible non-destructive walkthrough is [assessor demonstration section E](../submission/2026-11-20/05-assessor-demonstration.md#e-one-path-assessor-reproduction--atm-audit-prometheus-and-grafana-24-november-2026).

**Deferred:** a repository-wide documentation re-review and consolidation is intentionally postponed until all seven roadmap workstreams are complete.
