# 20 November 2026 — Software Engineer III submission evidence

**Assessment:** Project 2 — Fraud Rule Engine Service, Capitec Software Engineer: Back-End III (Cash Devices). **Candidate implementation:** [repository root README](../../../README.md). The **ATM Fraud Detection Extension is integrated with this selected product**, but the categorized assessment/persistence/retrieval requirements remain the primary acceptance criteria.

**Status as of 18 November 2026 (SAST):** Evidence pack prepared on integration [PR #29](https://github.com/smtandabuzo/fraud-rule-engine/pull/29), **NOT a final merged or approved release**. Confirm the final `main` commit and update this status **only after** exact-head CI, review and owner acceptance. Do not cite documentation-only commits as proof of tests on the final code revision.

**19 November verified ATM trace:** [TC-ATM-UI-EVAL-001 — local fraud-service log + PostgreSQL + React acceptance](06-atm-fraud-evaluation-traceability-acceptance.md). One approved synthetic scenario **PASSED** with an exact matching assessment correlation UUID and rule outcomes. Other scenarios and the final merged submission remain separately gated.

### Screenshot PDF evidence — binary upload pending

The complete **9-page** screenshot-backed assessor report is prepared as
`ATM_Fraud_Evaluation_Traceability_Acceptance_19Nov2026.pdf` (1,399,061 bytes; SHA-256 `bcf173c8402a803721b769d948da46685e2c055849845af1eb6c3ed7dbd873a9`).
**Do not claim the PDF is committed to GitHub yet.** The GitHub-connected text update capability cannot transfer the local binary. The intended repository path is
`docs/submission/2026-11-20/ATM_Fraud_Evaluation_Traceability_Acceptance_19Nov2026.pdf`.
The full version-controlled [Markdown acceptance report](06-atm-fraud-evaluation-traceability-acceptance.md) and the operator-supplied fraud-service correlation log are already committed. Once the PDF is uploaded to PR #33, replace this paragraph with a working relative PDF link and confirm the SHA-256 after checkout.

## Recommended assessor reading path (10–15 minutes)

1. [Requirements-to-code traceability](01-requirements-traceability.md): what Project 2 requires and how the ATM extension fits.
2. [Verification and test execution](02-test-execution-summary.md): CI and local/operator results, with revisions and explicit failures.
3. [ATM UI / maker–checker evidence](03-atm-ui-maker-checker-evidence.md): real browser screenshots captured 18 November, current policy display, prior 12 November two-user approval evidence and **unverified** signed-identity delta.
4. [Security and known limitations](04-security-and-known-limitations.md): development-only Compose, high-severity audit finding, actor-identity boundary, ISO limitations and follow-up work.
5. [Assessor demonstration](05-assessor-demonstration.md): shortest safe setup, synthetic core fraud REST smoke, and controlled read-only ATM UI walkthrough.

## One product, two clearly bounded fraud paths

**Core:** categorized (MCC) transaction → Spring Boot rule evaluation/weighted score → PostgreSQL evaluation + outbox → authenticated GET by ID / filtered GET. [Assessment readiness](../../SOFTWARE-ENGINEER-III-SUBMISSION-READINESS.md).

**ATM extension:** restricted synthetic ISO 8583 `0200` → trusted ATM terminal/account context → SYSTEM-authenticated `/api/v2/atm/assessments` → amount/time/country mandatory `ATM-V1` any-trigger-blocks policy → separate simulated issuer/payment persistence → synthetic ISO `0210`. No production Postilion/NCR SDK, actual funds, hardware dispensing or settled reversal. [ATM assessor guide](../../ATM-FRAUD-DETECTION-ASSESSOR-GUIDE.md).

## Release discipline

- **Selected submission ref: PENDING.** PR #29 aggregates work originally in PRs #19/#26/#28; those branches are not separately submitted. Record the **merged SHA** and optional tag `assessment-2026-11-20` only after review and explicit release acceptance.
- **Security audit status: RED.** Frontend functional tests/build have passed prior revisions; inherited `picomatch` full `npm audit` has five HIGH findings ([issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11)). Do not describe this as a security-approved or production-ready build.
- **No destructive evidence collection.** Evidence uses historical operator/CI results and synthetic fixtures. Do not erase persistent data or rotate existing `.env` keys for a demonstration.
- **Screenshot provenance:** original captures and checksum manifest are in a separate operator-held artifact, not committed to the public repository. The capture manifest and its scope are described in document 03.
