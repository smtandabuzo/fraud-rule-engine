# ATM Fraud Detection Extension — assessor walkthrough and evidence map

**Status:** Assessor-facing reconciliation, 18 November 2026. **Repository:** `smtandabuzo/fraud-rule-engine`. This guide consolidates existing code and tests; **it does not claim new live ATM execution**.

## What the extension demonstrates

The selected Software Engineer III take-home remains the **Fraud Rule Engine Service**: categorized transaction input, configurable rules, persistence, and authorized retrieval. Its **ATM Fraud Detection Extension** applies fraud controls to a separate, restricted synthetic ISO 8583 transaction path relevant to the Capitec Cash Devices role. The ATM capability is **part of the fraud-engine solution**, not an unrelated standalone product.

```text
Synthetic ATM request (ISO 0200, loopback)
   → trusted payment adapter resolves terminal/account/customer context
   → API gateway → SYSTEM-protected POST /api/v2/atm/assessments
   → ATM-V1: three mandatory configured fraud rules
       ├─ any rule triggered   → BLOCKED
       ├─ all three clear     → APPROVED
       └─ config/rule failure → UNAVAILABLE (fail closed)
   → separate simulated issuer decision + durable payment authorization
   → synthetic ISO 0210 (for example 00 approved, 05 declined, 91 unavailable)
```

**Do not equate** the fraud verdict with the issuer decision: the payment flow records them separately. The response examples are from the documented local synthetic demonstration, not a guarantee that every policy verdict maps to one universal ISO response code. No real issuer, funds movement, hardware cash dispense or certified switch integration exists.

**Boundary between two fraud paths:** The regular `FraudRuleEngine` evaluates categorized/MCC transactions and aggregates configured rule **weights/scores**. ATM-V1 directly evaluates the subset of existing `FraudRule` implementations and uses **any-trigger-blocks**, irrespective of weight. It constructs an ephemeral domain transaction **without inventing merchant ID, MCC or IP address**. No claim is made that the ATM path evaluates the general MCC/merchant rule set.

## Mandatory rules and effective configuration

