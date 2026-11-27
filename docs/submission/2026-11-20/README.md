# 20 November 2026 — Software Engineer III submission evidence

> **Roundup D assessor entry (27 November 2026):** Follow the [illustrated system walkthrough](../../testing/system-walkthrough.md), [current engineering acceptance](../../testing/current-acceptance.md), [operational runbook](../../testing/operational-runbook.md), and [root startup journeys](../../../README.md#getting-started). The final merged [PR #130 CI record](../../testing/release-evidence-baseline-2026-11-27.md#8-pr-130-final-head-verification-and-post-merge-baseline-27-november-2026) supersedes earlier snapshot conclusions. The accepted [Spec 15 benchmark](../../testing/spec15-performance-disposition-2026-11-25.md) has **110 ms p95**, rather than the historical **1,200 ms p95 failure** discussed below. Confirmed synthetic reversal to React is documented in the [Spec 09 walkthrough](../../testing/spec09-synthetic-reversal-recovery-walkthrough.md). Independent recipient access and release signoff remain open.

> **Current disposition (25 November 2026):** See [current acceptance matrix](11-current-acceptance-matrix.md), which supersedes older OPEN/RED statements for verified maker–checker, signed actor rejection, fresh ISO policy application, frontend audit, Spec 15 and Spec 16. The dated evidence below is retained for provenance; it is not the current release decision.


**Assessment:** Project 2 — Fraud Rule Engine Service, Capitec Software Engineer: Back-End III (Cash Devices). **Candidate implementation:** [repository root README](../../../README.md). The **ATM Fraud Detection Extension is integrated with this selected product**, but the categorized assessment/persistence/retrieval requirements remain the primary acceptance criteria.

**Current integration (22 November 2026 SAST):** PRs #31 (live payment history), #33 (persisted ATM evidence), #34 (rule-outcome explanations) and #35 (reconciled walkthrough) were merged into `main` at `769c89a3ccdc7a973cbfb3e7e3dfbb867df3c78d`. The original required Project 2 fraud engine remains the principal assessment deliverable. [Frontend CI #45012257077](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45012257077) passed **50/50** tests, build and audit at its tested code commit; [post-merge frontend CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45013078955) succeeded. [Payment Compose smoke](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45013048970) succeeded at PR #33 merge SHA for approved/replayed/blocked/unavailable scenarios. These selective checks do **not** constitute a full end-to-end run at the final HEAD.\n\n**Assessor-facing positioning:** [Role alignment, controlled demo and architecture defence](08-role-alignment-demo-and-architecture-defense.md). [Historical local operator evidence](06-atm-fraud-evaluation-traceability-acceptance.md) records approved, blocked, historical-unavailable and scoped cross-payment cases; fresh terminal → DB → authenticated React validation against final `main` remains outstanding. Do not claim production switch/device certification or hide remaining security/recovery limitations.

### 23 November 2026 - fresh operator payment-history acceptance

**New evidence:** [09 - approved and blocked ATM payment-history acceptance](09-operator-acceptance-2026-11-23-atm-history.md) records two fresh real synthetic ATM transactions with terminal ISO response codes `00` and `05`, uniquely matched payment RRNs/UUIDs, React `PERSISTED` fraud evidence with separate correlation IDs, exact evaluated ATM-V1 rule results and colour-coded status panels. Includes exact screenshot filenames and uploaded-capture SHA-256 fingerprints. This now includes **operator-verified read-only PostgreSQL JOIN and fraud-service same-correlation log evidence for both fresh RRNs (23 Nov)** in section C of report 09; payment UUIDs, correlation UUIDs, policy and verdicts match terminal and React observations. Source checkout SHA and original-workstation capture checksum remain separate provenance items. Earlier 19 Nov acceptance did include DB/log proof for different RRNs. PR #38's frontend auto-navigation/colour changes merged at `5430ab7`, post-merge frontend CI #45151328521 SUCCESS. The actual operator checkout SHA has not yet been supplied.

### Screenshot PDF evidence — binary upload pending

The complete **9-page** screenshot-backed assessor report is prepared as
`ATM_Fraud_Evaluation_Traceability_Acceptance_19Nov2026.pdf` (1,399,061 bytes; SHA-256 `bcf173c8402a803721b769d948da46685e2c055849845af1eb6c3ed7dbd873a9`).
**Do not claim the PDF is committed to GitHub yet.** The GitHub-connected text update capability cannot transfer the local binary. The intended repository path is
`docs/submission/2026-11-20/ATM_Fraud_Evaluation_Traceability_Acceptance_19Nov2026.pdf`.
The full version-controlled [Markdown acceptance report](06-atm-fraud-evaluation-traceability-acceptance.md) and the operator-supplied fraud-service correlation log are already committed. Once the PDF is uploaded to PR #33, replace this paragraph with a working relative PDF link and confirm the SHA-256 after checkout.

## New assessor entry point — performance without access or fork (24 November 2026)

Use the [Assessor Quick Start — Functional ATM + Spec 15 Performance](10-assessor-atm-locust-quickstart.md). The assessor may choose **existing historical performance evidence with version-controlled original Locust CSVs** ([run results, source SHA, hashes and explicit failures](10-spec15-recorded-performance-evidence.md)), a fresh authorized GitHub Actions `Run workflow` on `main`, or an independent workflow run in an assessor-controlled fork. The **review-only historical option needs no local setup, fork, credentials or GitHub write permission**. The benchmark measures ATM fraud-preflight HTTP requests, **not** ISO 8583 payment TPS. The strongest historical 10-user result had **0% HTTP failures but p95=1,200ms and failed the unchanged <=750ms requirement**. Do not imply the 20-user exploratory test passed or that a historical run certified current `main`.

## Recommended assessor reading path (10–15 minutes)

1. [Role fit, live demo and architecture defence](08-role-alignment-demo-and-architecture-defense.md): why this project matters for the Cash Devices role and how to present it.\n2. [Requirements-to-code traceability](01-requirements-traceability.md): what Project 2 requires and how the ATM extension fits.
3. [Verification and test execution](02-test-execution-summary.md): CI and local/operator results, with revisions and explicit failures.
4. [ATM UI / maker–checker evidence](03-atm-ui-maker-checker-evidence.md): real browser screenshots captured 18 November, current policy display, prior 12 November two-user approval evidence and **unverified** signed-identity delta.
5. [Security and known limitations](04-security-and-known-limitations.md): development-only Compose, high-severity audit finding, actor-identity boundary, ISO limitations and follow-up work.
6. [Assessor demonstration](05-assessor-demonstration.md): shortest safe setup, synthetic core fraud REST smoke, and controlled read-only ATM UI walkthrough.

## One product, two clearly bounded fraud paths

**Core:** categorized (MCC) transaction → Spring Boot rule evaluation/weighted score → PostgreSQL evaluation + outbox → authenticated GET by ID / filtered GET. [Assessment readiness](../../SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md).

**ATM extension:** restricted synthetic ISO 8583 `0200` → trusted ATM terminal/account context → SYSTEM-authenticated `/api/v2/atm/assessments` → amount/time/country mandatory `ATM-V1` any-trigger-blocks policy → separate simulated issuer/payment persistence → synthetic ISO `0210`. No production Postilion/NCR SDK, actual funds, hardware dispensing or settled reversal. [ATM assessor guide](../../ATM-FRAUD-DETECTION-ASSESSOR-GUIDE.md).

## Authentic Spec 16 screenshots - separate assessor attachment

The original BrowserStack PW-003 2/2 PASS screenshot and historical GitHub workflow-dispatch failure screenshot have been assembled into a **three-page PDF and ZIP** for direct assessor distribution. See the [authentic screenshot and checksum manifest](12-browserstack-authentic-screenshot-manifest.md). The binary PDF/PNG/ZIP files are **not in this Git repository**; include the supplied attachment in the assessor's submission package. The final Spec 16 outcome remains the distinct [24/24 composite GitHub Actions acceptance](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573).

## Release discipline

- **Selected submission ref: PENDING.** PR #29 aggregates work originally in PRs #19/#26/#28; those branches are not separately submitted. Record the **merged SHA** and optional tag `assessment-2026-11-20` only after review and explicit release acceptance.
- **Security audit status: RED.** Frontend functional tests/build have passed prior revisions; inherited `picomatch` full `npm audit` has five HIGH findings ([issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11)). Do not describe this as a security-approved or production-ready build.
- **No destructive evidence collection.** Evidence uses historical operator/CI results and synthetic fixtures. Do not erase persistent data or rotate existing `.env` keys for a demonstration.
- **Screenshot provenance:** original captures and checksum manifest are in a separate operator-held artifact, not committed to the public repository. The capture manifest and its scope are described in document 03.
