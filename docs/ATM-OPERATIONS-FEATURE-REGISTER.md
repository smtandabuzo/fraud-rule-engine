# ATM Fraud Operations — Implemented Feature & Verification Register

**Assessor presentation:** [ATM Fraud Detection Extension — rules, effective configuration, governance and evidence](ATM-FRAUD-DETECTION-ASSESSOR-GUIDE.md). ATM fraud detection is an extension of the core Fraud Rule Engine, not a separate project. Rule weights in the general engine are not the ATM-V1 any-trigger-blocks decision threshold. The guide documents the non-atomic per-assessment policy snapshot limit and the unverified trusted SSO actor boundary; these are not resolved by PRs #15/#16/#18.

**Updated:** 18 November 2026. **Source:** merged GitHub PRs in `smtandabuzo/fraud-rule-engine`. This register distinguishes **implemented and Java-CI-verified** changes from end-to-end ATM operations acceptance, which is still **OPEN** in [issue #14](https://github.com/smtandabuzo/fraud-rule-engine/issues/14).

## Post-merge feature entries

| Feature | Merged PR / immutable main commit | Implemented behavior | Verified evidence | Limits / follow-up |
| --- | --- | --- | --- | --- |
| ATM mandatory rule-config fail-closed | [#15](https://github.com/smtandabuzo/fraud-rule-engine/pull/15) — `35dd9bfc7e1088f939717a4f55a3aa50ac403a66` | ATM V2 requires existing **enabled** configurations for `AMOUNT_THRESHOLD`, `TIME_OF_DAY` and `COUNTRY_BLOCKLIST` prior to rule evaluation. Missing/disabled/unreadable config → `UNAVAILABLE`; never fallback to implicit general-rule `isEnabled=true` for missing config. | [CI #762](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44242163199): Java Build/Test/Coverage **SUCCESS** on PR source `9e6414eb3760c3d52b63ee005e721a79a89553c8`. Includes missing-config negative tests. | No ATM UI governance, permission alignment or effective post-approval decision proof included. |
| Strict ATM rule-change parameter validation | [#16](https://github.com/smtandabuzo/fraud-rule-engine/pull/16) — `371d15fb72d1dd8e16fa952b0e93d791b53f81e1` | On **proposal creation and approval**, enforce exact parameter sets: positive `AMOUNT_THRESHOLD.threshold` (decimal ZAR, <=2 dp, bounded by ISO minor amount), `TIME_OF_DAY` start/end hours (SAST, non-wrapping start < end), `COUNTRY_BLOCKLIST` non-empty comma-separated uppercase two-letter distinct tokens. Malformed or legacy pending proposals rejected without applying a change. General/merchant rules unaffected. | [CI #768](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250332453) and [#769](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250385151): Java Build/Test/Coverage **SUCCESS** on PR source `53f31a49e446ab6868139cfee276e7491e84486a`. | Does **not** implement stale-proposal version checks, SSO role/BFF alignment, UI warnings or a live rule-change → ATM transaction test. |

| Stale ATM rule-change approval protection | [#18](https://github.com/smtandabuzo/fraud-rule-engine/pull/18) — `39c7a57a414fbd1a87d712ec6317f248cb903a4c` | Captures fingerprint of authoritative ATM rule configuration under DB lock when proposed; serializes approvals on the rule row, rejects stale/legacy-baseline proposals with HTTP 409 and no approval mutation/audit. Existing legacy ATM proposals require rejection/resubmission. | [CI #784](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44261497101) Java SUCCESS at `cd79d6ae455afe059af286a2e39429619fee894c`; Surefire explicitly reports `AtmStaleProposalConcurrencyIntegrationTest` 1 run, 0 failed, 0 errors, 0 skipped; changes after the tested commit were documentation-only. | **TC-ATM-OPS-009 CI VERIFIED**, not operator verified. Timestamp-based ABA risk, actual UI/BFF/SSO acceptance, and live post-approval ATM policy results still open. |

**Evidence precision:** The listed tests passed on the identified application-code source commits; for PR #18, later commits before merge modified documentation only. The squash merge commits identify the accepted code changes; separate post-merge CI is not claimed here. Frontend and Terraform CI jobs on these Java-only runs were SKIPPED, not passed. The separate inherited frontend full-audit issue remains [#11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11).

## Test case traceability

The dedicated [ATM operations test-case and evidence catalogue](ATM-OPERATIONS-TEST-CASES.md) maps PR #15 to **TC-ATM-OPS-001–002**, PR #16 to **TC-ATM-OPS-003–007**, PR #18 to **TC-ATM-OPS-009**, and remaining integration/governance work to **TC-ATM-OPS-008, 010–014**. It distinguishes exact-head Java CI success from real UI/BFF and operator acceptance. Future rule-governance PRs must link their test-case IDs, record applicable CI/operator outcomes, and update the catalogue alongside this register.

## Remaining ATM operations acceptance — not implemented by these merges

1. **Stale/competing proposal protection follow-up:** backend PostgreSQL concurrency gate merged in PR #18; evaluate same-timestamp ABA / dedicated monotonic revision and verify actual operator access paths.
2. **Frontend/BFF/backend permission alignment:** enforce actual allowed proposer/approver roles at each boundary, including CSRF and independent approver; do not expose SYSTEM ATM assessment credentials through the browser.
3. **ATM-focused UI:** expose effective ATM configurations and status, domain-specific parameter labels/validation and a clear warning that disabling a required rule makes ATM assessment `UNAVAILABLE`. Do not imply that weighted scoring determines ATM outcomes.
4. **Integrated acceptance:** controlled rule proposal → distinct-user approval → audit → cache-visible effective configuration → new synthetic ATM ISO decision. Verify invalid, stale and rejected requests do not alter effective rules.
5. **Frontend dependency security:** track the existing full `npm audit` red result under [#11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11); do not silently dismiss it.

See [issue #14](https://github.com/smtandabuzo/fraud-rule-engine/issues/14) for acceptance criteria, and [current implementation status](../CURRENT-IMPLEMENTATION-STATUS.md) for the wider synthetic ATM application.

## Update rule after each future merged feature PR

Add one row stating: **PR and squash-merge SHA**, **user-visible or engineering behavior**, **the exact verified CI/operator evidence and source revision**, and **remaining limitations**. Add or reconcile corresponding **TC-ATM-OPS test-case IDs** and pass/partial/open statuses in the [test-case catalogue](ATM-OPERATIONS-TEST-CASES.md) on every merge. Do not record a test as passed merely because a PR merged. Keep this register separate from the [20 November local synthetic demo acceptance](release/2026-11-20-milestone-acceptance.md); the latter is not automatically changed by later ATM operations features.
