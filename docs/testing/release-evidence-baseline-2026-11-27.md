# Documentation Roundup C — Release evidence baseline

**27 November 2026.** Source branch `docs/roundup-c-operational-acceptance`; reviewed source head `3a4312617c7f5f94fb12d9513ba90b5c65e87a6e`, compared with `main` at `4081ba164c7d1a796e6987f8eb92c707415f030d`. This document records evidence and **does not authorize a merge or production release**. Later documentation commits require CI re-evaluation.

## 1. CI decision

| Gate | Evidence | Disposition |
| --- | --- | --- |
| Main CI | [run #45977970272](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45977970272) | PASS at reviewed head |
| Isolated Playwright | [run #45977970005](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45977970005) | PASS at reviewed head |
| Real Keycloak / BFF / ATM / maker–checker | [run #45977970028](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45977970028) | First attempt FAIL: MC-POST `/bff/rule-configs` yielded BFF HTTP 502 after upstream request timeout; **failed-jobs rerun requested**, outcome must be checked before clearance |
| Reversal and real React acceptance | [run #45975479332](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332) | PASS at earlier PR head `a6d2da241b2a0545bcc2b5bd5f5efc486d8036c7`; three authentic screenshots and backend evidence inspected |

The failing later maker–checker check did **not** invalidate the earlier recorded reversal PASS. It **does** block claiming a green end-to-end run at the latest reviewed head. Do not alter BFF timeout/circuit-breaker limits, weaken expected HTTP 200 assertions or skip the test to obtain green CI. Compare rerun outcome, dependency latencies and sanitized gateway/BFF logs if repeatable.

## 2. Internal link and heading audit

A scoped read-only audit of the **16 active overview, architecture, deployment and testing Markdown files** checked **334 relative references** against the repository tree and target headings. No missing path or unresolved heading anchor was found in that scope. Directory navigation links and same-file fragment links were normalized correctly. This excludes historical release notes, archived reports and a full external URL availability audit. External links, changing remote documentation and BrowserStack private URLs are not certified. See [technology coverage](technology-coverage.md) for the source map.

## 3. Visual evidence and diagrams

Mermaid source was enumerated: **14 fenced diagrams** distributed across the root README (1), engineering evidence (1), OA-01B (3), operational runbook (1), recovery walkthrough (6), system walkthrough (1) and proposed AWS reference (1). The five original Spec 09 recovery diagrams were already shown in **seven authentic, operator-provided GitHub-preview screenshots dated 26 November**; they rendered in the operator browser. This supports those historical diagrams only, not every newly added or modified Mermaid chart.

The four SVG architecture illustrations passed an earlier **structural XML/root/viewBox and README target-link check**, not an independent rendered typography/icon audit on this latest branch. Outstanding: inspect all newer Mermaid blocks and the four SVGs in GitHub at the release SHA, confirm readability, arrows and technology icon correctness, and record verified reviewer and date. **Preserve the embedded diagrams and their explanatory links.** No regenerated images should replace authentic application screenshots.

## 4. BrowserStack evidence distribution

The retained [authentic screenshot manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) identifies **two** owner-provided historical PNGs and a three-page evidence PDF:

- E-01: real historical Safari PW-003 **2/2 PASS** screenshot, **not** the final four-platform matrix.
- E-02: real historical GitHub workflow dispatch failure screenshot, **not** passing browser evidence.
- PDF `Spec16_BrowserStack_Screenshot_Evidence.pdf` (three pages) is present in the user's files and was examined, but is **not a public GitHub asset or confirmed recipient-delivered attachment**. ZIP delivery and its manifest checksum remain a separate packaging gate.

The final [24/24 acceptance](../specs/16-browserstack-compatibility-acceptance.md) is independently established by [GitHub Actions #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573), aggregating one 18-case execution and six isolated iOS executions. The screenshots do **not** depict all 24 cases. Export-derived case catalogue diagrams are not live BrowserStack interface captures.

**Distribution acceptance remains OPEN:** attach the actual PDF or ZIP to an accessible release/evidence package with checksum and recipient-access verification; do not put a file name or private BrowserStack URL in place of the binary. Avoid publishing screenshots that expose account UI metadata without owner review.

The separate confirmed-reversal [authentic artifact #15187446931](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931) **is already available from GitHub Actions** and its backend and React evidence was inspected.

## 5. Clean-checkout and operator reproduction

The [hosted Real Playwright workflow](../../.github/workflows/playwright-real-integration.yml) enforces a fresh Docker context, absence of existing `.env`, `.local/atm-secrets.env`, containers and volumes before provisioning, builds Java and React, starts actual Keycloak/BFF/gateway/fraud/payment-history services, and tears down its owned disposable environment. These automated preparations passed in the recorded isolated runs. This **is not equivalent** to an independent developer/laptop clean checkout or verification of all README commands.

A future clean checkout must follow [README](../../README.md#getting-started), [deployment guidance](../DEPLOYMENT.md) and [runbook](operational-runbook.md) with fresh credentials and disposable data only. Record commit SHA, prerequisites, actual command results, service health, RRN, redacted React observations and cleanup. Never reset or migrate retained developer volumes to demonstrate reproducibility. Ordinary `run-dispense-recovery` stages reversal **PENDING**, whereas the [hosted confirmed-reversal path](spec09-synthetic-reversal-recovery-walkthrough.md#hosted-reproducible-demonstration) executes authenticated authority confirmation and React `CONFIRMED`.

**Independent clean-checkout verification: OPEN.**

## 6. Signoff boundary

Functional scope is frozen. `TC-09-014` and payment observability packages OA-02 through OA-06 remain deferred, not accepted by this documentation baseline. AWS architecture is proposed, not deployed. Human review, accurate visual checks, binary BrowserStack distribution and explicit owner release approval are required before merging. This record must be updated with the final CI status and **actual merge baseline** if a new commit is pushed.
