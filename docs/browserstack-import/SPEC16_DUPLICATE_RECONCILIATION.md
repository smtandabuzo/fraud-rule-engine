# Spec 16 — BrowserStack Test Management duplicate reconciliation

**Project:** Fraud Rule Engine - ATM UI synthetic contract (`PR-2`). **Status:** SIX OVERLAPPING SOURCE IDs IDENTIFIED; NO DELETION OR ARCHIVE PERFORMED. Source: read-only BrowserStack inventory GitHub Actions [#45430693414](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45430693414), artifact `browserstack-testmanagement-inventory-45430693414`, observed 24 November 2026.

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
