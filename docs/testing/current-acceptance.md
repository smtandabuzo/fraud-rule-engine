# Current engineering acceptance and deferred work

27 November 2026 — functional baseline `4081ba164c7d1a796e6987f8eb92c707415f030d` (merged PR #129). This is a revision-specific evidence summary, not release approval. Historical records retain their original tested revisions.

| Capability | Disposition and evidence |
| --- | --- |
| Core fraud REST | Verified historical [CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767); not proof of Kafka delivery |
| ATM history | Operator PASS, exact checkout not supplied; [record](../submission/2026-11-20/09-operator-acceptance-2026-11-23-atm-history.md) |
| Maker–checker | [Real-service CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45615782554) PASS |
| Confirmed reversal to React | PASS bounded isolated hosted real-service CI [#45975479332](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332), [authentic artifact](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931); run checkout is PR merge SHA, not PR head |
| TC-09-013 | CLOSED/PASS bounded synthetic crash/replay, [CI #1212](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069) |
| TC-09-015 | Operator-only PASS; see historical matrix |
| Fraud monitoring | Spec 13 isolated CI and operator PASS for tested panels |
| Tracing/privacy | Spec 14 recorded fraud/gateway scope |
| HTTP preflight performance | Spec 15 PASS, 1180 requests, 9.912 RPS, p95 110 ms, p99 130 ms, 0% failures; not ISO TPS |
| Browser compatibility | Spec 16 24/24 PASS synthetic browser contracts; not live identity or ISO |
| OA-01A / OA-01B | CLOSED/PASS bounded process-local metrics; [OA-01A](oa01a-payment-iso-metrics.md), [OA-01B](oa01b-authority-lifecycle-metrics.md) |
| TC-09-014 | PARTIAL / OPEN; remaining work deferred, not waived |
| AWS | Proposed architecture, not verified deployment |

See [engineering evidence](engineering-evidence.md), [historical acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md) and [operational runbook](operational-runbook.md).

## Deferred engineering backlog

| Package | Remaining scope |
| --- | --- |
| OA-02 | Payment scrape/export, unresolved and recovery gauges, dashboard/alert verification |
| OA-03 | Payment-specific tracing and structured-log verification |
| OA-04 | Decide whether payment-owned events/outbox are required; existing fraud outbox is not payment outbox |
| OA-05 | ISO lifecycle load and recovery performance |
| OA-06 | Operational evidence and residual-gap reconciliation after deferred work |

Authority-path telemetry fault injection remains helper-level. No real issuer, physical dispense, settlement, production signing key management, retained database migration, switch certification or compliance certification claimed.

## Release gates

Functional scope frozen. Documentation-only corrections and reproducibility defects may be addressed without adding features. Before final release approval: validate relative links, anchors and external references; visually inspect illustrations and Mermaid; distribute authentic BrowserStack screenshots with provenance (not export illustrations); verify clean checkout/startup and record actual SHA and CI evidence; obtain owner release approval. These gates are **open**, not implied by historical green CI. No new runtime execution is claimed by this documentation update.

Confirmed reversal backend and isolated hosted React verification PASS for the recorded run: [reproduction and authentic evidence](spec09-synthetic-reversal-recovery-walkthrough.md#recorded-rev-ui-acceptance--27-november-2026). [Technology documentation audit](technology-coverage.md).

## Documentation Roundup C — verification register

This register is distinct from the synthetic payment feature acceptance and from owner release approval. The **scope of the link audit** is the 15 active overview, architecture, deployment and testing Markdown files, not every historical specification or archived report.

| Gate | Evidence reviewed | Disposition |
| --- | --- | --- |
| CI at documentation SHA `869b5bad3d7db10664d4be22b00602b6124bd7d5` | [GitHub Actions commit checks](https://github.com/smtandabuzo/fraud-rule-engine/commit/869b5bad3d7db10664d4be22b00602b6124bd7d5/checks) | Check individual final conclusions before closure; a completed browser job alone is insufficient |
| Active documentation file targets | Repository tree (627 files; non-truncated) and scoped Markdown relative-link audit | Scoped target validation performed; directory navigation and same-file fragment links are intentionally supported |
| Heading anchors | Scoped Markdown headings and active links | Historical README high-risk-example link removed from current Design; further GitHub-rendered anchor checks still required |
| External URLs | 70 references encountered within scoped active files | Availability, redirects and private BrowserStack destinations not exhaustively live-checked |
| Architecture SVGs | Previous XML/root target checks | Structural check passed earlier; icon readability requires visual review |
| Mermaid workflows | Source exists: README 1, evidence 1, operational runbook 1, system walkthrough 1, recovery walkthrough 6, OA01B 3 and AWS reference 1 | Render/legibility check incomplete; retain diagrams |
| Confirmed reversal screenshots | [Authentic action artifact #15187446931](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931) | Three PNG images and backend text inspected; isolated hosted PASS, not live funds |
| BrowserStack screenshots | [Historical provenance manifest](../submission/2026-11-20/12-browserstack-authentic-screenshot-manifest.md) | Authentic binary distribution/availability remains open; export-based illustrations are not BrowserStack UI screenshots |
| Operations reproduction | [Runbook](operational-runbook.md) and [reversal tests](spec09-synthetic-reversal-recovery-walkthrough.md) | Recorded commands; no clean-checkout local reproduction performed by this audit |
| Documentation consistency | Old PR #6 release instruction and obsolete README anchor corrected in active documentation | Additional historical checkpoints intentionally retained as historical |
| Release baseline / owner approval | Scope frozen; TC-09-014 and deferred operational roadmap explicitly remain open | Pending explicit owner review and approval |

See the [27 November documentation release evidence baseline](release-evidence-baseline-2026-11-27.md) for CI results, link audit scope, Mermaid/SVG visual gates, authentic BrowserStack asset distribution and clean-checkout boundaries.

## Documentation Roundup D — assessor navigation and release checks

PR #130 was merged into `main` at `7b46e54a171ed8ce7498cab19b517d565a0a32c4`; its tested source head was `dd4276197b3e718fe520b4ddfc51c358a82380f8`. Final source-head workflows [main CI #45991101384](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101384), [isolated browser #45991101382](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101382), and [real-service browser #45991101372](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101372) **PASS**. Conditionally skipped jobs are not separate PASS results.

| Gate | Current interpretation |
| --- | --- |
| Scoped assessor link audit | Checked main navigation relative file targets; corrected three obsolete links in the dated assessor demonstration to the live [Journey B](../../README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react) anchor. Broader anchors and external links remain OPEN. |
| Diagrams | Mermaid/SVG source and structural checks available; independent GitHub-rendered legibility and icon verification **OPEN**. |
| Assessor reproducibility | [Checklist](assessor-reproducibility-checklist.md) added; execution on a separate clean checkout **OPEN**. |
| Performance chronology | Historical failures remain as dated diagnostics; current [accepted Spec 15 10-user benchmark](spec15-performance-disposition-2026-11-25.md) is p95 110 ms and p99 130 ms; neither is ISO TPS. |
| BrowserStack recipient access | Published owner-verified asset, but independent download/checksum/readability **DEFERRED/OPEN** in [issue #131](https://github.com/smtandabuzo/fraud-rule-engine/issues/131). |
| Final approval | Owner assessor-release signoff **OPEN**. |

Roundup D is documentation-only and does not authorize application development, destructive environment changes or release approval.
