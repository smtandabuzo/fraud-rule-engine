# Spec 05 — Resumed static verification findings

**Recorded:** 2026-11-13  
**Branch:** `spec/05-transactional-outbox`  
**Status:** Read-only source inspection. No Maven execution, containers, application modifications or PR merges.

## Source-confirmed findings

### Test drift — high priority
- `FraudEvaluationService` now depends on `FraudEvaluationOutboxRepository` and persists a new `FraudEvaluationOutboxEntity` inside the evaluation transaction; it no longer calls `FraudEvaluationEventPublisher.publish`.
- `fraud-service/src/test/java/com/fraudengine/domain/service/FraudEvaluationServiceTest.java` still mocks `FraudEvaluationEventPublisher`, does not mock `FraudEvaluationOutboxRepository`, and verifies `eventPublisher.publish` on success. Its Mockito `@InjectMocks` construction and publication assertion are stale. **Likely failing test; not executed.**
- Required repair (after explicit code approval): mock the outbox repository, verify its save, verify no outbox save on duplicate, and add tests for rollback/transactionality in PostgreSQL.

### Database constraints
- `FraudEvaluationEntity.transactionId` has `@Column(unique = true)`.
- `FraudEvaluationOutboxEntity` declares unique constraint on `evaluation_id`.
- JPA metadata indicates intended uniqueness, but deployed PostgreSQL DDL is **not verified**.
- `existsByTransactionId` is only a pre-check; concurrent duplicate requests must rely on the DB uniqueness constraint and be translated to an intentional conflict response.

### Integration-test coverage
- `FraudServiceIntegrationTest` uses Testcontainers PostgreSQL and Redis; Kafka bootstrap is intentionally unreachable. It tests startup, authenticated assessment, missing API key, and sequential duplicate response.
- It mocks `FraudEvaluationEventPublisher` (legacy direct publisher), **not** the outbox worker's `KafkaTemplate`. With scheduling enabled, the outbox worker may attempt Kafka publication during the test. Review scheduling/test isolation before running.
- No outbox-specific atomicity, recovery, concurrent-worker, ack-ambiguity or broker integration tests were established in the files reviewed.
- `FraudEvaluationCompletedBrokerVerificationTest` is Pact contract verification gated by `PACT_BROKER_VERIFY=true`; it builds sample event payloads but does not demonstrate committed evaluation -> outbox -> Kafka publication.

### Publisher path
- Current `FraudEvaluationService` source contains no direct publisher invocation.
- Legacy `FraudEvaluationEventPublisher` remains a Spring component with `publish()`.
- Search results include old test references and documentation. **Repository-wide absence of other active callers is not yet proven**; inspect remaining branch-specific callers before removal.

### Worker concerns from prior review
- `FraudEvaluationOutboxWorker` waits for Kafka acknowledgement inside a DB transaction holding `FOR UPDATE SKIP LOCKED` locks. Potential prolonged locks/connection usage under broker failure.
- Kafka ack followed by DB rollback/crash allows replay; semantics are at least once, not end-to-end exactly once.
- Outbox retry and concurrent worker behaviour require runtime evidence.

## Verification gate status

| Gate | Status |
|---|---|
| Core evaluation/outbox source inspected | Done (static) |
| JPA uniqueness declarations inspected | Done (static) |
| Deployed PostgreSQL uniqueness verified | Pending |
| Existing service unit test aligned to outbox | **Gap identified** |
| Existing integration tests assessed | Partial; gaps identified |
| All direct publisher call sites exhaustively inspected on branch | Pending |
| Transaction atomicity tests executed | Not started |
| Kafka failure/recovery tests executed | Not started |
| Concurrent worker and duplicate tests executed | Not started |
| Maven verify / CI evidence | Not started |

## Next read-only actions
1. Inspect all branch-specific call sites and tests for `FraudEvaluationEventPublisher`.
2. Inspect test Maven configuration, scheduling controls, outbox configuration and repository tests.
3. Prepare exact unit/integration test changes as a reviewable patch proposal **without writing application code**.
4. Request approval before implementation or active test execution.

## Scope guardrails
- Preserve existing Spec 04 PR; do not merge.
- Do not start or alter local Podman resources.
- Do not claim tests pass without evidence.
- Documentation-only checkpoints are authorized by user's prior request to preserve progress on GitHub.
