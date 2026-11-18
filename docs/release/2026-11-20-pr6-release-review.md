# PR #6 — Spec 09 release review and acceptance decision (17 November 2026)

> **HISTORICAL REVIEW SNAPSHOT — SUPERSEDED AS TO PR STATUS.** This document records pre-merge assessments made on 17 November. PR #6 was subsequently **squash-merged to `main`** with explicit owner authorization at `036309cca068d6e06c68e2f465f9683f731890a2`. Statements below calling PR #6 draft, open, unmerged, or awaiting permission to merge describe historical checkpoints—not current GitHub status. Post-merge CI: Java/Terraform/payment Compose/credential jobs SUCCESS; frontend full audit FAILURE (issue #11). Current release decision and limitations: [20 November milestone acceptance](2026-11-20-milestone-acceptance.md). The merge does not imply full Spec 09 or production acceptance.

**Review type:** source/CI/evidence and PR metadata review. **NOT an approved merge, independent external code audit or deployed environment verification.**

**PR:** [#6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6), `spec/09-payment-lifecycle-recovery` → `main`; **OPEN, DRAFT, UNMERGED**. At the reviewed head, GitHub's PR file listing included **97 changed files**, across the payment module (52), fraud-service (6), documentation (22), CI/scripts/config and other modules. Reviewer submissions and unresolved inline review threads were **none** at time of inspection (not equivalent to approval). PR mergeability was inconsistent across GitHub snapshots during this review; re-check immediately before any eventual merge.

**Observed review head after test catalogue reconciliation:** `7aad54007ac250d8b8116021e031a7f08f5f239b` (documentation addition). Do **not** label this as the tested application code SHA. After this review document is committed, HEAD advances again and must be re-recorded before owner approval.

## Acceptance reconciliation (local synthetic milestone versus complete specification)

| Group | 20 November operator-local demonstration | Complete Spec 09 closure |
| --- | --- | --- |
| TC-09-001–004 | PASS for CI-covered synthetic HTTP/ISO/fraud policy components | Scope-specific evidence only; do not infer all production components |
| TC-09-005–010 | PASS/operator-observed where indicated, including actual approved/blocked fraud-service calls and shared correlation UUID | Some prior restart/downstream call-count evidence qualified |
| TC-09-011, TC-09-012, TC-09-015 | PASS/operator-observed outage, identity/amount conflict and protected-credential live smoke | Separate production operational verification still absent |
| **TC-09-013** | **CONDITIONAL ACCEPT as disclosed partial synthetic recovery showcase**; signed synthetic fixture, forced JVM death/restart test, durable reversal fencing demonstrated | **OPEN / PARTIAL**: no independently authoritative external compensation effect, completed live reversal confirmation or full operational reconciliation |
| **TC-09-014** | **DEFER explicitly from scoped local demo**, without claiming p95/p99 or complete payment outbox | **OPEN**: payment-owned outbox/operability, load/latency and soak/reliability verification |
| Final release owner signoff | **PENDING** | Not granted |

This avoids treating real-world financial settlement or physical hardware as objectives; those are out of scope altogether.

## Verification evidence checked

- Payment-module operator local Maven **117/117 PASS**; Java [#752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364), payment source `1a626587525467d82a02eb63f02eefaa65c3e11e`, SUCCESS.
- Isolated deterministic payment Compose [#45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324) SUCCESS (fixture verdicts, no running fraud-service call).
- ATM amount threshold Java [#753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816) SUCCESS at `df9d2d9`; fail-closed exception [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) SUCCESS at `61447ad`; SYSTEM/role/input/UUID controller [#755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583) SUCCESS at `352469c`.
- Operator real authenticated fraud and payment observations (RRNs `SYN000000909` and `SYN000000905`), including matching UUID, are **operator-observed evidence** distinct from CI.
- Selective frontend and Terraform jobs SKIPPED in #753–755. A previously observed local JaCoCo execution-data mismatch does **not** invalidate passed focused tests but should not be used as an aggregate coverage claim.

## Code/review scope notes

- ATM V2 `AtmRuleAssessmentService` evaluates only three ATM rules directly; no general scoring service invocation. No broad general fraud or merchant refactor is necessary for the scope of this local demonstration.
- The original PR description included stale interim 'not implemented / CI pending' claims and was replaced with a reconciled, reviewer-readable overview with links to full historical evidence. Earlier investigative failures and corrections remain traceable in the detailed ledgers; they were not erased.
- Local deployment is **a host-JVM loopback listener with a separate fraud/gateway Compose and isolated payment DB**, not a continuously deployed AWS or Kubernetes release.
- Signed synthetic outcome evidence is a scoped reproducible test fixture, not proof of a real external compensation result.
- Review of each of 97 changed files, secrets, dependencies, CI workflow permissions and data migration compatibility is **not completed merely by this document**, and must be done under owner/reviewer gates if the PR is promoted.

## Conditional recommendation

**20 November local synthetic portfolio demonstration: CONDITIONAL GO**, subject to owner acceptance of documented limitations and a final smoke/CI check on the reviewed code.

**Complete Spec 09 signoff: NO GO** while TC-09-013 and TC-09-014 remain open.

**PR #6 ready-for-review transition:** expressly requested by the owner on 17 November 2026; transition authorized after a scoped targeted review, with CI/approval tracked independently. **PR merge remains NOT AUTHORIZED**.

### Remaining explicit signoff steps

- [ ] Owner reads [current status](../CURRENT-IMPLEMENTATION-STATUS.md), [deployment](../DEPLOYMENT.md), [milestone gates](2026-11-20-staging-gates.md) and this review.
- [ ] Owner confirms TC-09-013 partial scope and TC-09-014 deferral are acceptable *for the 20 Nov local demo only*.
- [ ] Check latest exact branch HEAD, relevant green jobs, diff/branch protection, unreviewed comments and review approvals at the time of decision.
- [ ] Run owner-controlled final smoke with a fresh synthetic RRN only if required; never delete DB volumes or publish secrets.
- [ ] Record signoff/decision and immutable source revision.
- [x] Owner explicitly requested moving PR #6 to READY FOR REVIEW, subject to code/check review. This is not merge authorization.
- [ ] Do not merge automatically.

## Reference index

[Spec 09 test catalogue](../specs/09-payment-lifecycle-test-cases.md) · [Spec 09 evidence ledger](../specs/09-payment-lifecycle-test-evidence.md) · [Release blockers](2026-11-20-release-blockers.md) · [Portfolio evidence index](2026-11-20-portfolio-evidence-index.md)


## 17 November 2026 — focused merge-preparation inspection and accepted limited scope

**Owner direction:** review and accept explicitly documented limitations for the **20 November local synthetic demonstration only**, then move PR #6 from draft to ready for review and seek required approvals. This does **not** mark full Spec 09 closed and is **not** permission to merge.

**Focused source inspection** performed on payment HTTP fraud adapter, terminal fixture provisioning, loopback socket server, payment orchestration, reversal repository and listener, ATM assessment controller, root Compose, API gateway configuration, Java CI and payment fixture workflow. Findings:
- **No demonstrated release-blocking source defect identified** in these inspected ATM-specific paths. This is a targeted review, not a line-by-line audit of every changed file or a vulnerability scan.
- `AuthenticatedAtmFraudHttpClient` enforces HTTPS outside loopback, strict ATM-only endpoint, no redirects, bounded connect/request timeouts and opaque correlation logging. Transport uncertainty fails closed via the orchestration path.
- Loopback server binds explicitly `127.0.0.1`, limits workers/backlog/read timeout, and does not claim TLS/client authentication appropriate for a remote production listener.
- `SyntheticAtmPaymentLoopbackListener` never acknowledges reversal success on unresolved advice; persists a once-only registered attempt and returns `0430/91`. Reconciliation via signed **synthetic fixture** is not equivalent to independent external compensation.
- `docker-compose.yml` exposes several dev ports and has default local development passwords (fraud PostgreSQL, Redis, Kafka, Keycloak). **Important environment risk**, not a hardened staging profile. The PR patch for this file changes only the dedicated ATM `API_KEY_PAYMENT_GATEWAY` env entry; the existing dev bindings/default passwords are *inherited from main*, not introduced by PR #6. **Accepted only for isolated developer-run local lab; NOT ACCEPTABLE for shared/untrusted host or AWS staging.** Bind/override or network-isolate the root stack before exposing to other machines; create separate deployment hardening follow-up rather than changing unrelated merchant/general Compose behavior in this PR.
- Existing `.github/workflows/ci.yml` uses selective branch-push checks; the PR `ready_for_review` event is explicitly configured to run the entire PR diff. It should exercise Java, frontend and Terraform if relevant. Unrelated skipped branch-push jobs do not satisfy the full PR check. The payment Compose smoke is a distinct workflow that passed at an earlier source SHA.
- No individual reviewer is identified or requested in current PR metadata, and branch-protection read returned **403 (integration lacks admin permission)**; required review count/status checks **cannot be independently certified from this connector**. Verify GitHub PR Checks and branch rules in UI with owner access.

**Explicitly accepted for 20 Nov demo, not Spec 09 closure:**
- [x] TC-09-013 **partial** synthetic reversal/recovery showcase accepted with unresolved external-authority and full end-to-end outcome requirements tracked in [issue #9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9).
- [x] TC-09-014 **deferred/open** payment-owned event/metrics/performance acceptance tracked in [issue #10](https://github.com/smtandabuzo/fraud-rule-engine/issues/10).
- [x] Isolated local Compose credential/port limitations acknowledged for developer-only demo; no staging promotion without network/secret hardening.
- [ ] PR-level `ready_for_review` CI must finish green on the reviewed head; individual approvals obtained per branch rules.
- [ ] Separate **explicit owner authorization** still required before any merge.

**Decision:** proceed to request human review; do not claim reviewer approval, CI completion or PR merge.
