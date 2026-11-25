# Spec 16 — BrowserStack Test Management duplicate reconciliation

**Project:** Fraud Rule Engine - ATM UI synthetic contract (`PR-2`). **Status:** SIX OVERLAPPING SOURCE IDs IDENTIFIED; NO DELETION OR ARCHIVE PERFORMED. Source: read-only BrowserStack inventory GitHub Actions [#45430693414](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45430693414), artifact `browserstack-testmanagement-inventory-45430693414`, observed 24 November 2026.

## Current verification — run #45587958484 (25 November 2026)

**PASS — authenticated read-only verification of all twelve cases, including actual linked test results.** Workflow [#45587958484](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45587958484), tested revision `60b34348db9157165ae99019d2f68ac8e87dc870`, uploaded short-lived artifact `browserstack-duplicate-reconciliation-45587958484` (ID `15010075720`). All comparisons below are from this artifact, not inferred from case-version history.

| Logical ID | Keep automated primary | Linked result records | Imported duplicate to archive | Linked results |
| --- | --- | ---: | --- | ---: |
| PW-003 | TC-99 | 9 | TC-591 | 0 |
| PW-004 | TC-100 | 4 | TC-592 | 0 |
| PW-005 | TC-101 | 4 | TC-593 | 0 |
| PW-006 | TC-102 | 4 | TC-594 | 0 |
| PW-007 | TC-104 | 4 | TC-595 | 0 |
| PW-010 | TC-103 | 4 | TC-598 | 0 |
| **Total** | **6 automated** | **29** | **6 nonautomated** | **0** |

- The six original automated cases have historical **Passed and Failed** results associated with test runs `TR-16`, `TR-17`, `TR-18`, and `TR-19`; a result count is not a count of distinct runs and does not certify current Safari compatibility.
- The six imported reference records are marked `not_automated`, have **zero** linked Test Results, and contain generic source-reference steps. Unique scope qualifications for PW-007 and PW-010 remain recorded in the executable/spec documentation.
- **Disposition approved by evidence:** retain the original six automated IDs and recommend **reversible archiving** of the six imported duplicates; do not delete or migrate execution records. **Archival has NOT been performed**; the latest independently verified project inventory remains **253 active cases** and six duplicate logical IDs.
- After archiving, rerun [the read-only project inventory workflow](../../.github/workflows/browserstack-testmanagement-inventory.yml) to verify **247 active cases** and no active duplicate logical IDs. Archive behavior may affect active-case count; do not claim it succeeded before verifying.
- CI run SUCCESS confirms the reconciliation script completed and stored evidence, **not** that the historical browser tests are passing today.

**Supersession:** sections below describe earlier evidence checkpoints before actual Test Results links were retrieved. Statements saying associations are 'not yet proven' refer to those historical checkpoints, not this completed read-only comparison.


## Canonical case mapping and preservation decision

The pre-import project had 232 active cases (226 imported backend cases plus six existing automatically generated Playwright cases). After importing the separate 21-case GitHub browser/maker-checker CSV, the project had 253 cases: all 21 imported, **six duplicate logical PW IDs** and no missing stable PW/MC identifiers. GitHub test case title prefixes, not BrowserStack-assigned IDs, define logical identity.

| Logical test | Preserve primary pre-existing automated case | New imported reference case | Scenario equivalence |
| --- | --- | --- | --- |
| PW-003 | TC-99 | TC-591 | ATM live-history deep-link and persisted rows; imported title describes navigation only |
| PW-004 | TC-100 | TC-592 | Approved authorization separately from fraud decision; three untriggered rule outcomes |
| PW-005 | TC-101 | TC-593 | Country block, issuer not persisted, and no inferred absent-rule outcomes |
| PW-006 | TC-102 | TC-594 | Historical payment without persisted fraud evidence must be UNAVAILABLE |
| PW-007 | TC-104 | TC-595 | Editor denied privileged ATM-history UI (mocked UI; separate genuine BFF 403 coverage) |
| PW-010 | TC-103 | TC-598 | HTTP 503 feed disconnection; never fabricate empty feed or authorization |

**Keep primary automated IDs active** because they predate the CSV import and may carry automation linkages/execution history. **Keep imported IDs intact for now** because their source-derived acceptance text might have additional useful detail. An older automated case's passing run does not establish current full Safari acceptance.

## Required checks before marking reconciled

For **all 12** cases, use the BrowserStack read-only APIs to collect, without printing credentials:
- Exact title, template, current automation status and folder;
- Description, preconditions and steps/expected outcome (compare these to the source `frontend/e2e/atm-history.spec.ts` and `docs/specs/11-playwright-browser-functional-acceptance.md`);
- Number of history versions, whether linked test runs/automation references exist when visible; exact test run linkage may require separate read-only Test Runs endpoints.
- Identify any acceptance text unique to each imported reference that should be incorporated into the *GitHub canonical documentation* before an archive. Do not overwrite automated case metadata or history in place.

**Proposed reversible final state, only after review:** keep TC-99/100/101/102/103/104 as authoritative active automation cases; archive TC-591/592/593/594/595/598 as imported reference duplicates **only if** their descriptions/steps are preserved in the GitHub documentation and imported cases have no unique execution dependencies. BrowserStack archive retains history and metadata and is reversible. Never call the DELETE API.

Active case totals *after such a reviewed archive* would be 247 unique logical cases (226 backend + 10 PW + 11 MC). **Current actual count remains 253 active** until BrowserStack confirms archival. Archived cases stay in the archive and can be restored.

**Do not automatically archive imported cases:** we must first verify content, automation status, history and actual run associations. The read-only reconciliation workflow does not mutate BrowserStack.

## Test Management vs execution

These are **test catalogue IDs**, not a claim that six browser scenarios pass on all remote browsers. Windows/Android prior runs were green for these cases; macOS/iOS Safari remain FAILED. The standalone Spec 15 Locust p95 <=750 ms and p99 <=1500 ms remain FAILED and unaffected.

Documentation: https://www.browserstack.com/docs/test-management/api-reference/test-cases (GET history and archive/unarchive behavior).

## Verified 12-case metadata/content audit — 25 November 2026

**Evidence:** manually dispatched, read-only [GitHub Actions run #45432404448](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45432404448), artifact `browserstack-duplicate-reconciliation-45432404448` (short retention). The artifact was downloaded and inspected on 25 November; every pair was retrieved successfully by the Test Management API.

| Logical case | Canonical automated case | Imported copy | Content comparison and preserved acceptance nuance |
| --- | --- | --- | --- |
| PW-003 | TC-99 | TC-591 | Canonical automated title additionally requires persisted read-model rows, not only navigation. |
| PW-004 | TC-100 | TC-592 | Both require actual three non-triggered rules and separately displayed `00` authorization. |
| PW-005 | TC-101 | TC-593 | Both require country-block decision, missing persisted issuer and no fabricated unevaluated rules. |
| PW-006 | TC-102 | TC-594 | Both require `UNAVAILABLE` rather than a fabricated approved fraud evaluation. |
| PW-007 | TC-104 | TC-595 | Imported copy explicitly states **mocked UI only; independent BFF HTTP 403 verification remains a separate gate**. Keep this limitation in Spec 11. |
| PW-010 | TC-103 | TC-598 | Imported copy explicitly states **mocked Chromium browser contract; real upstream dependency failure is a separate test**. |

**Original automated records:** `automation_status=automated`, `template=test_case_text`, folder `62766082`; API reported one case-history entry each, empty description and no step array. Their executable assertions are in [`frontend/e2e/atm-history.spec.ts`](../../frontend/e2e/atm-history.spec.ts), not the BrowserStack case detail.

**Imported reference records:** `automation_status=not_automated`, `template=test_case_steps`, folder `62772197`, `status=Active`; API reported one history entry each. Their steps are **generic references to the GitHub catalogue**, not fuller procedural acceptance steps. Their unique scope notes for PW-007/PW-010 are already recorded in [Spec 11](../specs/11-playwright-browser-functional-acceptance.md), and the other descriptions duplicate or abbreviate the existing executable tests/specification.

**Implication:** The imported copies contain no additional execution evidence or detailed steps that would justify supplanting the six original automated records. The existing `TC-99…104` identifiers should remain authoritative.

**Not yet proven:** `history_count=1` is a version-history count, **not** a count of executed test runs or proof of run association. The read-only detail API did not supply complete test-run linkage; do not archive until linked automated execution history has been verified in the BrowserStack UI or by a separate authenticated read-only Test Runs inquiry.

**Proposed disposition, not executed:** once run association is verified, use BrowserStack's reversible **Archive** action on imported reference IDs `TC-591`, `TC-592`, `TC-593`, `TC-594`, `TC-595`, `TC-598`; retain original automated IDs. Do not delete records. After archiving, run the separate [inventory workflow](../../.github/workflows/browserstack-testmanagement-inventory.yml) and require exactly **247 active unique cases** and **zero active duplicate source IDs** before declaring finished. Until a fresh inventory confirms archival, the last verified count remains **253 active, six duplicate logical IDs**.

The API comparison made **no writes** to BrowserStack.

## Read-only Test Results linkage follow-up

BrowserStack's official Test Management API provides `GET /api/v2/projects/{project_id}/test-cases/{test-case-identifier}/results` for **actual test results across test runs**; these are independent of the case version-history count. The [manual comparison workflow](../../.github/workflows/browserstack-reconcile-duplicates.yml) now queries this additional GET-only endpoint for all twelve records and returns a short-lived private artifact with result counts, `TR-...` identifiers, statuses and timestamps (no secrets or raw response bodies).

**Execution gate:** Run the updated workflow on `main` after this change is merged, then inspect its artifact. Do not infer links from old historical counts. Imported duplicates should remain active until actual Test Results associations have been examined and archival is explicitly reviewed. No BrowserStack mutation is included in this workflow.

Reference: https://www.browserstack.com/docs/test-management/api-reference/test-results
