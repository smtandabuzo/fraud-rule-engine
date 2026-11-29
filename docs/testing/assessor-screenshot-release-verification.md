# Assessor screenshot evidence — release and independent recipient verification

**Status:** Nine authentic, developer-reviewed PNGs plus two offline curated gallery ZIPs are committed to PR #147. Independent recipient access verification was **NOT PERFORMED**; the owner accepted an explicit **documentation-release exception** (not a PASS). See [final release decision](assessor-evidence-release-decision-2026-11-29.md). Native Playwright and Locust HTML reports are NOT part of these packages.

## Evidence routes on the documentation branch

| Evidence | Browse first | Download | SHA-256 of downloadable ZIP |
| --- | --- | --- | --- |
| Genuine Playwright, 3 actual browser captures | [README 640px clickable previews](../../README.md#automated-testing-and-test-management), [test-to-image index](playwright-genuine-browser-evidence.md) | [Playwright gallery ZIP](evidence/playwright-real/Playwright_Authentic_Browser_Evidence.zip) | `7591350049bbc3dcfcca57727e97cb702e5ef47bd8512fae8357a6e3f8b9597f` |
| Genuine Locust, 6 historical report crops | [README 640px clickable previews](../../README.md#automated-testing-and-test-management), [performance index](locust-assessor-report.md) | [Locust gallery ZIP](evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip) | `3086e55988250118535c9c5bdf8fb6d863639701ab7083ba9508744632166746` |

**Original Playwright CI:** [run 46269758560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46269758560), SHA `feef25b18d2d8048bfaf25ad6bcfd5d4da4cfcdd`. Screenshot files `original-approved.png` (PW-004/005-REAL), `confirmed-row.png` and `confirmed-details.png` (REV-UI) were captured by those Playwright tests. No actual Playwright reporter HTML, login screenshot or maker–checker screenshot is distributed.

**Original Locust benchmark:** [run 45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), SHA `33727d2d63b3ac1e87e48634f20d6990a74f876c`. Ten-user synthetic preflight HTTP acceptance, not ISO TPS or production scale. Original five-user HTML shows 140 requests, CSV 137; unresolved discrepancy is disclosed.

**Historical developer/operator application screenshot inventory** is [separate](application-operator-evidence.md). Its images are not in either genuine Playwright or Locust gallery.

## Completed engineering checks

- Nine image PNG blobs exist in draft PR #147's exact Git tree. Their Git blob SHA-1 identifiers match independently calculated SHA-1 of the exact PNG payloads.
- README references contain nine image `src` and nine corresponding full-size `href` links and two ZIP download links. All eleven distinct referenced paths resolve within the same branch tree.
- Both original offline ZIP archives were locally reopened. All images match the SHA-256 and byte sizes in each contained `manifest.json`; `index.html` SHA-256 matches the manifest and all gallery images are linked. The only external gallery references point to the corresponding recorded GitHub Actions run.
- Branch documentation-only CI run [46282215654](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46282215654) PASS at `ece7525c9fa60800e6a7fde256e78cfa5f19fb6c`, including README image-link validation. Skipped Java/other workflows are **not** represented as rerun or PASS.
- The two derived gallery ZIPs are curated **image-only** packages with new offline galleries. They are not the original native report artifacts and do not imply independent security review.

## Required recipient-side checks — **NOT YET PERFORMED**

The assessor or another explicitly authorized independent recipient must perform the following with their **own GitHub identity and access rights**; the repo owner cannot substitute their authenticated session for this check.

1. Open the documentation branch README using the intended recipient account. Confirm 3 Playwright and 6 Locust image previews actually render, can be clicked and display full-size PNGs.
2. Open each ZIP link, use GitHub's **Download raw file** control if it is displaying a binary file page, and save the exact ZIP locally. Avoid saving the GitHub HTML wrapper page.
3. Compute the two ZIP hashes with `sha256sum Playwright_Authentic_Browser_Evidence.zip Locust_Authentic_Performance_Evidence.zip` and compare each against the table above.
4. Extract each ZIP to a separate directory; open each `index.html` offline, verify all images load, compare the displayed evidence with the identified tests/benchmarks and confirm the ZIP contains **no native Playwright or Locust HTML reports**.
5. Verify the intended recipient can open the historical GitHub Actions run, if necessary for evidence provenance. Private repo access may require an invitation; do not assume public access.
6. Record recipient name/role, UTC time, repo access method, both SHA-256 digests, screenshot visibility (3/3 and 6/6), offline gallery results, and any issues. Only then mark independent recipient-access verification **PASS**.

**If the recipient has no repo access, the release remains blocked:** provision an appropriately scoped verified access route before requesting the check. Do not publish raw native reports or confidential test logs to solve an access problem.

## Owner-approved documentation-release exception

The owner instructed closure of the remaining distribution gate for the portfolio assessment. The release decision is **closed by explicit risk acceptance**, not by evidence of an independent recipient downloading either ZIP. Because the GitHub repository is private, intended assessor access still requires valid repository permissions. Keep the checklist below as an **open recipient follow-up** rather than describing it as completed. See [release decision](assessor-evidence-release-decision-2026-11-29.md).

## Release disposition

| Gate | Status |
| --- | --- |
| Source images developer-reviewed and exact hashes recorded | **PASS** |
| Authentic previews and ZIPs added to draft branch | **PASS** |
| Git tree path and offline ZIP integrity audit | **PASS** |
| Documentation-only exact-head CI and README link validation | **PASS** — run #46282215654, SHA `ece7525c9fa60800e6a7fde256e78cfa5f19fb6c` |
| Recipient account login, actual download, hash and offline viewing | **NOT PERFORMED — owner-accepted release exception; follow-up open** |
| Final owner release review and PR #147 merge | **OWNER RELEASE AUTHORIZED WITH EXCEPTION**; actual merge remains separately verifiable |
| Native Playwright HTML independent review/controlled export | **OPEN — separate PR #145** |

Any modification of the bytes or package paths after recipient verification requires another appropriate check. This is an assessment-specific curated image distribution policy, not general production release certification.
