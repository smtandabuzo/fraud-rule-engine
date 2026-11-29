# Historical ATM application evidence — separate from Playwright

> **Classification:** HISTORICAL DEVELOPER / OPERATOR SCREENSHOTS — DEVELOPER-REVIEWED CURATED SOURCE PACKAGE; DISTRIBUTION PENDING. **These are NOT screenshots captured by Playwright tests or the successful GitHub Actions run #46269758560.** This collection is retained for application-feature illustration, not test-execution proof.

## Original image inventory

The following three source images were retained from the earlier private curated application-evidence package, with their bytes preserved unchanged:

| File | What it illustrates | Evidence boundary |
| --- | --- | --- |
| `atm-live-history.png` | React ATM Transactions live feed with earlier synthetic payment records | Several historical statuses including a **PENDING** reversal; does **not** prove a confirmed reversal or Playwright execution |
| `atm-payment-fraud-details.png` | React payment-details view and its persisted ATM-V1 fraud outcomes | Historical operator view; does **not** prove the exact successful CI-run transaction |
| `postgres-retained-payments.png` | PostgreSQL payment lifecycle rows in a developer database client | Developer-operational database capture; **not** Playwright browser or CI test output |

### Provenance and limitations

- **Source:** previously preserved `LOC-VIS-04_PW-VIS-curated-private-review-candidate.zip`, specifically its `playwright/` subfolder; that former folder name was a **presentation classification error**. The images themselves are not claimed to be synthetic regenerations.
- **Correct retention category:** `Fraud Rule Engine/Restricted Evidence/ATM-Historical-Application` in the owner's private ChatGPT Library. A separate private ZIP includes the three original images, an offline gallery, file hashes and the evidence disclaimer.
- The exact capture date/run of each historical image is not asserted as an independently verified CI provenance. Do not infer automated execution or current application state from an image.
- Any visible local synthetic RRN, internal dev hostname, UUID or other identifier must be inspected before an assessor release. The exact source curated package was **developer-approved for assessment evidence preparation on 29 November 2026** (SHA-256 `f104882fd395fe7c7a7f2a88a41412c075defdbb97688ddca3e466e6bccfad3b`). Assessor distribution of a released copy still requires its own recipient-access verification.
- Technical correctness of CI/browser claims should be grounded in [genuine Playwright execution evidence](playwright-genuine-browser-evidence.md) and its GitHub Actions run. The [Locust performance report](locust-assessor-report.md) is an independent performance stream and must not be conflated with either application or browser captures.

## Release route

Keep the historical application evidence in its **own documentation section**, with its own screenshots, hashes, owner review decision and access verification. Do not substitute these images for real Playwright screenshots or mix them into a native Playwright report download.

**Developer-reviewed technical assessment evidence — exact source package approved; assessor distribution remains pending; no independent third-party security review claimed.**
