# BrowserStack Test Management — GitHub test-case import

**Source of truth:** the versioned GitHub specification/test-case catalogues on `main`. This directory provides **import-ready CSV data**; creating these files in GitHub does **not** itself create cases in the user's BrowserStack Test Management account.

## Files

| CSV | Count | Scope |
| --- | ---: | --- |
| [browser-github-testcases.csv](browser-github-testcases.csv) | 21 | Spec 11 `PW-001…PW-010` and Spec 12 `MC-001…MC-011`; React/Keycloak/BFF and maker–checker acceptance (some cases require real services, not synthetic BrowserStack Automate) |
| [backend-github-testcases.csv](backend-github-testcases.csv) | 226 | Documented stable `TC-05`, `TC-06`, `TC-07`, `TC-08` and `TC-09` identifiers from GitHub catalogues; includes unit, integration, operator and deferred test cases |

**Important:** These rows include source-documented case IDs, titles, requirements, preconditions/steps/expected results **when stated in the source** and a link to the original test catalogue. Some historical documentation mentions CI statuses that may have been superseded. The CSV's `Source-reported status` is a **textual note**, not an imported execution verdict; the importer must **not automatically mark cases PASS**. Empty source details are explicitly identified as requiring review rather than fabricated.

## Import to BrowserStack Test Management

1. Open BrowserStack **Test Management**, choose/create the intended project, and open its **Test Cases** section.
2. Select **Import test cases** → **CSV**; import the smaller browser file first into a folder such as `Fraud Rule Engine / Browser UI & Maker-Checker`.
3. Set separator to comma, encoding UTF-8 and headers on first row. Map `Title` to **Test Case Name/Title**, `Description` to **Description**, `Preconditions`, `Steps`, `Expected Result` to their respective fields when supported.
4. Map `Source ID`, `Source URL`, `Category` and `Source-reported status` to custom fields if configured; otherwise keep the GitHub case ID at the start of every Title and retain the original link. **Do not map Source-reported status to execution result.**
5. Preview first, check IDs, and confirm import. Then import the larger backend file into a separate folder such as `Fraud Rule Engine / Backend ISO & Recovery`. Avoid reimporting the same files twice without deduplication: the CSV contains stable external IDs, not guaranteed BrowserStack internal case IDs.
6. Verify the resulting case counts and titles against the CSVs. BrowserStack **Automate** test execution is distinct from **Test Management** case creation; importing cases does not itself run Playwright, create test runs, or link execution results.

BrowserStack documentation: https://www.browserstack.com/docs/test-management/quick-import/import-csv

## Provenance and acceptance boundaries

- These imports were derived from eight actual GitHub documents, including the source catalogue for each row. Content is *not* inferred from unrelated project memories.
- Backend test cases are **not** browser tests. Publishing their documentation in Test Management does not mean BrowserStack Automate can execute them; any automated-result integration requires explicit mapping to Java/CI jobs.
- PW-003/004/005/006/007/010 are the synthetic React BrowserStack Automate contract cases. PW-001/002 and MC-001…MC-011 need distinct real-service evidence. Preserve these boundaries in test management.
- **Spec 16** Safari macOS/iOS compatibility remains FAILED after prior unsuccessful runs until a new verified remote run proves otherwise.
- **Spec 15** latency acceptance remains FAILED against unchanged p95 <=750ms and p99 <=1500ms. Test case imports must not imply a performance PASS.

## Reconciliation after import

Record the BrowserStack project ID, imported folder IDs, imported case counts, and any rejected CSV rows **without storing secrets**. The BrowserStack Test Management account is not connected to this GitHub workflow, so no claim of successful account-side import is made here.
