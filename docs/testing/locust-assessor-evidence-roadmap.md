# LOC-VIS — Assessor-facing Locust evidence and documentation roadmap

> **Assessment release policy:** [Developer-reviewed assessment evidence](developer-reviewed-assessment-evidence.md) applies to **curated screenshots and summaries only**. Native full HTML/ZIP evidence is separately restricted. Documentation and evidence preparation only. The original HTML reports are recovered and checksum-verified, but remain **PRIVATE / NOT PRIVACY-REVIEWED / NOT APPROVED FOR ASSESSOR DISTRIBUTION**. This page is a readable index of historical measurements, **not** a claim that the latest application branch has been load-tested.

## Accepted historical benchmark — factual evidence

- **GitHub Actions:** [Spec 15 run #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), SUCCESS.
- **Actual tested checkout:** `33727d2d63b3ac1e87e48634f20d6990a74f876c`.
- **Scope:** isolated, synthetic ATM-V2 fraud-preflight HTTP `POST /api/v2/atm/assessments`, through the gateway. No end-to-end ISO-8583 TPS, issuer authorization, dispensing, settlement, production capacity or AWS infrastructure claim.
- **Steady-state test:** 10 virtual users, 120 seconds, 1,180 requests, 0 failures, 9.912 requests/s, p95 110 ms, p99 130 ms; **PASS** against pre-existing thresholds: >=200 requests, >=5 requests/s, <=1% failures, p95 <=750 ms, p99 <=1500 ms and a mandatory resource verdict PASS.
- **Accepted-resource evidence:** 21 metric samples, 20 UP samples, process CPU peak fraction 0.113, heap peak 265.7 MiB. The resources monitor records verdict-counter changes across the wider measurement period, not solely the steady interval.
- **Other bounded observations:** 5-user warmup and 20-user exploratory stages were measured separately and must not be represented as production capacity acceptance.

The canonical detailed source is [Spec 15 measured performance disposition](spec15-performance-disposition-2026-11-25.md), with retained [CSV, resource verdict and environment text](evidence/spec15-run-45571686649/).

## LOC-VIS-01 — original source preservation (PASS, restricted)

GitHub Actions artifact `spec15-atm-preflight-45571686649`, **artifact ID 15003032196**, remains available as of 29 November 2026; expiry was reported as **9 December 2026 at 08:01 UTC**. Its original ZIP was recovered **without modification**.

- **Original archive size:** 953,100 bytes
- **Original archive SHA-256:** `22d717c1903ab896318e1b2942fc9fdaa47d5f2d92cd0c30c30d83b73077419a` — verified against the already-recorded repository checksum.
- **Native report files:** `smoke.html`, `steady.html`, `exploratory.html` — all three present among 30 original archive entries.
- **Supporting records:** stage CSVs, timestamped histories, acceptance/resource verdicts, environment summary and bounded diagnostics.
- **Restricted copy:** preserved in the owner's private ChatGPT Library folder `Fraud Rule Engine/Restricted Evidence/LOC-VIS-01`, together with an independent JSON manifest recording original archive and individual member hashes. **Neither the raw ZIP nor its HTML is committed to this repository or published in a release.** Access is controlled by the owner.

**Evidence security rule:** The checksum verifies that the preserved ZIP matches the historical ZIP; it does **not** constitute a privacy review. Do not expose raw HTML, unreviewed error details or internal identifiers through GitHub, public previews or assessor downloads before approval.

## Parallel roadmap and dependency gates

| Priority | ID | Deliverable | Status and dependency |
| --- | --- | --- | --- |
| P0 | LOC-VIS-01 | Preserve original accepted artifact and verify provenance/hash | **PASS**; private, not public |
| P1 | PW-VIS-04C | Independent privacy review of exact Playwright HTML bytes (**Class B**) | **OPEN**, separate PR #145; not a prerequisite to drafting Class A curated evidence |
| P2 | PW-VIS-06/08 | Controlled, hash-bound native Playwright distribution and independent viewing (**Class B**) | **OPEN**, blocked on independent human review |
| P3 | LOC-VIS-02 | Capture authentic report views and preserve private gallery draft | **DRAFT PREPARED** in private Library; exact images require Class A developer review |
| P3 | LOC-VIS-03 | Class A developer review of exact six screenshots and gallery | **APPROVED for assessment evidence preparation** — owner sign-off 29 Nov 2026, SHA-256 `51c68fb628518dd360a38b303bee2da3f23cef4bf1e7c19b0ba0002fccfb3439`; not independently reviewed or published |
| P3 | LOC-VIS-04 | Assessor-facing page with genuine 640px previews and historical SHA/acceptance boundaries | **PAGE PREPARED** from approved source captures; private gallery assembly awaiting exact-file review and LOC-VIS-05 controlled distribution |
| P3 | LOC-VIS-05 | **Class A:** developer-reviewed curated package and access verification. **Class B:** independent approval for native/complete reports | **OPEN**; two different release gates |
| P4 | DOC-08 | Integrate reviewed **Class A** Playwright, Locust, BrowserStack and Grafana into root README, testing navigation, assessor quick start | **DEFERRED** until Class A exact outputs are screened, developer-reviewed and release-approved; native reports may remain restricted |
| P5 | DOC-08 verification | Link integrity, hashes, actual screenshots, claim accuracy, independent assessor viewing | **OPEN** |
| P6 | Documentation release | Owner approval and final reconciliation | **BLOCKED** |

**Parallelism:** LOC-VIS-02 screenshot layout and text drafting may continue while Playwright independent review is arranged. Release of curated material uses the Class A developer review gates; native-report publication remains blocked. The next repository integration pass remains **DOC-08**, not an additional application feature.

## LOC-VIS-03 approved exact-file checkpoint (not yet published)

The sole developer explicitly approved the **corrected, curated** LOC-VIS-03 candidate for assessment preparation on **29 November 2026**. Candidate ZIP `LOC-VIS-03-corrected-private-candidate.zip` SHA-256: `51c68fb628518dd360a38b303bee2da3f23cef4bf1e7c19b0ba0002fccfb3439`. The six PNGs and HTML gallery were independently rehashed **by the review automation** against their manifest; that is technical checking, **not a third-party review**. A separate owner-approved JSON record is preserved privately with the exact source candidate in `Fraud Rule Engine/Restricted Evidence/LOC-VIS-01` in the owner's ChatGPT Library. The original reports and all uncurated files remain private. Assessor delivery requires separate LOC-VIS-04 documentation preparation and LOC-VIS-05 release/access checks; no report download or publication authorization follows automatically from the developer sign-off. The original `smoke.html` request count (140) and CSV request count (137) discrepancy remains explicitly disclosed.

## Assessor-facing presentation contract (not yet published)

The future performance page will use **three distinct historical Locust HTML sources**, genuine screenshots of statistics, response-time and throughput charts, the exact measured stage CSVs, resource-verdict evidence and a clear PASS/FAIL table. Screenshots must be attributable to the recovered report and must not be synthetic or recreated without labelling. Review-only access must not require a new benchmark or fork.

Any assessor-facing **curated** ZIP must carry exact run ID, tested SHA, source report hash, screenshot/package hashes, documented developer review and distribution scope. A **native report** ZIP must separately satisfy the stricter Class B approval. A separate Locust-specific privacy validator is required; the Playwright native-report exporter is **not** a Locust HTML validation mechanism.

**The release and README must retain these distinctions:** historical accepted 10-user preflight versus current code, client-side Locust latency versus server-side Prometheus latency, functional ISO payment throughput versus preflight HTTP request rate, and benchmark results versus illustrative application screenshots.

## Parallel product workstream — Spec 18 dynamic rule creation (DFR)

**Tracked separately; not a LOC-VIS, PW-VIS or DOC-08 implementation task.** [Spec 18 (PR #144 branch)](https://github.com/smtandabuzo/fraud-rule-engine/blob/acbf7a6fa142f6861764dcbabcc93c2fd7f50db7/docs/specs/18-dynamic-fraud-rule-management.md) currently exists on [PR #144](https://github.com/smtandabuzo/fraud-rule-engine/pull/144), not yet merged to `main`. The spec and PR are the authoritative product-development tracking source. This roadmap links to them only so dynamic rule creation cannot disappear from the overall assessment backlog.

| Increment | Intended outcome | Current disposition |
| --- | --- | --- |
| DFR-00 / DFR-A | Impact review, baseline protection, immutable metadata registry of the **existing** mandatory controls | DFR-A implemented in PR #144; latest-head standard CI passed; PR open; DFR-00 residual impact checks open |
| DFR-B | Versioned effective policy and additive migration | NOT STARTED |
| DFR-C | Multiple stable rule instances with typed, bounded stateless amount template | NOT STARTED |
| DFR-D | Governed creation proposal API and BFF contracts | NOT STARTED |
| DFR-E | Metadata-driven React form to add a new rule | NOT STARTED |
| DFR-F | Independent approval, atomic activation, revision/cache consistency and audit | NOT STARTED |
| DFR-G | New rule changes a **fresh synthetic ISO** result without redeployment, while old evidence remains readable | NOT STARTED |
| DFR-H | Bounded observability and verified feature evidence | NOT STARTED |
| DFR-I | Regression, concurrency, resilience, browser and performance acceptance | NOT STARTED |

**Product acceptance remains open:** no user-facing rule creation or activation is claimed, and no DFR-B onward feature is authorized by the evidence-documentation work. Existing mandatory controls may not be removed or disabled. No arbitrary user-supplied executable rules. The key user-facing proof will be maker creates a proposed rule → independent checker approves → effective policy revision advances → fresh equivalent synthetic ISO transaction changes verdict without redeployment → historical evidence remains stable.

**Roadmap decision:** Continue PW-VIS native-report privacy gate and LOC-VIS curated evidence preparation independently. Treat **DFR product development** as a separately prioritized workstream after PR #144 verification/merge, subject to owner direction. DOC-08 may integrate already-approved current-capability evidence before Spec 18 is complete, **provided dynamic rule creation remains explicitly marked NOT IMPLEMENTED / DEFERRED**. A later Spec 18 evidence increment must be incorporated only after its own functional and security acceptance; do not fabricate screenshots or mix proposed and implemented features.

## LOC-VIS-04 and curated Playwright documentation preparation

- **LOC-VIS-04: assessor-facing report page prepared** at [locust-assessor-report.md](locust-assessor-report.md), grounded in the developer-approved LOC-VIS-03 six screenshot sources and actual Spec 15 benchmark statistics. A new private gallery layout is staged for review, **not published**. The assembled gallery is a new artifact and still requires exact-file owner review and LOC-VIS-05 access verification; the earlier LOC-VIS-03 approval applies only to its exact source ZIP.
- **PW-VIS Class A: curated evidence index prepared** at [playwright-curated-assessment-evidence.md](playwright-curated-assessment-evidence.md), with honest attribution to the genuine CI run. A separate private candidate includes three historical operator screenshots labelled **illustrations, not Playwright reporter screenshots**. The image selection and combined gallery are **PENDING developer sign-off**; no native report distribution.
- **Restricted private candidate:** `LOC-VIS-04_PW-VIS-curated-private-review-candidate.zip` preserved in the owner's ChatGPT Library restricted evidence folder. Its exact SHA-256 is `eb63683e67ece5047f11977be25b151d3d0e4d680cfd2ff3f7e589d3f5c10295`. Candidate package includes 6 Locust PNGs, 3 historical operator PNGs, separate offline galleries and a hash inventory. **This is not an assessor download URL** and its hash is not a release approval.
- **DOC-08** remains deferred until exact candidate package contents, captions, image privacy and link/access scope have received explicit assessment release approval. Do not claim native Playwright reports were retained by successful CI.

## Genuine Playwright versus historical application evidence separation

The successful [Real Playwright run #46269758560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46269758560) retained three **real Playwright browser captures** inside `confirmed-reversal-evidence` (GitHub artifact ID `15313788727`). The original CI archive and a three-image gallery are preserved privately. [Playwright genuine browser evidence](playwright-genuine-browser-evidence.md) maps each image to its actual test source: `PW-004/005-REAL` and `REV-UI`.

The three earlier developer/operator screenshots are retained as a **different category** in [Historical application evidence](application-operator-evidence.md), with a separate private gallery and provenance limitations. The Grafana dashboard from the same CI run is kept as a **third category: operational observability**. The prior combined private draft must not be used to attribute operator screenshots to Playwright.

Both newly separated curated galleries require their own **exact-file owner review and distribution checks**. The full native Playwright HTML reports remain restricted; this discovery does not close PW-VIS-04C or approve PR #145. DOC-08 integration may display only owner-approved material with accurate labels.

## DOC-08 staged integration checkpoint — distinct curated source approvals

On 29 November 2026 the owner explicitly approved two **distinct exact-byte source packages** after image/gallery/hash inspection:

| Evidence class | Private reviewed archive SHA-256 | Release disposition |
| --- | --- | --- |
| Genuine Playwright CI browser screenshots, 3 images from run #46269758560 | `747e7ec9c8a3fcfa981dedc56ba039689e6869db724865279bad1a3f5ddadbc0` | Approved **for assessment preparation**, recipient delivery still pending |
| Historical application/operator images, 3 images, not Playwright CI | `f104882fd395fe7c7a7f2a88a41412c075defdbb97688ddca3e466e6bccfad3b` | Separately approved **for assessment preparation**, recipient delivery still pending |

The owner approval record is preserved privately in `Fraud Rule Engine/Restricted Evidence/PW-VIS-Real-Browser/curated-evidence-approval-2026-11-29.json`. These archives remain restricted/private. The prior LOC-VIS-03 approval of a different original six-screenshot package remains independent and unchanged.

**DOC-08 stage 1 prepared:** root [README](../../README.md) and [testing navigation](README.md) now have **distinct sections** for genuine Playwright executed-browser captures, historical operator/application illustrations, recorded Locust benchmarking and BrowserStack catalogue evidence. They link to verified CI and source-specific inventories without adding non-existent or private image download URLs. Final image publishing, actual rendered preview links, artifact access tests and other final release gates remain **OPEN**. No native Playwright HTML is authorized.

## DOC-08 authentic preview and download release checkpoint — 29 November 2026

The draft README now includes the **actual nine image pixels**, each as a **640px clickable preview to the original-size PNG**, with real evidence captions. Two independent offline ZIP galleries have been committed to the documentation branch:
- [Genuine Playwright three-image gallery](evidence/playwright-real/Playwright_Authentic_Browser_Evidence.zip), ZIP SHA-256 `7591350049bbc3dcfcca57727e97cb702e5ef47bd8512fae8357a6e3f8b9597f`; original real browser execution run #46269758560.
- [Genuine Locust six-image gallery](evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip), ZIP SHA-256 `3086e55988250118535c9c5bdf8fb6d863639701ab7083ba9508744632166746`; original accepted benchmark run #45571686649.

Git binary blob SHA values for the nine PNGs match the independently computed source Git-blob hashes. Archive entries have been verified against original screenshot SHA-256 values. The gallery bundles include only approved source screenshot pixels, new offline `index.html` and a checksum `manifest.json`; no unreviewed native HTML, credential files or diagnostic originals.

**This closes the previously missing visual presentation and repository publication step in draft form. It does NOT complete an independent assessor download test, owner approval of future modified files, final PR merge or native Playwright report review.** The historical application screenshots remain documented separately and are not included in the genuine Playwright gallery.

## Final documentation release decision — 29 November 2026

The project owner instructed closure of the remaining distribution gate and progression to the final documentation release. The [recorded release decision](assessor-evidence-release-decision-2026-11-29.md) **authorizes the documentation release with an explicit recipient-verification exception**. Nine real Playwright/Locust source screenshots, two image-only offline gallery ZIPs, hash/README links and documentation CI passed their available technical checks. The private repository's **independent assessor-account download, digest and offline viewing were NOT performed**; this was **accepted as a release risk**, **not marked PASS**. Separate recipient verification remains a follow-up when the assessor has access. Native HTML reports remain restricted. The merge result must be separately recorded and does not imply new functional testing.

## Scope protection

- No changes to fraud engine, policy, payment/ISO, authentication, PostgreSQL, or operational services.
- No new Locust workload, benchmark rerun, relaxed acceptance threshold or unsupported capacity claim.
- No merges or changes to PR #145 (Playwright) or PR #144 (dynamic rules) from LOC-VIS work.
- Root README remains unchanged until DOC-08 release gates are satisfied.
