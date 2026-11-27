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
