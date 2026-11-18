# ATM Fraud Detection Extension — paused reconciliation working note

**Status:** PAUSED, 18 November 2026. This note preserves code/evidence findings for resumption; it is **not a new live acceptance claim**.

**Controlling scope:** ATM Fraud Detection is an **extension of the selected Fraud Rule Engine Service** for the Capitec Software Engineer: Back-End III (Cash Devices) assessment, not a separate project. Core categorized/merchant assessments and ATM trusted-terminal assessments have different rule semantics.

## Implemented ATM fraud policy
- Entry point: SYSTEM-authorized `POST /api/v2/atm/assessments` via `AtmRuleAssessmentController`; trusted terminal, account and customer context comes from payment integration, **not invented MCC or merchant identity**.
- `AtmRuleAssessmentService` requires present, enabled configs for **AMOUNT_THRESHOLD**, **TIME_OF_DAY**, **COUNTRY_BLOCKLIST**. Any triggered rule => `BLOCKED`; all clear => `APPROVED`; missing/disabled/unreadable config, rule failure or invalid result => `UNAVAILABLE`. **ATM-V1 any-trigger-blocks is distinct from general engine weighted scoring.**
- Empty-database defaults (`RuleConfigSeeder`): `threshold=50000` ZAR (greater-than triggers; equality clears), `start-hour=0,end-hour=5` SAST [start,end), `blocked-countries=NG,KP,IR`. These are **seed defaults**, not necessarily current effective DB values. Rule implementations read parameters through `RuleConfigService` / `RuleConfigCache`.
- An initially loaded cached enabled-configuration map is **not a single atomic versioned rule-evaluation snapshot**: shared individual rule implementations re-read cached params/weights. Cache eviction on update exists, but cross-process/while-changing consistency is not proven. Avoid asserting policy-revision-atomic evaluation.

## Implemented governance and evidence
- `SystemChangeProposalService`: pending proposal, role check, separate recorded proposer/approver IDs, validation both proposal and approval, authoritative row-lock configuration baseline, stale/legacy proposal conflict (409), approval update and audit; rejection leaves effective config unchanged. `AtmRuleParameterValidator` enforces exact keys, positive bounded decimal threshold, valid non-wrapping time range, distinct uppercase country codes.
- [PR #15](https://github.com/smtandabuzo/fraud-rule-engine/pull/15) / [CI #762](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44242163199): missing/disabled mandatory ATM configs fail closed.
- [PR #16](https://github.com/smtandabuzo/fraud-rule-engine/pull/16) / [CI #768](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250332453), [#769](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250385151): strict ATM parameter validation.
- [PR #18](https://github.com/smtandabuzo/fraud-rule-engine/pull/18) / [CI #784](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44261497101): stale approval and real PostgreSQL concurrent approval serialized; specific concurrency test 1/1 passed.
- [CI #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767): fraud-service integration 18/18 and payment module 117/117 passed on merged Java source. These tests **do not** prove approved policy changes live through the ATM frontend.
- [20 November milestone evidence](release/2026-11-20-milestone-acceptance.md) records prior operator-observed authenticated synthetic ISO 0200/0210 approval (`00`), blocked-country decline (`05`), unavailable (`91`) and duplicate/conflict protection. It is not a fresh rule-change-before/after proof.

## Material open limits — do not mark complete
1. **True two-person identity assurance:** `CurrentActorContext.currentActor()` accepts request `X-Actor-ID`/roles to attribute actors while underlying role authorization checks API-key identity. Trust boundary and sanitization of actor headers from validated SSO/BFF have not been demonstrated end to end. Backend unit-tested self-approval guard alone does **not** prove unforgeable operator separation.
2. **Frontend/BFF authorization and interface:** Draft [PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19) is unmerged; [issue #14](https://github.com/smtandabuzo/fraud-rule-engine/issues/14) tracks SSO/CSRF/role alignment, ATM-specific effective config display and warning for disabling a mandatory rule.
3. **Live effective-rule-change acceptance:** No verified separate-operator proposal -> approve -> audit -> updated cached config -> *fresh synthetic ATM ISO* decision and unchanged replay. Relevant [TC-ATM-OPS-012](ATM-OPERATIONS-TEST-CASES.md) is OPEN; invalid/rejected/stale negative end-to-end policy checks also open.
4. Frontend full npm dependency audit remains unresolved [issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11). Same-timestamp ABA policy revision hardening remains a design gap.
5. This is a **restricted synthetic ISO 8583 payment integration**, not a proprietary Postilion SDK/NCR/Diebold device implementation, genuine issuer posting, cash dispense, reversal completion or production release.

## Next work on resume
Finalize a concise assessor-facing narrative linking **rules -> effective configuration -> governance -> synthetic ISO decision -> evidence**, update [ATM operations feature register](ATM-OPERATIONS-FEATURE-REGISTER.md) and [test-case catalogue](ATM-OPERATIONS-TEST-CASES.md) only where necessary, then prepare a **small documentation PR**. No new ATM code, no destructive replay/policy changes against the owner's existing lab, and no unsupported claims of freshly executed tests. Reconcile test-case statuses TC-ATM-OPS-001–009 CI VERIFIED, 010 PARTIAL, 011/012 OPEN, 013 PARTIAL, 014 OPEN. Keep payment lifecycle TC-09 separate.

**Evidence provenance:** Findings based on source inspection of `AtmRuleAssessmentService`, the individual three `engine/rules` classes, `RuleConfigService`/`RuleConfigCache`, `SystemChangeProposalService`, `AtmRuleParameterValidator`, `CurrentActorContext` and existing source-traced documentation on `main` on 18 Nov 2026.
