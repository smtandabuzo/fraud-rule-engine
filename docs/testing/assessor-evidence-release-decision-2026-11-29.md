# DOC-08 — Final assessor evidence documentation-release decision

**Decision date:** 29 November 2026 (Africa/Johannesburg)

**Decision:** **AUTHORIZE DOCUMENTATION RELEASE WITH AN EXPLICIT RECIPIENT-VERIFICATION EXCEPTION** — sole project owner instructed to close the remaining distribution gate and proceed with the release decision. This is an assessment portfolio release, **not an assertion that a separate assessor account has accessed or downloaded the packages**.

## Scope of release

- Three genuine Playwright screenshots from [Real Playwright CI #46269758560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46269758560), source checkout `feef25b18d2d8048bfaf25ad6bcfd5d4da4cfcdd`, with clickable 640px README previews, full-size original PNGs and a three-image offline ZIP gallery.
- Six genuine Locust crops from [accepted Spec 15 run #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), checkout `33727d2d63b3ac1e87e48634f20d6990a74f876c`, 640px clickable README previews, full-size PNGs and six-image ZIP gallery.
- Separate historical developer/operator screenshot **documentation only**; these are not Playwright CI captures and are not contained in the Playwright or Locust image-only ZIPs.
- Supporting evidence registers, documented private source approvals, benchmark acceptance metrics and disclosures. The unexplained 5-user warmup HTML (140) versus CSV (137) discrepancy is preserved.

## Exact released galleries

| Evidence | ZIP in repository | SHA-256 |
| --- | --- | --- |
| Playwright three-image gallery | [Playwright_Authentic_Browser_Evidence.zip](evidence/playwright-real/Playwright_Authentic_Browser_Evidence.zip) | `7591350049bbc3dcfcca57727e97cb702e5ef47bd8512fae8357a6e3f8b9597f` |
| Locust six-image gallery | [Locust_Authentic_Performance_Evidence.zip](evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip) | `3086e55988250118535c9c5bdf8fb6d863639701ab7083ba9508744632166746` |

These packages are deliberately **curated image-only evidence**, with `index.html` and a per-image hash manifest. They **do not** release the native Playwright HTML reporter files, original native Locust report HTML, uncurated diagnostic ZIP or secret marker files. PW-VIS-04C / native export controls remain a distinct OPEN requirement.

## Final evidence gate dispositions

| Gate | Final decision | Basis / limitations |
| --- | --- | --- |
| Original execution provenance | PASS | Recorded immutable GitHub Actions run IDs and tested commits |
| Curated screenshots genuine and correctly attributed | PASS | Actual Playwright screenshot calls and preserved original artifact; original Locust report bytes and vetted crops |
| Sole-developer visual privacy review | APPROVED | Explicit owner approvals for exact private source packages on 29 November 2026; no independent third-party audit claimed |
| Screenshot/ZIP hashes and image-only content | PASS | Local ZIP re-open and manifest checks; all 9 source screenshot SHA values matched; two exact gallery ZIP hashes recorded |
| README previews/full-size hrefs and ZIP paths | PASS | Nine full-size image paths, 18 HTML `src`/`href` occurrences and two ZIP paths resolve in the exact PR Git tree |
| Exact-head documentation CI | PASS at pre-release checkpoint | GitHub Actions #46282872630 on commit `6c690e4714e4c96e31638939f7a2a5b49959fe38`, README image-link job success; verify CI again for this decision-document change |
| Authenticated owner's repository access | PASS | Authenticated repo metadata confirms file paths and that repository is **private** |
| Independent assessor-account access, downloads, offline image viewing and digest checks | **NOT PERFORMED — EXCEPTION ACCEPTED BY OWNER FOR DOCUMENTATION RELEASE** | No independent recipient identity or account was available. **Do not mark PASS.** Private GitHub repository access is required. Recipient check should be completed after access is granted, but is not treated as evidence already collected. |
| Final PR merge | PENDING until actual merge result recorded | Release decision authorizes a merge **if repository branch rules and latest exact-head CI pass**; do not bypass protections |

## Release exception and risk

The project owner requested to close the remaining release gate despite the absence of a separate assessor-account check. Therefore the **release decision is closed by explicit owner risk acceptance**, not by verification success. The known risk is that an intended assessor may lack GitHub repository access, or might encounter download/offline viewing issues. The repository is **private**; the README links do not make it public.

At assessor handoff, grant the intended reviewer appropriate repository permissions through normal GitHub controls and perform the independently recorded [recipient checklist](assessor-screenshot-release-verification.md). If the assessor cannot view the files, correct access and retest; never substitute restricted native HTML to bypass access limitations.

## Change boundaries

No Java, ISO/payment lifecycle, fraud policy, browser test, Locust workload, benchmark threshold, authentication runtime, PostgreSQL schema or production deployment code is changed by this release. Existing CI tests not run because of change filters must not be described as passing in this PR. Spec 18 dynamic rule creation remains a separately open product workstream on PR #144.

**Release owner signoff interpretation:** The user's instruction to close the remaining distribution gate authorizes the documented exception and final documentation-release decision, but is not represented as an independent reviewer test or third-party security approval.
