# Spec 07 — Verification Evidence

**Status:** NOT STARTED / NO SPEC 07 CI ACCEPTANCE YET.

## Baseline
- Base: `main` after merged Spec 06 PR #3, merge commit `0d94045d622b31c1716e642b375a702470ceaa42`.
- Branch: `spec/07-iso8583-atm-profile`.
- Existing Spec 06 CI #391 is inherited regression evidence, **not** evidence that Spec 07 protocol functionality exists.

## Evidence log

| Test case | Executable test class/method | Exact commit | CI run URL | Result | Limitation |
| --- | --- | --- | --- | --- | --- |
| TC-07-001–007 | Pending | Pending | Pending | NOT RUN | No protocol implementation yet |

**Closure:** requires exact-head CI, source/test mapping, negative/timeout/security coverage, documented exclusions, reviewer approval and explicit PR merge authorization. No production ISO interoperability claim.

## CI checkpoint — 2026-11-15

- [CI #399](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43645186445): **SUCCESS**, exact branch SHA `281f20a6e3c014deea9e75b2282fa1125bb906d7`. Verifies initial codec and first TC-07-001/002/004 tests under the repository workflow; do not infer independent golden-vector acceptance or production ISO compliance.
- Subsequent streaming TCP frame reader/writer and TC-07-003 / additional TC-07-004 tests were committed **after #399**. They require a fresh exact-head CI run. No socket-level timeout/real network fragmentation claim yet; stream tests are deterministic in-memory.
