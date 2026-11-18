# 20 November 2026 — synthetic ATM release versus staging promotion gates

**Reconciled 18 November 2026.** This document **separates** the achievable local synthetic portfolio demonstration from a later continuously deployed staging service. Original 16 November proposals are superseded by verified evidence below. No AWS staging deployment has been demonstrated. [PR #6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6) was squash-merged to `main` as `036309cca068d6e06c68e2f465f9683f731890a2`; see the [milestone acceptance record](2026-11-20-milestone-acceptance.md).

## Release scope decisions

| Milestone | Readiness on 17 Nov | What is actually supported |
| --- | --- | --- |
| **A. Synthetic ATM portfolio demonstration (20 Nov)** | **CONDITIONAL GO — final demonstration owner signoff pending; PR #6 merged** | Real operator-local ATM `0200/0210` → authenticated ATM-specific three-rule fraud endpoint → synthetic issuer → isolated PostgreSQL, with identity replay/conflict/blocked/unavailable and partial dispense/reversal recovery evidence |
| **B. Deterministic payment fixture CI** | **PASS** | [Payment Demo Smoke (Compose) #45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324): independent containerized fixture approved/block/unavailable/replay paths. Injected verdict is **not** evidence of live fraud |
| **C. Continuously running deployable payment service** | **NOT VERIFIED** | Current host-JVM local listener with bounded startup and cleanup is valid for a synthetic operator demo, but not a long-lived independently promoted container/service |
| **D. AWS staging** | **NOT DEPLOYED / NO GO** | No deployment digest, cloud health, registry, target permissions or hosted end-to-end proof |
| **E. General fraud / merchant platform** | **SEPARATE WORKSTREAM** | Redis/Kafka/Keycloak/merchant UI need their own acceptance and deployment. ATM V2 policy does not call the general weighted engine or merchant rules |

## Gate A — 20 November local synthetic operator demonstration

- [x] Payment Java test baseline: **117/117 PASS** (operator local Maven, 17 Nov); Java [CI #752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364) **SUCCESS** at `1a626587525467d82a02eb63f02eefaa65c3e11e`.
- [x] Payment synthetic Compose fixture: [#45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324) **SUCCESS**, same payment source SHA.
- [x] Real ATM V2 amount threshold (real rule objects, test configuration): Java [CI #753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816) **SUCCESS**, code SHA `df9d2d9950e211323dc7c75709659a3c69a33356`.
- [x] ATM rule-exception fail-closed regression: operator **6/6 PASS**, Java [CI #754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) **SUCCESS**, code SHA `61447ad8cba29cf76b6717cd46828dac027ee345`.
- [x] ATM V2 HTTP SYSTEM authentication, RISK_MANAGER denial, malformed input and UUID audit behavior: [CI #755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583) **SUCCESS**, code SHA `352469ca7da0b97901837e0b6e31615296fc5cc6`. No claim of live negative-case demonstration solely from MockMvc CI.
- [x] Local actual ATM↔fraud approval with matching correlation UUID; operator approved RRN `SYN000000909` and country-blocked `SYN000000905` on 17 Nov. Protected credentials and isolated PostgreSQL preserved.
- [x] Local failure/replay/conflict first slices recorded: TC-09-011 (unavailable), TC-09-012 (conflict) and TC-09-013 (synthetic dispense/recovery initial slice); inspect [test cases](../specs/09-payment-lifecycle-test-cases.md) and [evidence](../specs/09-payment-lifecycle-test-evidence.md) for nuanced limitations.
- [x] Single local deployment entry point with startup, credential protection, health, rollback and log correlation: [DEPLOYMENT.md](../DEPLOYMENT.md).
- [x] **PR #6 owner-authorized merge completed** as `036309c`; post-merge Java, Terraform, payment Compose and credential CI checks passed. Full frontend audit still fails under issue #11.
- [ ] **Final local demonstration owner signoff** remains separate from the already-completed merge; use the merged code and consolidated evidence.
- [x] **Final case reconciliation documented:** TC-09-013 **PARTIAL** ([#9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9)); TC-09-014 **OPEN/deferred** ([#10](https://github.com/smtandabuzo/fraud-rule-engine/issues/10)); frontend security [#11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11) remains OPEN. Not full Spec 09 closure.
- [ ] **Optional evidence enhancement:** true live, above-threshold ATM transaction using fresh RRN; focused real-rule test already passed, but existing live smoke uses fixed amount and does not prove this HTTP→ISO scenario.
- [ ] **If quoting aggregate current coverage:** obtain a clean full Maven `verify` report. A prior targeted local test emitted mismatched JaCoCo execution-data warnings; CI #755 itself passed coverage enforcement.

**Gate A criterion:** an assessor can reproduce verified synthetic payment and fraud scenarios from the documented runbook with no real financial operations, see sanitized logs/test evidence, and understand what is deferred. Gate A does **not** require AWS staging, complete Spec 10, all general fraud rules or a merchant web UI.

## Gate B — continuously running local or containerized service (follow-up)

1. Package and document a long-running payment-service/container entrypoint rather than only a one-shot host JVM; readiness/liveness, controlled shutdown, immutable image provenance.
2. Use least-privilege PostgreSQL credentials, explicit versioned migrations and backward-compatible schema changes. No destructive reset of `fraud-rule-engine_payment-demo-data`.
3. Carry authenticated ATM V2 rule decisions over protected service network, with bounded timeout/error classification, durable idempotency and safe correlation. **Do not** use `SYNTHETIC_DEMO_FRAUD_VERDICT` outside the fixture.
4. Repeat replay, concurrency, live BLOCKED/UNAVAILABLE, restart and recovery scenarios on the packaged service, and measure downstream calls without presuming exactly-once.
5. Establish diagnostics, alerting, metrics and clean local rollback; verify configuration/security independently.

## Gate C — operator-provisioned AWS staging (future)

- Approved target, network, registry, secrets store, private databases and IAM, immutable image digest, deploy workflow and controlled environment config.
- HTTPS/authenticated internal services. Never expose raw ISO loopback listener, PostgreSQL, Redis or local Keycloak dev credentials to the internet.
- Deploy exact reviewed build, wait for readiness, run protected synthetic acceptance smoke with genuine ATM fraud endpoint and database evidence, collect SHA/digest/health and rollback proof.
- Separate merchant Keycloak/BFF/UI work and full generalized fraud evaluation from ATM-only staging, unless intentionally included through reviewed requirements.
- Promotion is **fail-closed** on missing credentials, failed CI, schema drift, connectivity failure, unresolved payment state or incomplete risk/security review. No automatic production release.

## Portfolio acceptance record — source of truth

- [Consolidated milestone acceptance](2026-11-20-milestone-acceptance.md)
- [Current implementation status](../CURRENT-IMPLEMENTATION-STATUS.md)
- [Local deployment/operations](../DEPLOYMENT.md)
- [Fraud readiness audit](2026-11-17-fraud-detection-readiness-audit.md)
- [Release blockers and observed checks](2026-11-20-release-blockers.md)
- [Spec 09 test-case catalogue](../specs/09-payment-lifecycle-test-cases.md)
- [Spec 09 test-evidence ledger](../specs/09-payment-lifecycle-test-evidence.md)

**Decision:** prepared for **local synthetic portfolio demonstration**, contingent on final reviewed revision and owner approval. **Not ready to claim AWS staging or production deployment.**
