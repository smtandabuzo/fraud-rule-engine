# ADR-0003: Append-only FraudEvaluationEntity with Hibernate @Immutable

**Status:** Accepted  
**Date:** 2026-07-16

## Context

A fraud evaluation is a compliance and audit artefact: it records that at a specific moment, given a specific transaction, the rule engine produced a specific decision with a specific risk score and specific rule results. Regulators and internal audit functions depend on this record being immutable after creation — a record that can be retroactively updated is not a trustworthy audit trail.

At the application layer, JPA's default behaviour allows any managed entity to be dirtied and flushed as an UPDATE. An accidental assignment to a field of a loaded `FraudEvaluationEntity` (e.g., during a mapper misconfiguration or a future refactor) would silently mutate a compliance record.

## Decision

Annotate `FraudEvaluationEntity` with Hibernate's `@Immutable`. Hibernate will never issue an UPDATE statement for this entity regardless of field changes on a managed instance. The database has no UPDATE path and no nullable fields. All writes go through `FraudEvaluationRepository.save()` on a new entity instance; reads are always `@Transactional(readOnly = true)`.

## Alternatives Considered

| Option | Reason rejected |
|---|---|
| No annotation, rely on discipline | Silent UPDATE risk remains; a future developer would have no compiler or runtime signal before a compliance record is mutated |
| Soft-delete with `status` field | Implies records can be logically invalidated; fraud evaluations are facts, not workflow states |
| Separate audit log table | Adds complexity for a record that is already an audit log by definition; the entity IS the audit trail |
| Database-level trigger | Enforces at the DB layer but provides no application-layer signal; harder to test |

## Consequences

**Positive**
- Any attempt to update a loaded entity is silently discarded by Hibernate — no accidental mutation is possible.
- The database schema has no UPDATE path, which can be expressed as a row-level security policy in PostgreSQL if needed.
- `@Transactional(readOnly = true)` on all query methods enables read replica routing and prevents dirty write accidents.

**Negative**
- Corrections to incorrect evaluations (e.g., a data entry error in the upstream transaction) require inserting a new compensating evaluation record, not amending the original — this must be documented in operational runbooks.
- Hibernate silently ignores field changes rather than throwing; a developer who does not know about `@Immutable` may not notice the change had no effect.
