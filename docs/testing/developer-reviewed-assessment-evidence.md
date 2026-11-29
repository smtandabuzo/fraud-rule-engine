# Developer-reviewed assessment evidence — sole-developer publication policy

**Purpose:** Permit an assessor to inspect authentic, curated evidence of this portfolio project without misrepresenting a sole developer's own review as an independent security assessment. This is an **assessment-specific, limited disclosure policy**, not a replacement for native report privacy controls or the general software release process.

## Two distinct output classes

| Class | Examples | Review authority | Permitted publication route |
| --- | --- | --- | --- |
| **A — Curated assessment material** | Selected authentic Playwright/Locust screenshots, a verified summary table, source CI run references and links to already-approved existing evidence | Developer after automated privacy screening, manual pixel-by-pixel and text review, exact-file hashing and signed/dated declaration | **Eligible** for assessor-facing docs only after every Class A gate below passes. Label **Developer-reviewed assessment evidence — not independently privacy-reviewed**. |
| **B — Sensitive native/complete reports** | Native Playwright HTML with embedded JSON, traces, stdout/stderr, screenshots captured by reporter, full report ZIP; original uncurated Locust HTML/diagnostic archive | Existing restricted process: automated inspection, byte-specific review, and independent approval when required by the stream's documented gate | **Not** released through Class A. PR #145's PW-VIS-04C independent review and PW-VIS-06/08 controlled export gates remain **OPEN**. Unreviewed original Locust reports stay private. |

A Class A document **must not embed an unreviewed native HTML report** or contain a link to private review assets. A green test run or passing automated scanner is *necessary evidence*, not authorization to publish raw reports. The original CI run alone does not prove the exact screenshot pixels were independently reviewed.

## Class A — developer assessment-release gates (must all PASS)

1. **Source identity:** Record tool, original execution ID/url, actual tested commit, environment, test scope and original source report. Reported measurements must agree with retained original CSV/CI evidence. A later branch or regenerated screenshot must not silently inherit historical provenance.
2. **Exact preview provenance:** Capture or crop from a verified original report or genuine UI, without replacing statistical values, chart axes or test status. Preserve original aspect ratio and readability. Identify any crop and keep source references private. Keep synthetic diagrams clearly distinct from authentic captures.
3. **Automated privacy screening:** Inspect the exact **candidate output files** for credential markers, tokens, private identifiers, customer/card/account details, unapproved internal URLs, metadata and unexpected embedded content. A tool-specific scanner is needed for images and packaged documents; **the Playwright native HTML export gate cannot certify an image or Locust HTML**. A scanner miss does not constitute a privacy PASS by itself.
4. **Manual review by the developer:** Examine **every pixel and caption** in the actual final image, and every text field, hyperlink, embedded object, archive entry and metadata value that will be distributed. Confirm the artifact contains only intended synthetic/portfolio information. Reject or safely redact any uncertain sensitive detail; record an unresolved finding as **BLOCKED**, not PASS.
5. **Integrity and attribution:** Hash each final file with SHA-256 and record sizes, review date, reviewer identity **(developer)**, tested commit, original run, reviewer decision, changed/cropped regions and any limitations. A change to any bytes after review invalidates the approval and requires a new review.
6. **Controlled publication and recipient check:** Publish only the reviewed bytes, after owner approval, through an explicitly chosen assessor-accessible route. Confirm links and file hashes as an independently signed-in recipient where possible. Document any inability to verify recipient access; do not mark an outstanding check PASS.
7. **Honest disclosure:** Every index or package says **Developer-reviewed for technical assessment; automated checks applied; no independent third-party privacy/security review claimed.** Never label it externally certified or independently reviewed.

If an assessment organiser imposes an independent audit or stricter confidentiality requirements, those override this portfolio evidence policy.

## Source-specific minimum checks

**Playwright curated captures:** show real sign-in/result journeys and authenticated pages only where visible session IDs, tokens, personal details, console errors, URLs and source fragments are screened. Native `integration`, `reversal`, `maker-checker-pre`, `maker-checker-post` HTML reports remain under the **separate PR #145** restricted gate. The successful historical hosted execution is [run 46269758560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46269758560) at `feef25b18d2d8048bfaf25ad6bcfd5d4da4cfcdd`; its native report bytes were not retained. **Do not claim that a new curated screenshot came from this destroyed runner.**

**Locust curated captures:** sourced from the recovered originals of [accepted Spec 15 run 45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649), checkout `33727d2d63b3ac1e87e48634f20d6990a74f876c`, ZIP SHA-256 `22d717c1903ab896318e1b2942fc9fdaa47d5f2d92cd0c30c30d83b73077419a`. Show the accepted **10-user synthetic HTTP preflight** separately from 5-user warmup and 20-user exploratory diagnostics. Measurements are HTTP assessment requests/s, **not** end-to-end ISO ATM TPS or production capacity. Original HTML/diagnostic ZIP remains restricted.

**BrowserStack curated captures:** test-case catalogue screenshots are evidence of existing cases, not proof of execution. Independent access/verification limitations must remain visible; do not re-label as Playwright execution proof.

## Review register template (one record per package)

| Required field | Value / status |
| --- | --- |
| Evidence class | A — curated assessment / B — restricted native |
| Package ID and intended recipients | **PENDING** until identified |
| Source workflow and actual tested SHA | **PENDING** until verified |
| Exact file inventory + per-file SHA-256 | **PENDING** until final bytes are frozen |
| Automated privacy inspection method and outcome | **PENDING** |
| Developer's full visual/content inspection outcome | **PENDING** |
| Redactions, exclusions or unresolved findings | **PENDING** |
| Developer identity, review date and declaration | **PENDING** |
| Owner release decision | **PENDING** |
| Assessor recipient access and digest verification | **PENDING** |

**Default disposition is BLOCKED**, until every required gate is evidenced. A fully filled register is a review *record*, not independent verification.

## Relationship to the documentation roadmap

- **PW-VIS Class A:** prepare genuine curated preview images and a verification index without requiring publication of native Playwright HTML. Class B PW-VIS-04C/06/08 stays OPEN.
- **LOC-VIS Class A:** preview gallery is **private draft**, not yet developer-reviewed release material; LOC-VIS-03 records developer privacy/content review, LOC-VIS-04 prepares the documented assessor page and LOC-VIS-05 verifies controlled distribution. The original native source archive stays private.
- **DOC-08:** after Class A approvals, integrate **Playwright → Locust → BrowserStack** and Grafana/Jaeger operational evidence with tested, accessible links. No placeholder or unreviewed screenshot in README.
- **Scope protection:** no application code, Locust benchmark reruns, new test workloads, performance thresholds, credential-handling behaviour or production features are authorized by this policy.
