# 20 November 2026 — local synthetic ATM demonstration acceptance record

> **25 November reconciliation:** [Current acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md) supersedes dated security and verification status statements below. Historical results remain unchanged; owner signoff and final selected SHA are pending.


**Prepared:** 18 November 2026 (SAST). **Decision:** **CONDITIONAL GO for the already demonstrated local synthetic ATM slice**, subject only to final owner acceptance of the documented scope, limitations and presentation evidence. **NO GO for full Spec 09 closure, shared staging, AWS staging or production deployment.**

This is a consolidation of **existing evidence**, not a claim of fresh live operator execution, external security approval, or new test execution on this documentation branch. Do not use this record as evidence of actual financial settlement, physical ATM dispensing, or an issuer/acquirer integration.

## 1. Immutable merged baseline and release boundary

- Repository: `smtandabuzo/fraud-rule-engine`.
- [PR #6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6) was merged using **squash** with explicit owner authorization; merged `main` SHA **`036309cca068d6e06c68e2f465f9683f731890a2`**.
- [Draft PR #12](https://github.com/smtandabuzo/fraud-rule-engine/pull/12) was **closed without merging** because designing a new synthetic reversal-outcome authority exceeded the 20 November scope. Its follow-up lives in [issue #9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9).
- This documentation-only reconciliation PR may advance `main` after future approval. All **post-merge code CI evidence below refers to SHA `036309c`**, not a future documentation commit.

**Accepted demo:** headless synthetic ATM → ISO `0200`/loopback `127.0.0.1:19090` → authenticated `POST /api/v2/atm/assessments` through local gateway → **three ATM-specific fraud rules** (amount threshold, time of day, country blocklist) → simulated issuer and separate PostgreSQL payment lifecycle → ISO `0210`. Replay, conflict and fail-closed behavior are demonstrated in their documented scopes. Existing signed evidence/restart tests demonstrate *synthetic fixture* reversal-recovery slices only; pending/unresolved wire reversal is **`0430/91`**, not externally confirmed compensation.

**18 November re-verification (latest unchanged payment application):** Following PR #6, ATM backend governance PRs #15, #16 and #18 merged. [CI #785](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44267448739) succeeded against merged application commit `39c7a57a414fbd1a87d712ec6317f248cb903a4c`, with Java Build/Test/Coverage **SUCCESS** and `payment-integration-service` **117 tests, 0 failures, 0 errors, 0 skipped** including PostgreSQL-backed reversal, restart and TCP integration tests. Later `main` changes through release-blocker reconciliation are **documentation-only**; do not imply a fresh live operator run. The CI #785 frontend and Terraform jobs were SKIPPED. Historical full frontend audit remains RED at issue #11. [Current P0 reconciliation](2026-11-20-release-blockers.md) supersedes the older 16 November status snapshot.

## 2. Independently checked GitHub Actions — merged source

| Check on commit `036309c` | Evidence | Outcome / qualification |
| --- | --- | --- |
| Java Build, Test & Coverage | [CI run 44161470279](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470279) | **SUCCESS**; do not infer exact test count here from job conclusion alone |
| Terraform Format & Validate | [same CI run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470279) | **SUCCESS** |
| Changed-area detection | [same CI run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470279) | **SUCCESS** |
| Frontend Build & Tests | [same CI run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470279) | **FAILURE** at full dependency audit, tracked [#11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11); complete repo CI **NOT GREEN** |
| Payment Compose synthetic ISO/PostgreSQL smoke | [run 44161470302](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470302) | **SUCCESS**; injected verdicts, **not** proof of real ATM fraud HTTP integration |
| Local credential script lint/unit | [run 44161470309](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470309) | **SUCCESS** |

Historical supporting automated evidence (not source-identical to merge commit): payment-module **117/117 operator Maven PASS** on 17 Nov; [Java CI #752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364), [#753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816), [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696), [#755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583), and earlier [payment fixture #45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324) were reported **SUCCESS**. These support specifically tested revisions and cases; never mislabel them as checks on `036309c`.

## 3. Operator-observed end-to-end acceptance (17 November 2026)

| Scenario | Existing observed result | Evidence boundary |
| --- | --- | --- |
| Real ATM V2 approval | RRN `SYN000000909` → ISO `0210/00`; payment persisted APPROVED, matching authenticated fraud-service correlation UUID | **OPERATOR OBSERVED** before merge; source correlation established, not a freshly rerun post-merge live smoke |
| Real blocked-country fraud outcome | RRN `SYN000000905` → ISO `0210/05` with real ATM-specific country blocklist | **OPERATOR OBSERVED** before merge |
| Fraud dependency unavailable | TC-09-011 → fail-closed `0210/91` | Recorded operator acceptance; see test ledger |
| Same identity with conflicting amount | TC-09-012 → `0210/91`; previously approved durable row preserved | Recorded operator acceptance; see test ledger |
| Persistence/replay and startup hygiene | Duplicate transaction outcomes remain stable; protected SYSTEM credentials, isolated payment DB and one-shot loopback lifecycle documented | Test-specific evidence and local runbook; no claim of production operational readiness |
| Dispense/reversal recovery | TC-09-013 synthetic, token-fenced pending/unknown and fixture-signed recovery with forced JVM death/restart slices | **PARTIAL**: no independently authoritative reversal posting or fully resolved wire business outcome |

The primary evidence ledger is [Spec 09 test evidence](../specs/09-payment-lifecycle-test-evidence.md), and the [test-case catalogue](../specs/09-payment-lifecycle-test-cases.md) defines exactly which parts are verified. **Do not repeat completed scenarios by default** just to obtain a newer timestamp. A new operator test becomes necessary only if a relevant runtime/code/environment change undermines the accepted prior evidence or the owner explicitly wants a fresh demonstration recording.

## 4. Open work and accepted limitations

- [Issue #9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9) — **TC-09-013 PARTIAL**: independent synthetic reversal outcome authority, final outcome-to-wire semantics, recovery/operations acceptance remain deferred. Demonstrate unresolved advice honestly (`0430/91`).
- [Issue #10](https://github.com/smtandabuzo/fraud-rule-engine/issues/10) — **TC-09-014 OPEN / DEFERRED**: payment-owned outbox, monitoring, p95/p99, load/soak and operational thresholds; no acceptance claim.
- [Issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11) — **OPEN** frontend build-tool `picomatch` vulnerability. Owner-local `npm ci`, Vitest 4.1.12, **30/30 tests** and Vite build passed; `npm audit --omit=dev --audit-level=moderate` reported **zero production dependency vulnerabilities in npm's inspected scope**, while full `npm audit --audit-level=moderate` reported **5 HIGH**. These local results do **not** override the failed merged-commit frontend CI job or constitute a security waiver.
- [Spec 10](../specs/10-sensitive-data-protection-and-obfuscation.md) broader platform controls, merchant-side work, independent long-running container deployment, AWS staging, real reversal effects and real cardholder operations are **not demonstrated or accepted by this local milestone**.
- Root Compose's inherited development default credentials and exposed ports require an **isolated trusted operator host**. Do not promote this Compose configuration into shared or exposed staging as-is.
- No financial side-effect exactly-once promise, no issuer posting, no real funds, no physical hardware, no production PCI compliance claim.

## 5. Assessor-ready operator entry point, without unnecessary reruns

Use [DEPLOYMENT.md](../DEPLOYMENT.md) for safe startup/health/credentials, [20 Nov staging gates](2026-11-20-staging-gates.md) for boundary decisions, and [Spec 09 evidence](../specs/09-payment-lifecycle-test-evidence.md) for test-specific results. Present the prior recorded live approval, blocked, unavailable, conflicting and recovery evidence with its **actual historical date and revision**, not as fresh post-merge execution. Keep protected `.local/atm-secrets.env` and existing database volumes unchanged; **never** execute `docker compose down -v`, reset durable payment records, or paste API keys into public evidence.

## 6. Release decision record

| Decision | Outcome | Reason |
| --- | --- | --- |
| **20 Nov local synthetic ATM portfolio demonstration** | **CONDITIONAL GO** | Existing operator live ATM/fraud/persistence checks, focused recovery evidence, post-merge Java and isolated payment Compose CI succeeded. Owner release signoff is separate from authorization to merge PR #6. |
| **Full Spec 09 complete** | **NO GO** | TC-09-013 partial; TC-09-014 open. |
| **Full repository security/checks green** | **NO** | Frontend audit failure remains open under issue #11. |
| **Continuously deployed staging / AWS / production** | **NO GO / not verified** | No independently validated hardened deployment or complete operational acceptance. |

**Owner release decision:** `PENDING` (as of 18 November 2026; NOT a final 20 November signoff). This record **does not impersonate owner signoff**. If the scope and remaining caveats are acceptable, record explicit **GO for local synthetic demo only** with date and reviewed source revision; otherwise state the precise blocker. The PR merge itself is already complete and is not the pending decision.
