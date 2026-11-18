# ATM UI and maker–checker — operator browser evidence

**Captured:** 18 November 2026, 17:25–17:34 SAST, Chrome on local `http://localhost:5173`. **Source:** developer-provided screenshots and accompanying local outputs; these are **operator-observed**, not independent Playwright/E2E runs. [ATM detailed acceptance ledger](../../ATM-UI-MAKER-CHECKER-ACCEPTANCE.md).

## Admin view — policy and rule administration

| Original screenshot (local file name) | Visible observation | Accepted scope |
| --- | --- | --- |
| `Screenshot from 2026-11-18 17-25-14.png` | `Local Admin` / `SSO_Admin` browser session, ATM and general rules navigation, existing three fraud evaluations | Dashboard login/navigation **browser observed** |
| `Screenshot from 2026-11-18 17-27-00.png` | Three enabled ATM mandatory controls, **R599000** threshold, **00:00–05:00 SAST** restricted hours, **NG,KP,IR** terminal countries; updated timestamps; general rules are separate | Actual displayed effective configuration, **not** seed defaults |
| `Screenshot from 2026-11-18 17-27-28.png` | ATM maker/checker form defaults to ATM threshold with `{"threshold":"599000"}`, weight identified as unused by ATM-V1, two historical approved threshold proposals and system audit listing | ATM rule administration display; historical approval records shown |
| `Screenshot from 2026-11-18 17-31-38.png` | Admin unchecks **Enabled**, sees amber warning that a required disabled ATM control would make screening `UNAVAILABLE` **after approval** | **UI warning PASS**; proposal **not submitted** |
| `Screenshot from 2026-11-18 17-31-57.png` | Admin restores Enabled checkbox; warning disappears, unchanged displayed threshold | **Restored UI state PASS**; effective DB state was not changed by screenshot |

## Independent editor session — negative UI checks

| Original screenshot | Visible observation | Accepted scope |
| --- | --- | --- |
| `Screenshot from 2026-11-18 17-33-11.png` | Independent **Chrome incognito** authenticated session displays `Local Editor` with `SSO_Editor` | **Browser role/sign-in PASS**, not proof of full OIDC cryptography |
| `Screenshot from 2026-11-18 17-34-07.png` | ATM effective policy table is **not shown**; privileged configuration replaced by authorization notice | **Editor UI policy visibility restriction PASS** |
| `Screenshot from 2026-11-18 17-34-13.png` | ATM rule approvals shows **no submit/approve/reject controls**; no ATM proposals listed | **Editor UI maker/checker restriction PASS** |

## Evidence file custody

The original screenshot files were supplied in the assessment conversation. **Five selected images** (17:31:38, 17:31:57, 17:33:11, 17:34:07, 17:34:13) and checksum file are packaged as `atm-ui-operator-browser-evidence-2026-11-18.zip` (owner-held attachment, **not committed here**). The manifest contains SHA-256 values for each selected PNG. Original screenshots at 17:27 are separately present in the conversation. Excluded the 17:33:04 Keycloak login image because its browser URL contains OIDC request parameters.

**Do not claim:** authenticated editor direct BFF GET/POST `403`, backend signed actor identity validation through live OIDC, a fresh approved ATM policy alteration, or a new `0200→0210` result based solely on these screenshots. The general fraud rule metadata previously said R50000 when the live ATM threshold was R599000. [PR #28](https://github.com/smtandabuzo/fraud-rule-engine/pull/28) corrected that static general description to `Flags transactions exceeding the currently configured amount threshold`, with frontend regression test passing [CI #824](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44337751670).

## Original maker/checker acceptance remains verified (12 November)

[Spec 04](../../specs/04-verification-evidence-2026-11-12.md) records real separate browser/Keycloak proposer and approver, rejection of self-approval `403`, `RULE_APPROVED` audit, PostgreSQL rule parameter change to `599000`, and the two **core** REST boundary evaluations `599000 APPROVED` and `599001 FLAGGED`. This historical acceptance is **not invalidated**, but does not demonstrate new HMAC actor forwarding nor ATM-specific ISO post-change verdict.

**Open post-change acceptance:** [ATM-UI-01–09](../../ATM-UI-MAKER-CHECKER-ACCEPTANCE.md) reconciles exact screenshot PASS subchecks versus still-open API identity, status and ATM result checks; do not mark entire multi-part case PASS from one visual.
