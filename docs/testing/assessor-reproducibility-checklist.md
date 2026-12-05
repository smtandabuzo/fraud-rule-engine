# Assessor reproducibility and documentation release checklist

**Roundup D · 27 November 2026 · documentation-only.** This checklist describes a *future independent verification*, not a test already executed. No real issuer, hardware dispense, settlement, AWS deployment or production security certification.

## 1. Select and record the exact revision

1. Confirm repository access, clone to a **new isolated workspace**, and check out the explicitly reviewed commit or tag. Never use a floating historical CI run as evidence for an untested checkout.
2. Record `git rev-parse HEAD`, `git status --short`, OS, Java 25 version, Maven version, Docker/Compose version and local time. Avoid including tokens, credential material or user-specific machine paths in shared artifacts.
3. Compare the checkout SHA with the [current engineering acceptance](current-acceptance.md) and [post-merge CI baseline](release-evidence-baseline-2026-11-27.md#8-pr-130-final-head-verification-and-post-merge-baseline-27-november-2026). PR #130 source head `dd4276197b3e718fe520b4ddfc51c358a82380f8` and merge commit `7b46e54a171ed8ce7498cab19b517d565a0a32c4` are distinct revisions; do not equate them.

## 2. Choose a safe execution mode

- **Evidence-only assessor:** Read the [illustrated walkthrough](system-walkthrough.md), [engineering evidence map](engineering-evidence.md), [current acceptance](current-acceptance.md), and linked CI/artifacts. No local startup is necessary. Historic observations remain historic.
- **Fresh disposable full journey:** Follow [README first-time setup](../../README.md#getting-started) including *fresh* credential preparation **before** database initialization, then [Journey A](../../README.md#journey-a--rest-fraud-assessment--database--react) and [Journey B](../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react). Follow [deployment guide](../DEPLOYMENT.md) and [operational runbook](operational-runbook.md). Never invent a shortcut that bypasses credential registration.
- **Existing retained developer lab:** Use the [non-destructive deployment guide](../DEPLOYMENT.md), retain `.env`, `.local/atm-secrets.env` and all volumes; do **not** rerun first-time credential bootstrap, migrations, `docker compose down -v` or volume prune. Use new synthetic RRNs.

## 3. Capture observations for each journey

| Checkpoint | What to record | Interpretation |
| --- | --- | --- |
| Core fraud REST | Authenticated response status, synthetic evaluation UUID, verdict/rule outcomes, React matching evaluation | Core request alone does **not** prove Kafka outbox delivery |
| Outbox retry exhaustion | Run the [outbox retry exhaustion test](README.md#assessor-test--outbox-retry-exhaustion-tc-05-015) on a disposable stack. Record the evaluation UUID and the committed `DEAD_LETTER` row with two attempts and no publication timestamp. |
| Synthetic ATM | A fresh unique synthetic RRN, terminal ISO `0210/00` or `0210/05`, payment history and React details, correlation/policy/rule outcomes | Distinguish ISO response, simulated issuer result and fraud preflight verdict |
| Independent maker–checker | Use existing [real-service CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101372) if not running disposable acceptance. In a fresh isolated environment, follow [Spec 12](../specs/12-maker-checker-iso-policy-acceptance.md) | Do not alter policy on retained assessor data |
| Confirmed reversal | Review [hosted confirmed-reversal evidence](spec09-synthetic-reversal-recovery-walkthrough.md#recorded-rev-ui-acceptance--27-november-2026), or run the documented disposable integration tests | Ordinary `run-dispense-recovery` remains **PENDING**, not confirmed authority outcome |
| Monitoring | `up{job="fraud-service"}`, preflight verdict counter change, Grafana labels and observation timestamp | Fraud service scraped; payment ISO/authority meters are process-local and **not** scraped |
| Performance | [Accepted isolated 10-user Spec 15 results](spec15-performance-disposition-2026-11-25.md) | HTTP preflight p95 110 ms, not ISO throughput or production capacity |
| Browser evidence | [Spec 16 24/24 CI](../specs/16-browserstack-compatibility-acceptance.md) plus [historical authentic screenshot manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) | Historical Safari screenshots do **not** show all 24 cases; distribution access review deferred under [#131](https://github.com/smtandabuzo/fraud-rule-engine/issues/131) |

## 4. Image, diagram and navigation inspection

Open [root README](../../README.md), [system walkthrough](system-walkthrough.md), [reversal diagrams](spec09-synthetic-reversal-recovery-walkthrough.md), [operational runbook](operational-runbook.md), and [AWS reference](../architecture/aws-production-reference.md) in the **GitHub-rendered** view at the exact revision. Inspect all Mermaid flow/sequence diagrams for rendered nodes, arrows, labels, no clipping and correct trust boundaries. Review the four architecture SVGs referenced in the README/walkthrough: `fraud-rule-engine-technology-architecture.svg`, `gateway-current-vs-aws.svg`, `core-fraud-evaluation-flow.svg`, and `synthetic-atm-transaction-flow.svg`. Confirm readable icons at mobile/desktop widths, accurate current-versus-proposed AWS marking, and distinction between Kafka fraud outbox and separate ISO persistence. Source/structural XML checks do **not** establish human-readable rendering. Capture screenshot, reviewer and date for any PASS assertion.

Link validation: verify relative paths **and GitHub heading anchors** (including same-file anchors), external redirects and permissions for the actual release SHA. A repository-tree path check alone is not a full anchor or external URL validation. Record broken link, source path, resolved destination and fix commit, or mark the unresolved case open.

## 5. Reproducibility signoff record (fill only after observation)

| Field | Observation |
| --- | --- |
| Reviewer / date and timezone | **NOT YET VERIFIED** |
| Source checkout SHA, workspace isolation and prerequisites | **NOT YET VERIFIED** |
| Startup/health and safe cleanup outcomes | **NOT YET VERIFIED** |
| Core decision UUID and matching React record | **NOT YET VERIFIED** |
| ATM RRN, ISO response and matching React payment | **NOT YET VERIFIED** |
| Rendered diagrams and internal/external link review | **NOT YET VERIFIED** |
| Independent BrowserStack recipient access | **DEFERRED — issue #131** |
| Owner release authorization | **NOT YET APPROVED** |

Never report `PASS` based on an unexecuted command, source diagram, previous run at a different SHA or a published ZIP that an independent recipient has not opened.
