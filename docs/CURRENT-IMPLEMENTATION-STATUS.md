# Current implementation status — 18 November 2026

**Scope:** source and verification checkpoint for the synthetic Fraud Rule Engine / ATM payment engineering portfolio. **Not a production-readiness certification or proof of AWS deployment.** This updates the superseded 15 November snapshot, which incorrectly described Specs 08 and 09 as not implemented.

**Merged milestone baseline:** [PR #6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6) was **squash-merged to `main`** at `036309cca068d6e06c68e2f465f9683f731890a2`. Specs 05 and 06 were merged earlier. Historical Spec 07 work and evidence remain relevant, but its then-draft state and adapter notes are **not** a description of current ATM V2 integration. Preserve architectural details in [DESIGN.md](DESIGN.md), the existing README, individual specs and evidence ledgers.

## Feature and verification inventory

| Capability | Current implemented boundary | Verified evidence | Remaining limits |
| --- | --- | --- | --- |
| Core fraud rules and scoring | Nine documented rule implementations; weighted general `FraudRuleEngine` and role-controlled configuration/proposal API | Named unit regression anchors in [baseline](specs/00-fraud-rules-and-scoring.md); separate [fraud audit](release/2026-11-17-fraud-detection-readiness-audit.md) | Full system-wide acceptance, Redis degradation, merchant separation, broad security and operational throughput not completed under ATM-only gate |
| Spec 05: transactional outbox | Transactional fraud evaluation/outbox and at-least-once event publication/recovery | Earlier CI/spec work; detailed [spec](specs/05-transactional-outbox.md) | Downstream deduplication is consumer-owned; no exactly-once Kafka guarantee; current integrated operational proof still requires independent checking |
| Spec 06: synthetic authorization | `0100/0110` contract with simulated approval, durable replay and conflict controls | Merged Spec 06 work and corresponding regression evidence | Historical internal simulation workflow invokes general evaluation service, distinct from ATM V2 assessment; no external issuer/funds settlement |
| Spec 07: ATM ISO message profile | Synthetic ISO `0200/0210` request/response and `0420/0430` reversal **formats**, bitmap/field validation, framing and transport | [Spec 07 tests/evidence](specs/07-iso8583-atm-profile-test-evidence.md); actual local framed TCP path validated under Spec 09 | Message-format support does not imply completed reversal business outcome or an external switch |
| Spec 08: headless ATM simulator | Headless synthetic ATM client, controlled scenarios, isolated loopback TCP listener and script-based live local smoke | Operator-observed headless ATM to Java listener; `run`, `run-blocked`, `run-conflict`, `run-dispense-recovery` used with local evidence in [Spec 09 catalogue](specs/09-payment-lifecycle-test-cases.md) | This is an implemented synthetic client/scenario slice; do not claim every broader Spec 08 acceptance criterion is closed without its own gate |
| Spec 09: ATM V2 fraud integration | `POST /api/v2/atm/assessments` requires SYSTEM key; applies only `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST` | [CI #753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816) amount boundary, [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) rule-failure fail-closed, [#755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583) controller auth/input/logging; real service operator evidence | Policy is **any-trigger-blocks**, not general weighted scoring; no merchant/MCC assessment on ATM path. MockMvc CI does not substitute for a live HTTP negative-path test |
| Spec 09: durable payment lifecycle | Separate `payment_demo` PostgreSQL, durable authorization, exact replay, conflicting identity/amount fencing, read-only schema startup gate | Payment module **117/117 local Maven PASS**, [Java CI #752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364); [Compose fixture smoke #45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324); operator TC-09-009 through 012 evidence | Fixture verdicts are injected, not real fraud. Cross-service request provenance needs log UUID matching; exact once downstream issuer invocation is not implied |
| Spec 09: dispense/reversal and recovery | Synthetic dispense-failure record, pending reversal intent, format-only `0420/0430`, durable duplicate fencing and restart/recovery test slices | Operator [TC-09-013](specs/09-payment-lifecycle-test-cases.md) first-slice PASS; later payment regression 117/117 and release evidence including JVM/process crash coverage | **Partial acceptance.** Do not claim actual reversal advice/compensation or fully closed TC-09-013 from the first-slice execution. Independently assess full recovery and authoritative provenance in the latest evidence |
| Security and privacy | ATM V2 SYSTEM authentication, role filtering, validated opaque correlation UUID, safe controller outcome and exception response; protected local credential store | Java CI [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696), [#755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583); authenticated local SYSTEM HTTP 200 and matched UUID | Broader cross-service [Spec 10](specs/10-sensitive-data-protection-and-obfuscation.md) remains OPEN. General fraud/merchant log paths are **not part of current ATM V2** |
| Deployability | Root Compose fraud service/gateway/dependencies + independent payment PostgreSQL Compose + host-JVM loopback payment listener; bounded script startup/cleanup | [Deployment entry point](DEPLOYMENT.md), operator local live smoke and CI Compose #45 | **Not an AWS/staging deployment**, nor a promoted immutable continuously running payment-service image |
| Observability | ATM-specific sanitized decision logs, UUID correlation, OpenTelemetry trace/span identifiers; health and Java CI artifact publication | Live local matched fraud/payment UUID `c4749626-e183-4270-8f00-c8d819ef7498`; CI Surefire/JaCoCo upload | Matching UUID proves application correlation, **not full distributed parent/child tracing**; production dashboards, alerting, p95/p99 and chaos/soak evidence not established |

## Critical service boundary: ATM V2 versus general fraud service

```text
Synthetic headless ATM client
     | ISO 8583 0200
     v
Host payment listener (127.0.0.1:19090)
     | HTTP POST /api/v2/atm/assessments
     | SYSTEM API key + opaque correlation UUID
     v
API gateway (:8080) -> fraud-service
     | AtmRuleAssessmentService (3 ATM rules directly)
     | APPROVED / BLOCKED / UNAVAILABLE
     v
Simulated issuer / durable payment lifecycle -> separate PostgreSQL (:5434)
     | ISO 8583 0210 response
```

**The current ATM V2 path does not invoke `FraudRuleEngine.evaluate` or `FraudEvaluationService.evaluate`.** These general weighted-scoring/transactional-outbox code paths still matter to the wider fraud platform and earlier Spec 06 simulation, but are not ATM V2 release blockers merely because they exist. The merchant-focused repository `smtandabuzo/fraud-rules-engine-merchants` is reviewed and verified independently.

The ATM policy has no merchant/category/IP fields and does not synthesize MCC values. Three independent selected rules all must be available and enabled; any trigger `BLOCKED`, failure/missing config `UNAVAILABLE`. The general fraud engine separately uses weighted decision bands `0–29 APPROVED`, `30–69 FLAGGED`, `70–100 BLOCKED`.

## Evidence baseline (do not misstate exact revision)

| Check | Version or run | State |
| --- | --- | --- |
| Payment Java | Local operator, 17 Nov 2026, payment module 117/117 | **PASS (operator observed)** |
| Java CI/payment | [#752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364), application SHA `1a626587525467d82a02eb63f02eefaa65c3e11e` | **SUCCESS** |
| Compose payment fixture | [#45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324), same source SHA | **SUCCESS**; synthetic verdict injection |
| ATM real threshold | [#753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816), app SHA `df9d2d9950e211323dc7c75709659a3c69a33356` | **SUCCESS** Java job |
| ATM rule exception boundary | [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696), app SHA `61447ad8cba29cf76b6717cd46828dac027ee345` | **SUCCESS** Java job; operator focused six-test PASS |
| ATM controller auth/validation/correlation | [#755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583), app SHA `352469ca7da0b97901837e0b6e31615296fc5cc6` | **SUCCESS** Java job and coverage step |
| Real local approval/blocked | Operator `SYN000000909` approval and `SYN000000905` blocked, 17 Nov | **PASS (operator observed)** with matched service UUID |
| Other selective workflows | Frontend and Terraform skipped in #753–755 | **SKIPPED**, not verified by these runs |

Documentation-only commits after these test SHAs do not retroactively count as a new Java test run. Review the exact branch head and release ledger before any promotion.

## 20 November 2026 synthetic portfolio milestone

**GO for the demonstrated local synthetic ATM slice, subject to final owner review and release-signoff.** This statement is limited to documented tests and executed local behavior, not a claim of successful deployment or closure of all specifications. The separate [staging promotion gates](release/2026-11-20-staging-gates.md) remain unfulfilled unless independent staging evidence is produced.

- PR #6 was **merged with explicit owner authorization**. The merge does not close TC-09-013 (PARTIAL) or TC-09-014 (OPEN). The frontend full audit remains RED under issue #11.
- [docs/DEPLOYMENT.md](DEPLOYMENT.md) is the single operator entry point and links to detailed credentials, smoke, evidence and rollback guides.
- Final owner signoff for **20 November local synthetic demonstration** remains a distinct release decision, not PR merge approval. The latest merged-source checks are Java/Terraform SUCCESS, payment Compose SUCCESS, credential scripts SUCCESS, and frontend full audit FAILURE; see [consolidated milestone acceptance](release/2026-11-20-milestone-acceptance.md). No new general scoring or merchant refactor solely for this ATM milestone.
- Do not delete local volumes or replace valid credentials. All fixtures and transactions are synthetic; never use real card/identity information.

See [Spec 09 evidence](specs/09-payment-lifecycle-test-evidence.md), [release blocker audit](release/2026-11-20-release-blockers.md), [fraud audit](release/2026-11-17-fraud-detection-readiness-audit.md) and [closure gate](specs/SPEC-CLOSURE-GATE.md).
