# Playwright visual acceptance and controlled evidence publication (PW-VIS)

Playwright is the primary real-browser functional evidence. BrowserStack is complementary compatibility/catalogue evidence, not proof of these hosted executions. **No native HTML Playwright report is authorized for public distribution yet.**

## 1. Verified hosted execution

GitHub Actions Real Playwright E2E run **46269758560**, exact checkout **`feef25b18d2d8048bfaf25ad6bcfd5d4da4cfcdd`**, completed **SUCCESS**. Four real browser phases and the genuine native HTML report inspection succeeded, including Keycloak authentication, reversal presentation, independent maker–checker governance, and the fresh governed ISO outcome. The workflow ran the fail-closed synthetic report-export tests and removed the disposable environment.

The separate **PW-VIS credential isolation and export contract** run **46269758805** passed 3 launcher unit tests and 12 export-gate tests. The isolated diagnostic PR #146 at `b5f887631d8e84a962bafa01939a9b20812f355e` passed its five synthetic test scenarios and associated inspection/cleanup.

Only the existing **`confirmed-reversal-evidence`** artifact was uploaded by the successful real Playwright workflow. The four native Playwright HTML reports were **not** uploaded. The hosted runner was cleaned up. Consequently **the native reports from run 46269758560 are not available for later independent byte-level review**, even though automated genuine-report inspection passed. Never represent a locally reproduced report as the original hosted-run report.

## 2. Native report phase inventory

The real integration workflow generates distinct native HTML reports using Playwright 1.56.1:

| Phase | Required file | Validated behaviour |
| --- | --- | --- |
| Integration | `integration/index.html` | Keycloak OIDC sign-in, real BFF session and persisted core/ATM history |
| Reversal | `reversal/index.html` | Original transaction and confirmed reversal in authenticated React |
| Maker–checker pre | `maker-checker-pre/index.html` | Independent approval and negative-path governance |
| Maker–checker post | `maker-checker-post/index.html` | Fresh governed ISO decision in authenticated React |

The HTML reporter is enabled only with `PW_VIS_REPORT_DIR`; the list reporter remains. Automatic traces, screenshots and video are off for the real-service configs because authentication exchanges can contain credentials. Existing curated reversal evidence is separate.

## 3. Private reproduction and review boundary — NOT a publication step

1. An authorized operator reproduces all four phases in a **fresh, disposable, isolated environment**, using the exact committed code and documented synthetic fixtures. Never run policy-mutating tests against the retained assessor PostgreSQL instance. Capture the new run's real ID, checkout SHA, execution time, environment designation and pass/fail records. **A new run requires its own provenance; do not reuse run 46269758560 or its SHA as proof of report provenance if the checkout or execution differs.**
2. Keep raw native HTML in an access-controlled private workspace, outside the repository and excluded from uploads or public CI artifacts. Credential files and reports must not be placed in issue comments, pull-request attachments, the public repository or unrestricted GitHub Actions artifacts. Review access must be limited to the authorized independent reviewer. If no suitable private access path exists, **stop**: a passing CI run is not authorization to upload unreviewed reports to create one.
3. Execute `scripts/playwright-visual-export.py` in **inspection mode** on the complete four-phase directory using a private `0600` marker file containing the actual credential values used for that reproduction. For example (substitute only the private paths, do not print file contents):
   ```bash
   python3 scripts/playwright-visual-export.py /private/playwright-visual-reports \
     --markers /private/review-credential-markers.txt
   ```
   The script outputs a SHA-256 manifest only on success. It fails closed on matching exact credentials, configured heuristic patterns, malformed reports, unexpected phases/attachments and broken archive shape. This inspection is **necessary but not sufficient** for release: heuristic and exact-marker scans cannot prove absence of all possible secrets.
