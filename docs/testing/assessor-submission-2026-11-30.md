# Assessor submission — 30 November 2026

Frozen application baseline: `1a6a4c093d464366347fa45592e0792a8d9c2e4a`. [Main CI 46430724556](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46430724556) completed successfully. This is an application baseline, not independent clean-checkout or recipient signoff. Documentation changes do not alter runtime functionality.

## Review routes

| Purpose | Start here |
|---|---|
| Architecture and startup | [README](../../README.md), [system walkthrough](system-walkthrough.md) |
| Core REST and live synthetic ATM | [README getting started](../../README.md#getting-started), [deployment guide](../DEPLOYMENT.md) |
| Existing rule modification without redeployment | [Spec 12 maker–checker](../specs/12-maker-checker-iso-policy-acceptance.md), [real browser run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46303536213) |
| Confirmed synthetic reversal | [Recovery walkthrough](spec09-synthetic-reversal-recovery-walkthrough.md) |
| Playwright actual screenshots | [Evidence inventory](playwright-genuine-browser-evidence.md), [offline gallery ZIP](evidence/playwright-real/Playwright_Authentic_Browser_Evidence.zip) |
| Locust historical HTTP preflight | [Report](locust-assessor-report.md), [offline gallery ZIP](evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip) |
| BrowserStack case definitions | [Catalogue screenshots](browserstack-testmanagement-authentic-ui-2026-11-28.md), [evidence prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-browserstack-catalogue-2026-11-28) |
| Browser compatibility | [Spec 16](../specs/16-browserstack-compatibility-acceptance.md) |
| Monitoring | [Operational runbook](operational-runbook.md), [OA-02](oa02-payment-prometheus-grafana-acceptance.md) |

## Demonstration boundary

Use a fresh isolated checkout and follow README credential preparation before first startup. Existing maker–checker workflow changes supported rule configuration; verify a fresh synthetic transaction and retained earlier evidence. New rule instance creation, immutable policy revisions and exact revision evidence are deferred under Spec 18; draft PR #156 is excluded. Ordinary local dispense recovery is pending, not confirmed; use the documented isolated confirmed-reversal test evidence. Historical Locust results are HTTP preflight, not ISO TPS. BrowserStack catalogue images are case definitions, not execution results. Native Playwright/Locust HTML reports are not distributed.

## Release disposition

Owner submission authorization and actual assessor repository access remain to be confirmed. Independent recipient download/readability, clean-checkout execution, rendered diagram review and exhaustive external link checks are not claimed. TC-09-014 remains partial/open; OA-03–06 and production AWS deployment are deferred. OA-02 bounded hosted and operator-local evidence is recorded separately. No real issuer, physical dispense, settlement or production certification. See [reproducibility checklist](assessor-reproducibility-checklist.md). No further functional development is required for the bounded submission; unresolved checks are disclosed rather than waived or reported as passed.
