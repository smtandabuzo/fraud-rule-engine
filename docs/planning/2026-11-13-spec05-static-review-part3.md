# Spec 05 — Static verification Part 3: schema and failure semantics

**Recorded:** 2026-11-13. **Branch:** `spec/05-transactional-outbox`. **No tests or services started; no application code modified.**

## Verified from branch source
- `fraud-service/src/main/resources/application.yml` defaults to `spring.jpa.hibernate.ddl-auto=${DDL_AUTO:validate}`.
- `docker-compose.yml` explicitly sets `DDL_AUTO: update` for local fraud-service. This is not inherited by standalone Testcontainers.
- `FraudServiceIntegrationTest` creates a fresh PostgreSQL Testcontainer and sets datasource connection properties but does not explicitly set `spring.jpa.hibernate.ddl-auto` or initialize schema. Absent external overrides, Spring startup may fail on missing tables. **Not runtime confirmed.**
- `FraudEvaluationRepositoryTest` likewise starts PostgreSQL with `@DataJpaTest`; its effective DDL mode depends on slice configuration and external properties. Inspect separately; do not assume it fails.
- `FraudServiceApplication` uses `@EnableScheduling`. The outbox worker is an unconditional `@Component` with `@Scheduled(fixedDelayString = "${fraud.outbox.poll-ms:1000}")`.
- `FraudEvaluationOutboxWorker` uses a `TransactionTemplate` surrounding `lockDue`, Kafka `send(...).get(timeout)`, and `markPublished` / `scheduleRetry`. It holds DB row locks through Kafka ack wait. Default batch size 10, ack timeout 10 seconds: sequential timeouts could hold a transaction for roughly 100 seconds, excluding overhead. This is an estimate, **not measured**.
- Kafka acknowledgement followed by DB rollback/crash can result in duplicate publication; downstream idempotency is required.
- `FraudEvaluationOutboxRepository.lockDue` uses PostgreSQL `FOR UPDATE SKIP LOCKED`. Worker concurrency and restart behaviour still require active testing.

## Prioritized proposed fixes, not implemented
1. **P0:** In isolated full-context integration tests, explicitly configure disposable PostgreSQL schema creation (`create-drop` or deterministic SQL initialization). Keep default `validate` for deployed environments.
2. **P0:** Isolate scheduled worker from unrelated tests via explicit worker enable property / test-specific bean exclusion; enable only in outbox-specific tests.
3. **P0:** Repair `FraudEvaluationServiceTest` to mock and verify `FraudEvaluationOutboxRepository`, not the legacy direct publisher.
4. **P0:** Add transaction commit/rollback, concurrent duplicate, Kafka failure/recovery and worker idempotency tests.
5. **P1:** Keep lock-through-ack for first measured baseline; consider short leased claims only if reliability/throughput evidence justifies complexity.
6. **P1:** Verify actual PostgreSQL unique constraints and CI environment settings.

## Explicit limits
- No CI or Maven execution evidence; no test pass/fail assertions.
- No complete branch-wide active caller search for legacy direct publisher yet.
- No application code changes or PR merges authorized.
