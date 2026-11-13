# Spec 05 implementation checkpoint — 2026-11-13

Branch: `spec/05-transactional-outbox`. Canonical scope: [Spec 05](../specs/05-transactional-outbox.md); consult [Part 3 static review](2026-11-13-spec05-static-review-part3.md) and earlier planning records before changing design.

## Commits in this implementation increment
- `41d7dea4027131b205c1f796533c2fb2f7d4dfb3`: align `FraudEvaluationServiceTest` with outbox persistence, remove legacy publisher expectations.
- `30aa75ae9858aa0d1e988e6e636c48f6af44f961`: conditionally register scheduled outbox worker using `fraud.outbox.enabled` (default enabled).
- `9672bf5cbf4d40831d0d0ad827bb7f060b2feef8`: disable worker and enable `create-drop` schema generation in disposable full-context integration test; remove legacy publisher mock.
- `2c37ab7e15ed50c634c5fdcfe23d87087335803c`: add entity-level tests for PENDING, retry and PUBLISHED transitions.

## Decisions and boundaries
- Default worker enablement remains true, preserving local runtime behaviour; test-specific override false.
- Hibernate schema generation is changed **only in the disposable integration test**, not application production defaults.
- The older direct publisher remains in place pending branch-wide caller review.
- No application services, PostgreSQL, Kafka, Podman containers, Maven tests, CI runs or PR merges were started or performed in this increment.
- These commits are **not verification evidence**. Runtime correctness, build compatibility and JaCoCo >=80% gate remain unproven.

## Next required verification (needs separate active-test approval)
1. Review exact branch diff and static compile risks.
2. Run targeted unit tests and `FraudServiceIntegrationTest` in an approved environment; capture results and errors.
3. Implement dedicated PostgreSQL/Kafka tests for atomic commit/rollback, unique constraints under concurrency, retry/recovery and duplicate-delivery semantics.
4. Run full Maven verify and CI, document results with run IDs, and only then update Spec 05 acceptance checkboxes.

## Future scope
Specs 06–09 (channel-aware ATM fraud, ISO 8583 profile, simulator, payment lifecycle) remain separate; no ATM or proprietary payment integration is claimed in Spec 05.