| ATM rule | Empty-database seed | Current rule semantics | Proof and limits |
| --- | --- | --- | --- |
| `AMOUNT_THRESHOLD` | `threshold=50000` ZAR | Trigger if amount in ZAR **strictly exceeds** threshold; amount equals threshold clears. Synthetic `amountMinor` is converted to major units for evaluation. | `AtmRuleAssessmentServiceTest.atmRealAmountRuleBlocksAboveConfiguredThresholdButNotAtThreshold`; Java [CI #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767). |
| `TIME_OF_DAY` | `start-hour=0`, `end-hour=5` | Trigger when the event occurs within the half-open range **[00:00, 05:00)** in **Africa/Johannesburg** time. Overnight ranges are not supported by the current validator. | `TimeOfDayRuleTest`, `AtmRuleParameterValidatorTest`; Java CI #768/#769 and #800. |
| `COUNTRY_BLOCKLIST` | `blocked-countries=NG,KP,IR` | Trigger if the independently trusted ATM terminal country is in the configured list. | `CountryBlocklistRuleTest`, `AtmRuleParameterValidatorTest`, prior operator-observed blocked-country ISO `0210/05`. |

**Seed defaults are not live effective values.** `RuleConfigSeeder` inserts defaults only when the DB rule row does not already exist. An assessor can inspect current values through **RISK_MANAGER/ADMIN-protected** `GET /api/v1/rules/configs` or `GET /api/v1/rules/{ruleName}/config` with an already registered credential. Do not print API keys or assert that the active development database still has seed defaults.

**Fail-closed gate:** `AtmRuleAssessmentService` requires one implementation and an **existing, enabled configuration** for each mandatory rule. Missing, disabled or unreadable configuration—or an evaluation exception/invalid result—returns `UNAVAILABLE`, never silent approval. The ATM service returns `policyVersion=ATM-V1`; that label is a **policy-family identifier**, not a cryptographic or monotonic fingerprint of the exact effective rule revision.

**Consistency qualification:** The service initially loads configured enablement in one cached map; the shared rule implementations subsequently read parameters and weights through `RuleConfigService`/`RuleConfigCache`. `RuleConfigService.update` evicts `rule-configs` in the local cache, but **no cross-process invalidation, atomic per-assessment snapshot or version-pinned decision proof** is established. A rule change concurrent with evaluation may not have one provable revision across all three rules. Treat this as production-hardening work.

## Rule-change workflow — what is actually implemented

| Stage | Actual backend behavior | Acceptance boundary |
| --- | --- | --- |
| **1. View** | `GET /api/v1/rules/configs` lists enabled state, weight, parameter map and update timestamp; role restricted. | General config API exists; a dedicated ATM-centric effective-policy UI is **OPEN** (TC-ATM-OPS-011). |
| **2. Propose** | RISK_MANAGER/ADMIN creates a pending change through `POST /api/v1/rules/{ruleName}/proposals` or `PUT /api/v1/rules/{ruleName}/config`. For ATM rules, backend captures authoritative configuration baseline under DB row lock; change is **not effective yet**. | Maker/checker back-end exists; an arbitrary caller cannot be assumed to represent a verified distinct SSO human. |
| **3. Validate** | `AtmRuleParameterValidator` enforces exact keys and bounded formats on **proposal** and again on **approval**; invalid values get HTTP 400. | Decimal amount, non-wrapping hour range and unique uppercase country tokens are constrained; no fabricated rule parameter compatibility. |
| **4. Approve/reject** | `POST /api/v1/proposals/{id}/approve` checks different recorded proposer/approver IDs, locks proposal/config, rejects stale or legacy ATM baseline with HTTP 409, updates config and records audit on success. `.../reject` rejects without activation and audits it. | Java tests verify backend transitions; **end-to-end trusted operator identity** and post-approval live ATM decision change remain OPEN. |
| **5. Apply** | Approved config persists in PostgreSQL; service invalidates local rule cache and future assessments read current configuration. | This does **not** prove immediate cross-node visibility or a full UI→BFF→approval→fresh ISO assessment chain; TC-ATM-OPS-012 still OPEN. |
| **6. Preserve past** | Payment authorization identity/replay safeguards protect previously persisted outcomes in the synthetic local payment demonstration. | Existing idempotency/recovery tests do **not** replace a before/after approved-rule-change replay acceptance. |

**Actor trust boundary:** `CurrentActorContext.requireAnyRole` verifies the authenticated API-key role, but `currentActor()` accepts request `X-Actor-ID` and `X-Actor-Roles` values to attribute a proposer or approver. The code rejects **matching recorded IDs**, but absent a proven, trusted gateway/BFF identity assertion this is **not production-grade proof of independent humans**. Require trustworthy SSO subject propagation and refusal/stripping of externally supplied identity headers before claiming end-to-end four-eyes enforcement.

## Exact evidence map — CI, operator observation and open gates

| Test IDs | Demonstrated scope | Evidence | Status |
| --- | --- | --- | --- |
| **TC-ATM-OPS-001–002** | Required rule configs fail closed; valid three-rule policy approves or blocks without merchant/MCC fabrication. | [PR #15](https://github.com/smtandabuzo/fraud-rule-engine/pull/15); [CI #762](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44242163199); `AtmRuleAssessmentServiceTest`. | **CI VERIFIED** |
| **TC-ATM-OPS-003–007** | Strict amount/time/country values; invalid proposed and legacy pending changes cannot become approved effective settings. | [PR #16](https://github.com/smtandabuzo/fraud-rule-engine/pull/16); [CI #768](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250332453), [#769](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250385151). | **CI VERIFIED** |
| **TC-ATM-OPS-008** | Backend approval denies recorded self-approval; audited approval/rejection transitions. | `SystemChangeProposalServiceTest`, [general maker/checker spec](specs/02-dual-control-audit.md). | **PARTIAL** — trusted SSO actor chain not proven |
| **TC-ATM-OPS-009** | Same-rule stale/competing ATM approvals serialize and reject outdated proposal. | [PR #18](https://github.com/smtandabuzo/fraud-rule-engine/pull/18); [CI #784](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44261497101); `AtmStaleProposalConcurrencyIntegrationTest` **1/1** real PostgreSQL execution. | **CI VERIFIED** — UI/operator OPEN |
| **TC-ATM-OPS-010** | BFF permissions, CSRF and SSO role mapping. | [Draft PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19), not merged; generic frontend checks only. | **PARTIAL / OPEN** |
| **TC-ATM-OPS-011–012** | ATM-focused effective policy UI; approved change demonstrated changing a **new synthetic ATM ISO decision** and audit/cache evidence. | [Issue #14](https://github.com/smtandabuzo/fraud-rule-engine/issues/14). | **OPEN** |
| **TC-ATM-OPS-013** | Rejected/invalid/stale proposals cannot alter live effective policy. | Backend stale-proposal negative tests; live BFF/ISO chain not done. | **PARTIAL** |
| **TC-ATM-OPS-014** | Full frontend audit security gate. | [Issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11). | **OPEN / audit finding** |
| **TC-09 payment cases** | Prior actual synthetic ISO approval `0210/00`, blocked `0210/05`, unavailable `0210/91`, replay/conflict and partial reversal/restart. | [20 Nov local demo acceptance](release/2026-11-20-milestone-acceptance.md), [Spec 09 evidence ledger](specs/09-payment-lifecycle-test-evidence.md), [CI #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767) payment tests **117/117**. | **Narrow operator/CI VERIFIED**; full reversal **PARTIAL** |

**Evidence categories are not interchangeable.** CI #800 verifies the merged Java fraud/payment test suites (**fraud integration 18/18**, **payment module 117/117**), not real browser SSO governance nor a newly approved threshold visibly changing a later ATM decision. Do not assert maker/checker UI completion merely because backend code exists.

## A reproducible assessor walkthrough (non-destructive)

An assessor may **read** `GET /api/v1/rules/configs` with an authorized, noncommitted RISK_MANAGER or ADMIN credential; inspect the three real DB-backed rules, then use the [prior dated synthetic ATM evidence](release/2026-11-20-milestone-acceptance.md) to explain the observed `APPROVED / BLOCKED / UNAVAILABLE` paths. For fresh core fraud bootstrap and a categorized REST POST→persist→GET smoke, follow the [assessment README](../README.md) and the [isolated fresh-runner CI](../.github/workflows/assessor-fresh-bootstrap.yml). Those core checks do **not** independently exercise an ATM-approved-rule-change scenario.

Do **not** mutate existing operator rule configuration, reset credentials, wipe volumes or reuse previously persisted ATM RRNs to force a different outcome. A controlled **future** live rule-change acceptance must run only on disposable synthetic data, provision **two independently verified actors**, capture before/after config and immutable audit, approve a proposed value once, issue a **new** transaction/RRN, compare the ISO/ATM fraud decision, and verify old payment replay remains unchanged. A rejected/stale/invalid proposal should have no effect. The proposed procedure is **not** a recorded PASS.

## Disposition and next focused work

**Assessor narrative: READY WITH DISCLOSED LIMITATIONS.** Backend ATM fraud rules, governance safeguards, PostgreSQL concurrency tests and earlier real synthetic ISO outcomes provide evidence of an ATM-relevant fraud-rule extension. **ATM rule-change operations end-to-end: NOT ACCEPTED** until TC-ATM-OPS-010–013 are completed at the actual BFF/SSO/ATM boundary and the frontend security finding is addressed or formally dispositioned.

**Small next PR sequence (separate from this documentation PR):** (1) review and resolve draft #19 BFF/role alignment without weakening backend authorization; (2) ATM-focused effective-configuration UI with warnings; (3) independently trusted two-actor approval and new-ISO-decision acceptance on disposable infrastructure, with regression evidence; (4) separately address audit and policy-revision atomicity/hardening. Do not implement unrelated ATM device/issuer capabilities for this assessment.

**Strict scope disclaimer:** Synthetic ISO 8583 only. No proprietary Postilion SDK, NCR NDC/Diebold 912 protocol, real funds movement, physical dispensing, settled reversal or production compliance certification.

**Primary code reviewed:** `AtmRuleAssessmentController`, `AtmRuleAssessmentService`, `engine/rules/{AmountThresholdRule,TimeOfDayRule,CountryBlocklistRule}`, `RuleConfigSeeder`, `RuleConfigCache`, `RuleConfigService`, `SystemChangeProposalService`, `AtmRuleParameterValidator`, `AtmRuleConfigBaseline`, `CurrentActorContext`, `FraudRuleController`, `SystemChangeProposalController`. Follow [ATM operations test cases](ATM-OPERATIONS-TEST-CASES.md) and [feature register](ATM-OPERATIONS-FEATURE-REGISTER.md) for test-specific traceability.
