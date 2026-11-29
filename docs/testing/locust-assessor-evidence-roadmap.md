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
| P3 | LOC-VIS-04 | Assessor-facing page with genuine 640px previews and historical SHA/acceptance boundaries | **OPEN**; prepare from approved exact sources only |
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

## Scope protection

- No changes to fraud engine, policy, payment/ISO, authentication, PostgreSQL, or operational services.
- No new Locust workload, benchmark rerun, relaxed acceptance threshold or unsupported capacity claim.
- No merges or changes to PR #145 (Playwright) or PR #144 (dynamic rules) from LOC-VIS work.
- Root README remains unchanged until DOC-08 release gates are satisfied.
