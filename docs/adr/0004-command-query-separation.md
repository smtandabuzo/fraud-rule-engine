# ADR-0004: Separate FraudEvaluationService (commands) from FraudEvaluationQueryService (queries)

**Status:** Accepted  
**Date:** 2026-07-22

## Context

`FraudEvaluationService` originally handled both writes (evaluate a transaction, persist the entity, publish the Kafka event, record metrics) and reads (find by ID with scope enforcement, paginated list with filters). This created two problems:

1. **Dependency coupling.** The write path needs `FraudRuleEngine`, `FraudEvaluationRepository`, `FraudEvaluationMapper`, `FraudEvaluationEventPublisher`, and `FraudMetrics`. The read path needs only `FraudEvaluationRepository`. A controller test for any read endpoint had to mock all five write-path dependencies even when the test exercised none of them.

2. **Transaction semantics.** The write path holds a read-write transaction for the full evaluation (rule execution, DB insert, event publish prep). The read path only needs `readOnly = true`. Mixing both responsibilities in one class made it easy to accidentally inherit the wrong transaction boundary.

## Decision

Split into two services:

- **`FraudEvaluationService`** — command side. Single public method: `evaluate(TransactionAssessmentRequest, Set<String>)`. Owns the write transaction, rule engine invocation, persistence, event publishing, and metrics recording.
- **`FraudEvaluationQueryService`** — query side. Public methods: `findById(UUID, Set<String>)` and `findAll(String, String, Pageable, Set<String>)`. Both are `@Transactional(readOnly = true)`. Depends only on `FraudEvaluationRepository`.

`FraudEvaluationController` injects both services. Each controller endpoint delegates to the appropriate service.

## Alternatives Considered

| Option | Reason rejected |
|---|---|
| Keep combined service | Leaves dependency coupling and transaction semantics problem in place |
| Full CQRS with separate read model | Appropriate at larger scale with high read/write ratio; introduces eventual consistency and a separate read store — unjustified complexity for the current domain size |
| Repository-only reads in the controller | Pushes scope-enforcement logic (customer ID filtering) into the controller layer, violating the layering rule that business logic lives in the domain layer |

## Consequences

**Positive**
- `FraudEvaluationServiceTest` reduced to two tests (evaluate happy path, duplicate transaction); all query tests moved to `FraudEvaluationQueryServiceTest` with the correct dependency set.
- `FraudEvaluationControllerTest` mocks are smaller and targeted; read-endpoint tests no longer require mocking write-path dependencies.
- `@Transactional(readOnly = true)` is enforced structurally — a developer adding a write operation to `FraudEvaluationQueryService` would be adding it to the wrong class.

**Negative**
- `FraudEvaluationController` now has two injected service dependencies instead of one; the constructor is slightly larger.
- The split is CQS, not full CQRS — commands and queries share the same underlying database and entity model. If read load grows significantly, the natural next step is a dedicated read replica or a separate read model, not further splitting this class.
