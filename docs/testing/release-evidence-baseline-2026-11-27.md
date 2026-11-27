# Documentation Roundup C — Release evidence baseline

**27 November 2026.** Source branch `docs/roundup-c-operational-acceptance`; last fully CI-verified source head `e078f460fa1ac4f6bcde8734cdcb15f4ceac9719`, compared with `main` at `4081ba164c7d1a796e6987f8eb92c707415f030d`. This document records evidence and **does not authorize a merge or production release**. Later documentation commits require CI re-evaluation.

## 1. CI decision

| Gate | Evidence | Disposition at `e078f460fa1ac4f6bcde8734cdcb15f4ceac9719` |
| --- | --- | --- |
| Main CI including backend build/coverage, frontend tests/build and SVG XML validation | [run #45983424140](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45983424140) | **PASS** |
| Isolated Playwright browser contract | [run #45983424034](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45983424034) | **PASS** |
| Real Keycloak / BFF / ISO ATM / maker–checker | [run #45983423816](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45983423816) | **PASS** including post-governance UI |
| Confirmed synthetic reversal and authenticated React | [run #45983423816](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45983423816) | **PASS**: backend correlation, controlled replay and real React verification |
| Latest synthetic reversal screenshot artifact | [#15191575567](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45983423816/artifacts/15191575567) | Upload verified; SHA-256 `65a6ea15c9413169ffd0065307d4eb255f6af6747301d5830486b087e2ffd478`. This artifact has **not** been separately opened in this review; the earlier [artifact #15187446931](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931) was inspected |

**CI gate: PASS for the stated head.** An earlier attempt at head `3a431261` failed the final maker–checker UI check with HTTP `502` after a BFF upstream timeout; retain it as historical diagnostic evidence, not current-head CI status. The accepted workflow completed without changing BFF timeout, circuit breaker or test assertions.

**Revision caveat:** The documentation-only commit that updates this evidence record itself requires normal final-check verification. Do not represent the above run IDs as having tested a future commit SHA.

## 2. Internal link and heading audit

A scoped read-only audit of the **16 active overview, architecture, deployment and testing Markdown files** checked **334 relative references** against the repository tree and target headings. No missing path or unresolved heading anchor was found in that scope. Directory navigation links and same-file fragment links were normalized correctly. This excludes historical release notes, archived reports and a full external URL availability audit. External links, changing remote documentation and BrowserStack private URLs are not certified. See [technology coverage](technology-coverage.md) for the source map.

## 3. Visual evidence and diagrams

Mermaid source was enumerated: **14 fenced diagrams** distributed across the root README (1), engineering evidence (1), OA-01B (3), operational runbook (1), recovery walkthrough (6), system walkthrough (1) and proposed AWS reference (1). The five original Spec 09 recovery diagrams were already shown in **seven authentic, operator-provided GitHub-preview screenshots dated 26 November**; they rendered in the operator browser. This supports those historical diagrams only, not every newly added or modified Mermaid chart.

The four SVG architecture illustrations passed **structural XML/root/viewBox and README target-link checks**, including the latest-head [CI run #45983424140](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45983424140). A source review confirms current/proposed boundaries are explicitly labelled and the synthetic ISO flow is kept separate from Kafka outbox delivery. Structural checks and source review are **not** an independent rendered typography/icon audit. Outstanding: inspect all newer Mermaid blocks and the four SVGs in GitHub at the release SHA, confirm readability, arrows and technology icon correctness, and record verified reviewer and date. **Preserve the embedded diagrams and their explanatory links.** No regenerated images should replace authentic application screenshots.

## 4. BrowserStack evidence distribution

The retained [authentic screenshot manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) identifies **two** owner-provided historical PNGs and a three-page evidence PDF:

- E-01: real historical Safari PW-003 **2/2 PASS** screenshot, **not** the final four-platform matrix.
- E-02: real historical GitHub workflow dispatch failure screenshot, **not** passing browser evidence.
- PDF `Spec16_BrowserStack_Screenshot_Evidence.pdf` (three pages) is present in the user's files and was examined, but is **not a public GitHub asset or confirmed recipient-delivered attachment**. ZIP delivery and its manifest checksum remain a separate packaging gate.

The existing PDF was rechecked: **three pages**, original PDF SHA-256 `58c0e2bc9916bb27b43abf2a5aaafe480ad9694bd1379584cf62932a11ab13d7` as recorded in the historical manifest. A new distribution ZIP (`Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip`, SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`) was assembled from that **unchanged PDF** plus README and SHA256SUMS; archive integrity was checked. The ZIP is available in the working artifact session for owner delivery, **not attached to GitHub** or proven accessible to external recipients. Its checksum must not be confused with the historical owner-created ZIP checksum.

The final [24/24 acceptance](../specs/16-browserstack-compatibility-acceptance.md) is independently established by [GitHub Actions #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573), aggregating one 18-case execution and six isolated iOS executions. The screenshots do **not** depict all 24 cases. Export-derived case catalogue diagrams are not live BrowserStack interface captures.

**Distribution publication PASS; independent recipient-access verification OPEN:** the owner published [evidence-only prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) and attached [ZIP asset #800221250](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-spec16-2026-11-27/Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip). GitHub confirms state `uploaded`, exact name, and SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`, matching the previously verified local archive. The PDF's three pages were viewed locally without a BrowserStack login. A reviewer who is not the owner must still download the release asset, verify `sha256sum` and `SHA256SUMS`, and open the PDF; private repository access may be needed. Do not mark external-recipient verification PASS until the observation is recorded. Avoid exposing account metadata in redistributed screenshots without owner review.

The separate confirmed-reversal [authentic artifact #15187446931](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931) **is already available from GitHub Actions** and its backend and React evidence was inspected.

## 5. Clean-checkout and operator reproduction

A static walkthrough of the current [README getting started](../../README.md#getting-started) confirms that the documented **fresh** credential preparation must occur before first fraud-service database initialization for the full ATM-to-React journey, while the core-only route can start directly after bootstrap. The README explicitly separates those modes, validates core and UI health, provisions independent payment history credentials, and warns against regenerating keys on retained data. Command-path/source inspection is **not** evidence that those commands ran successfully on an independent laptop.

The [hosted Real Playwright workflow](../../.github/workflows/playwright-real-integration.yml) enforces a fresh Docker context, absence of existing `.env`, `.local/atm-secrets.env`, containers and volumes before provisioning, builds Java and React, starts actual Keycloak/BFF/gateway/fraud/payment-history services, and tears down its owned disposable environment. These automated preparations passed in the recorded isolated runs. This **is not equivalent** to an independent developer/laptop clean checkout or verification of all README commands.

A future clean checkout must follow [README](../../README.md#getting-started), [deployment guidance](../DEPLOYMENT.md) and [runbook](operational-runbook.md) with fresh credentials and disposable data only. Record commit SHA, prerequisites, actual command results, service health, RRN, redacted React observations and cleanup. Never reset or migrate retained developer volumes to demonstrate reproducibility. Ordinary `run-dispense-recovery` stages reversal **PENDING**, whereas the [hosted confirmed-reversal path](spec09-synthetic-reversal-recovery-walkthrough.md#hosted-reproducible-demonstration) executes authenticated authority confirmation and React `CONFIRMED`.

**Independent clean-checkout verification: OPEN.**

## 6. Signoff boundary

Functional scope is frozen. `TC-09-014` and payment observability packages OA-02 through OA-06 remain deferred, not accepted by this documentation baseline. AWS architecture is proposed, not deployed. Human review, accurate visual checks, independent recipient download of the now-published BrowserStack binary, independent clean checkout, and explicit owner release approval remain required before merging. This record must be updated with the final CI status and **actual merge baseline** if a new commit is pushed.

## 7. Published BrowserStack asset (27 November)

[Release](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) · [ZIP download](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-spec16-2026-11-27/Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip) · GitHub asset ID `800221250` · SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`. Publication verified from the release API and an owner-provided screenshot showing a separate uploaded ZIP under **Assets (3)**, not merely the two GitHub-generated source archives. No BrowserStack credentials are required to read the PDF itself. The independent recipient download test is outstanding and does not require rerunning the 24/24 browser matrix.


## 8. PR #130 final-head verification and post-merge baseline (27 November 2026)

**PR #130 is merged into `main`.** The prior pre-merge baseline in sections 1–6 is preserved as historical revision-scoped evidence, **not** the current merge disposition.

| Verification | Recorded outcome |
| --- | --- |
| PR source head | `dd4276197b3e718fe520b4ddfc51c358a82380f8` |
| PR merge commit | `7b46e54a171ed8ce7498cab19b517d565a0a32c4` |
| Main CI, [run #45991101384](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101384) | **PASS**: frontend build/tests, backend build/test/coverage, SVG/README link structural verification |
| Isolated Playwright browser contract, [run #45991101382](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101382) | **PASS** |
| Real Keycloak/BFF/ISO ATM/maker–checker Playwright, [run #45991101372](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101372) | **PASS** |
| Conditional jobs in main CI | Python verifier, harness, credentials and Terraform jobs **SKIPPED** by workflow selection; not independent PASS claims |
| [PR #130](https://github.com/smtandabuzo/fraud-rule-engine/pull/130) | **MERGED** into `main` on 27 November 2026, 11:40:30 UTC |

**Independent BrowserStack release-recipient verification stays DEFERRED/OPEN** under [issue #131](https://github.com/smtandabuzo/fraud-rule-engine/issues/131). Published ZIP integrity and owner's local checksum do not prove recipient access; require independently recorded download, checksum and readable PDF before closure. This review is not a prerequisite to the already-completed PR #130 merge, and must not be described as passed.

**Post-merge documentation-release gates remain OPEN:** complete external/anchor validation beyond the earlier scoped audit; human rendered review of all newer Mermaid and four SVG visuals; independent fresh checkout and README journey; and explicit owner release signoff. No application development, AWS deployment, real issuer or financial settlement work is authorized by this addendum. Do not conflate the merged source baseline with final assessor release approval.
