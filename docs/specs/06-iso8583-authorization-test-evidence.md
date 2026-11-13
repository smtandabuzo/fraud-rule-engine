# Spec 06 — Verification evidence register

Related: [Test cases](06-iso8583-authorization-test-cases.md) · [Specification](06-iso8583-authorization.md) · [Closure gate](SPEC-CLOSURE-GATE.md).

**Status: OPEN — evidence reconciliation required.** A successful CI workflow is not proof that every acceptance criterion is covered.

| CI run | Tested commit | Observed workflow outcome | Scope/limitations |
| --- | --- | --- | --- |
| [#195](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43421737455) | Historical increment | PASS as recorded in specification | Domain model, policy and mocked adapter; no REST or persisted replay proof |
| [#205](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43424438571) | `2a195018cb974667ca2481597a0178398c80b88e` | PASS (GitHub Actions) | Does not verify later PostgreSQL tests |
| [#207](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43425635493) | `4d01525b81a03da793deb111eb9a37b41cdc6f8e` | PASS (GitHub Actions) | Predates subsequent concurrency increment |
| [#208](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43426501321) | `7a8051ddff8024e31ff1db6336d177c3518afc74` | PASS (GitHub Actions) | Exact per-test evidence not yet reconciled |
| [#209](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43426538131) | `5aa59ea8aa44f494e34b2ea118e2aeb4d963791c` | PASS (GitHub Actions) | Latest observed pre-documentation code head; inspect job summaries/artifacts for exact test counts and skips |

## Known limitations and required verification

- No implemented REST endpoint/contract or full ATM/ISO wire integration.
- No actual funds reservation/debit or production issuer connectivity.
- Production DDL exists as review-only SQL and has not been deployed.
- Process crash/restart, STAN reuse/retention, full concurrency edge cases and operational failure policies remain unverified or undecided.
- The new closure-policy/documentation commits postdate CI #209. Obtain a new green run for the actual target head and reconcile exact test results before closure.

Do not infer production readiness, exactly-once effects or complete ISO 8583 compatibility from these CI results.

## CI #209 job and artifact inspection — 2026-11-13

GitHub Actions API confirms all four jobs **success**: Build, Test & Coverage; Mutation Testing (PIT); Frontend Build & Tests; Terraform Format & Validate. Available (not expired at inspection): `surefire-reports`, `jacoco-report`, `pact-contracts`, `pit-mutation-report`. **The individual Surefire XML contents were not downloaded or inspected**, so test-by-test PASS counts and skips remain to be reconciled. This is workflow-level evidence, not per-scenario certification.

Current documentation branch has advanced beyond the code SHA tested by #209. A new head-commit CI result is required before closing the specification. No live REST contract or crash-recovery evidence has been established.

## New negative concurrency test — awaiting verification

Commit `5a73484f486d623f87ecd474a9e9d77527c4ef15` adds `simultaneousConflictingAuthorizationsRejectCollisionWithoutDuplicateEffects` against PostgreSQL Testcontainers. **Not yet CI verified**. Record the first CI run on this commit or a descendant, exact per-test result, and any failures before marking PASS. Earlier CI #209 cannot verify this test.