4. The **independent reviewer** must inspect the exact four native reports offline in the controlled workspace, including embedded report JSON, test/action titles, metadata, errors, stdout/stderr, navigation identifiers and any possible account/session/credential leakage. Confirm no attachments were unexpectedly included. Verify test claims against the corresponding execution logs and ensure no real customer, card or banking data is exposed.
5. Reviewer records approval for **exact file hashes**, not a branch, a test result, or a future rerun. Approval must include reviewer identity, review date, run ID, actual checkout SHA, four relative names and SHA-256 values, reviewer decision and any limitations. The existing export command expects a machine-readable JSON approval with **exactly** `run_id`, `checkout_sha`, `reviewer`, and `files`; any signed review note can be retained privately alongside it. JSON does not itself provide authenticated electronic signature or proof of independent review.
6. Only after reviewer approval, invoke the unchanged export gate using the approved JSON, private marker file and an absent output path:
   ```bash
   python3 scripts/playwright-visual-export.py /private/playwright-visual-reports \
     --markers /private/review-credential-markers.txt \
     --approval /private/approved-review.json \
     --output /private/reviewed-playwright-evidence.zip
   ```
   A file change after review must be rejected by manifest mismatch; an existing output path must be rejected. Treat generated output as private until its contents, recorded SHA-256 checksum and recipient access route have been independently reconciled. Do not assert that the current gate authenticates reviewer identity.
7. Authorized recipient distribution must have explicit access controls, an agreed retention/revocation policy, and an end-to-end SHA-256 confirmation. Never replace the reviewed ZIP with a new build under the same label. If the independent review or controlled-distribution capability is unavailable, **keep the release gate open**.

### Reviewer decision record (private)

| Field | Required evidence |
| --- | --- |
| Review identity | Name/role and independence from report preparation |
| Execution identity | New run ID, exact checkout SHA, CI/job result and timestamp |
| Scope | All four HTML paths plus embedded report structure and sensitive fields |
| Integrity | Individual SHA-256 values checked against reviewed bytes |
| Privacy | Explicit ACCEPT/REJECT and any findings; no unreviewed attachments |
| Distribution | Named recipient(s), private access method, expiry/revocation policy |
| Final sign-off | Reviewer approval of **these exact bytes**, then separate owner release approval |

## 4. Offline viewing after authorization

In an authorized private workspace, native HTML may be viewed locally with `npx playwright show-report <phase-directory>`, using a compatible pinned Playwright version. HTML reports are executable web content: open only trusted, reviewed artifacts in a suitable isolated viewer. Do not distribute test traces, video or screenshots outside their own curated reviewed contract.

## 5. Publication and assessor navigation — BLOCKED

After private review and authorized distribution only, update the root README to put a Playwright evidence section **before** BrowserStack, with real reviewed screenshots/preview thumbnails (640 px), explicit run ID and SHA-256 provenance, the approved ZIP location and offline instructions. Do not create placeholder download URLs, fabricated screenshots or imply BrowserStack catalogue entries are test execution records.

Dynamic rule creation evidence is a **future Spec 18** scope item; the PW-VIS baseline must not claim a UI/runtime authoring feature before it is delivered.

## 6. Acceptance register

| ID | Gate | Status |
| --- | --- | --- |
| PW-VIS-01/02 | Four opt-in native HTML phases | **PASS** — hosted inspection in run 46269758560 |
| PW-VIS-03 | Existing curated reversal evidence | **PASS** — original bounded artifact retained; native reports withheld |
| PW-VIS-04A | Exact-marker and heuristic negative tests | **PASS** — synthetic regression, run 46269758805 |
| PW-VIS-04B | Genuine native report automated validation | **PASS** — run 46269758560 |
| PW-VIS-04C | Independent human privacy review of exact native files | **OPEN** — hosted raw bytes not retained |
| PW-VIS-05 | Hosted Keycloak, payment, reversal, maker–checker results | **PASS** — run 46269758560 |
| PW-VIS-06 | Approved, hash-bound controlled distribution | **OPEN** |
| PW-VIS-07 | Genuine README visual previews and verified release link | **OPEN** |
| PW-VIS-08 | Independent recipient offline viewing and digest check | **OPEN** |
| PW-VIS-09 | Dynamic rule creation visual evidence | **DEFERRED** — Spec 18 |
| PW-VIS-10 | Final acceptance and owner release decision | **OPEN** |

No fraud rules, database migrations, payment correctness logic, performance thresholds or production security controls are modified by this documentation update. PR #144 remains an independent workstream. **Do not merge PR #145 or publish native HTML until the review and distribution gates are complete.**
