# Spec 05 — Static verification Part 2: test configuration and publication paths

**Recorded:** 2026-11-13  
**Branch:** `spec/05-transactional-outbox`  
**Scope:** Read-only source inspection. No Maven, containers, code changes or PR merges.

## Confirmed from branch-specific files

1. `FraudServiceApplication` declares `@EnableScheduling`. `FraudEvaluationOutboxWorker.publishDue()` is `@Scheduled` with default 1000ms poll delay; there is no conditional bean/property gate in the worker class.
2. `FraudServiceIntegrationTest` uses PostgreSQL and Redis Testcontainers, configures Kafka to unreachable localhost:9999, and mocks **legacy** `FraudEvaluationEventPublisher`. It does **not** mock `KafkaTemplate` or disable scheduling. The outbox worker can therefore attempt background publication of rows committed by this test; actual runtime effects not verified.
3. `FraudEvaluationServiceTest` mocks legacy publisher and asserts direct publication, despite service now saving `FraudEvaluationOutboxEntity`. It lacks the required outbox repository mock. Repair required before expecting the suite to pass.
4. `FraudEvaluationCompletedContractTest` constructs an event directly in a Pact roundtrip test, and `FraudEvaluationCompletedBrokerVerificationTest` builds sample messages. These are **contract** tests, not committed-evaluation → outbox → Kafka integration evidence. Preserve them, but add a worker-specific test.
5. `FraudEvaluationRepositoryTest` uses PostgreSQL Testcontainers and covers read/query behaviour; no unique-constraint race test or outbox repository test was observed in the inspected class.
6. `FraudEvaluationEntity.transactionId` declares `unique=true`, and outbox entity declares unique `evaluation_id`. Runtime PostgreSQL schema and concurrent request outcomes remain unverified.
7. `fraud-service/src/main/resources/application.yml` uses `spring.jpa.hibernate.ddl-auto: ${DDL_AUTO:validate}` by default. Integration tests override datasource but do not explicitly set DDL mode in their class; check test setup/environment and schema bootstrap before running. Do not assume tables exist or JPA creates them.
8. `fraud-service/pom.xml` includes JUnit/Spring Test, Spring Kafka Test, PostgreSQL/Kafka Testcontainers, Pact, JaCoCo with >=80% line coverage gate. `.github/workflows/ci.yml` runs Maven verify on push/PR targeting main; no run was initiated or result retrieved.
9. GitHub code search indexes default branch. It cannot conclusively prove there are no additional active direct publisher callers on `spec/05-transactional-outbox`. Current branch's `FraudEvaluationService` has no such call; exhaustive branch search remains open.

## Prioritized proposed test changes (not implemented)

**P0 — isolate and repair existing tests**
- Add a worker-enabled configuration/property gate (or test-specific scheduling exclusion) and disable worker in unrelated integration tests.
- Replace stale legacy publisher mock in `FraudEvaluationServiceTest` with `FraudEvaluationOutboxRepository`; assert committed intent to publish and duplicate no-write behaviour.
- Explicitly provide a known PostgreSQL schema lifecycle in integration tests; use `create-drop` only in isolated disposable Testcontainers or a test SQL initializer, never production.

**P0 — dedicated outbox verification**
- Test service transaction commit and forced rollback against PostgreSQL.
- Test actual unique constraints and concurrent same-transaction requests.
- Test `FraudEvaluationOutboxRepository.lockDue` with multiple transactions/workers.
- Test worker Kafka send success, timeout, failure, retry schedule and interruption.
- Test with real Kafka Testcontainer for unavailable/recovered broker and authentic Avro payload.
- Test ack-then-DB-rollback duplicate possibility; downstream dedup contract.

**P1 — operational hardening**
- Decide lock-through-ack vs durable lease claim; document impact on DB connections, throughput and recovery.
- Add pending age, attempts and backlog observability without high-cardinality labels.
- Update misleading Pact test names/comments referring to legacy publisher, without changing contract payload.

## Open static questions
- Exhaustively inspect branch tree for direct publisher calls (GitHub search is default-branch indexed).
- Inspect complete CI/test schema provisioning, container bootstrap and local environment scripts.
- Determine if `@Scheduled` is disabled in any inherited test configuration not inspected here.
- Review outbox repository tests and scheduled worker tests if present under non-obvious names.

## Approval boundary
This is a planning checkpoint only. No application code or tests executed; no PR merges. Obtain explicit user approval before modifying application/test code or starting services.
