# Playwright visual acceptance and evidence publication (PW-VIS)

Playwright is the primary functional browser execution evidence; BrowserStack remains complementary compatibility and catalogue evidence. This increment enables native HTML report generation, not public distribution.

## Report phases

The real integration workflow sets PW_VIS_REPORT_DIR separately for integration, reversal, maker-checker-pre and maker-checker-post. The list reporter remains active. Trace, automatic screenshot and video settings remain off. Existing curated reversal evidence upload remains unchanged.

## Privacy boundary

Native HTML reports can embed assertion errors, source snippets, stdout, stderr and attachments. Raw reports are not uploaded by this increment, including on failure. Do not enable unrestricted recording or upload raw test-results directories. Before distribution implement and test a fail-closed evidence review/export gate, including attachment inspection and credential-marker negative tests. Use synthetic data only. Do not execute mutating maker-checker tests on retained assessor data.

## Local viewing

In a guarded disposable environment, set PW_VIS_REPORT_DIR to a distinct local output directory when executing an existing Playwright config. From frontend, use npx playwright show-report playwright-visual-reports/integration to view the integration report. Repeat for other phases. Do not commit generated report directories.

## Publication plan

Publish reviewed report ZIP with exact run ID, checkout SHA, phase outcomes, genuine curated screenshots, SHA-256 manifest and offline viewing instructions. Root README should place Playwright before BrowserStack with clickable 640px genuine report/application previews and links to the detailed index and downloadable evidence release. No placeholder report links or fabricated screenshots. Historical results must remain labelled. Dynamic rule creation evidence is added as Spec 18 increments mature.

## Acceptance register

- PW-VIS-01/02: opt-in HTML reporter and distinct phase directories implemented; hosted execution pending.
- PW-VIS-03: existing curated reversal screenshots retained; additional genuine captures pending.
- PW-VIS-04: privacy/export gate pending; raw report publication prohibited.
- PW-VIS-05–08: hosted report inspection, distribution, README previews and independent viewing pending.
- PW-VIS-09/10: dynamic rule evidence and final reconciliation pending.

PR 144 is independent; no changes to its branch or acceptance gates. No fraud logic, database schema, performance thresholds or existing browser assertions changed.
