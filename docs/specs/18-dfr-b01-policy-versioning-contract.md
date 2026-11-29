# DFR-B01 — Policy-versioning contract and migration safeguards

Status: PROPOSED for design review; no implementation or test execution claimed.
Parent: [Spec 18](18-dynamic-fraud-rule-management.md). Dependency: PR #144, baseline 69d251558de3bdba73f23c82bf98048204984f7b. Do not merge before DFR-A closes and this branch is reconciled with main.

## Scope and evidence
The DFR-00 source findings in the parent specification identify mutable RuleConfigEntity keyed by rule_name (64 chars), parameter keys 64 and values 255, pessimistic configuration-row locking, rule-configs/all Redis cache, request-thread snapshot and non-proven transaction-aware eviction. ATM-V1 evidence restricts names, outcome count and payload size; persisted evidence DDL restricts policy_version to ATM-V1. These are inherited findings, not a fresh exhaustive source audit. Before SQL implementation confirm actual migration numbering, DDL, constraints, transaction isolation, seed ordering, permissions and all legacy writers. DFR-A registry is metadata only; dedicated duplicate-definition construction test remains deferred until configurable construction.

## Decision: immutable revisions, authoritative head
Retain Java strategies; no arbitrary executable expressions. Separate template identity (stable supported strategy and schema version), instance identity (stable ID, channel and template binding), configuration revision (immutable complete weight/enabled/parameter snapshot), policy revision (immutable ordered membership), and policy head (one authoritative reference per channel). Display name is not identity. Template schema changes must not reinterpret old snapshots. Mandatory legacy controls map one-to-one to stable instances and cannot be removed or disabled through future dynamic creation. Preserve actual legacy configuration during migration; unexpected disabled mandatory controls require explicit review, not silent repair.

```mermaid
erDiagram
    RULE_TEMPLATE ||--o{ RULE_INSTANCE : defines
    RULE_INSTANCE ||--o{ CONFIG_REVISION : owns
    CONFIG_REVISION ||--o{ POLICY_MEMBERSHIP : references
    POLICY_REVISION ||--|{ POLICY_MEMBERSHIP : contains
    POLICY_HEAD }o--|| POLICY_REVISION : points_to
```

Logical names only, not approved physical DDL. Proposed constraints: unique stable instance identity, unique revision number per instance and per channel policy, unique membership per instance per policy, unique evaluation ordinal per policy, composite foreign keys preventing cross-instance and cross-channel references. Head must reference a complete revision of its own channel. Revision and membership writes are insert-only after publication; restrict update/delete privileges and verify enforcement. No cascading deletion of referenced snapshots. Preserve existing evaluator order explicitly; derive it from verified runtime ordering, not alphabetical or database row order. Bound future instance counts and evaluation costs before activation.

## Consistency and governance contract (future increments)
PostgreSQL is authoritative. A future approval transaction locks the channel head, validates expected revision and independent checker identity, validates complete proposed membership and mandatory controls, inserts immutable revisions, advances head using compare-and-set and persists audit/proposal outcome atomically. Reject stale proposals without effective mutation. Define lock order across proposal/head/config rows before implementation; no external network calls under locks. Failed commit must publish neither effective revision nor successful audit. Repeated approval must not create another revision. In-flight evaluations pin one revision at admission; evaluations admitted after committed approval must resolve the new head. Do not claim this guarantee until tested. Read head from authoritative primary, not Redis or lagging replica. Cache only immutable complete snapshots keyed by channel and revision; verify identity/completeness on load. Cache miss may reload from PostgreSQL; inability to resolve authoritative head or valid snapshot fails closed under existing error mapping. Never fall back to a stale policy. Existing ATM-V1 evaluator and mutable configuration path remain unchanged in B01 and initial additive migration; no shadow snapshot is represented as live authority. Later cutover must explicitly fence legacy writers and reconcile drift.

## Migration safeguards
1. Inventory legacy schema, seed and update paths, actual mandatory configurations, parameter values, weights, enabled states and ordering. Record baseline counts and canonical comparison of values without exposing secrets. Confirm missing/unknown/invalid mandatory data policy; abort rather than invent defaults.
2. Use additive PostgreSQL migrations, transactional DDL/backfill where supported. No destructive rename/drop, evidence rewrite or retained database reset. Establish stable deterministic legacy mapping, preserving raw values and semantics; do not coerce units or normalize silently. Preserve unrelated configurations.
3. Backfill a complete initial revision from a consistent snapshot with legacy writes fenced or locked for the bounded migration window. Validate cardinality, foreign keys, membership, ordering and exact value parity before creating any staged head. If fresh installation seeds after migration, explicitly design bootstrap ordering before implementation; do not assume legacy rows exist.
4. Distinguish staged baseline head from runtime-effective authority: no live reader switch or activation endpoint in B. If legacy writes continue after snapshot, detect drift and require reconciliation under a write fence before future cutover. No unproven dual-write.
5. Test clean install, representative legacy upgrade, failed migration rollback and restart/retry using disposable PostgreSQL. Verify no partial head or orphan revisions; no duplicate bootstrap on repeat. Capture lock duration and define operational timeout/abort plan before retained environment use.
6. Roll back application binary only while old schema and writer compatibility remain verified; retain additive tables, do not destructively downgrade. After future activation, rollback requires an explicit compatible policy transition or forward fix, not silent reversion to legacy mutable data.
7. Preserve ATM-V1 evidence bytes/JSON, payment associations, read adapters and signed compensation receipts. Do not backfill fictional historical policy IDs. A future explicit evidence contract must bind exact instance/config/policy revision, with producer, consumer, DDL and UI compatibility tested before activation. No changes to payment or reversal authority in B01.

## Acceptance catalogue
All cases NOT RUN; B01 establishes reviewable requirements, not executable acceptance.
| ID | Required evidence |
|---|---|
| TC-18-B-001 | Clean install and legacy upgrade establish complete staged baseline with exact mandatory value and order parity (DFR-T01). |
| TC-18-B-002 | Missing, duplicate or invalid mandatory source aborts without partial state; unrelated legacy rows unchanged. |
| TC-18-B-003 | Forced failure mid-backfill rolls back; restart/retry does not duplicate identities or revisions. |
| TC-18-B-004 | Constraints reject duplicate membership, wrong-instance/channel references and incomplete head publication. |
| TC-18-B-005 | Published snapshots cannot be mutated/deleted by runtime role; historical references remain readable. |
| TC-18-B-006 | Existing ATM-V1 payment/evidence and signed receipt verification unchanged (DFR-T10). |
| TC-18-B-007 | Old binary works with additive schema; legacy updates and staged snapshot drift are detected before cutover. |
| TC-18-B-008 | Concurrent legacy write/backfill cannot create inconsistent snapshot; lock/timeout failure safe. |
| TC-18-B-009 | Existing evaluation path, mandatory controls, maker-checker and ISO/reversal regression remain unchanged (DFR-T13/14). |
| TC-18-B-010 | Future activation: stale/concurrent approval, atomic audit/head, idempotency and rollback (DFR-T05/07/08); deferred to activation increment. |
| TC-18-B-011 | Future activation: cache outage, stale repopulation, concurrent readers and post-commit admission semantics (DFR-T09); deferred. |
| TC-18-B-012 | Future evidence contract: exact revision binding and compatibility (DFR-T11); deferred. |

## Review and implementation gates
B01 review must settle logical model, staged-vs-effective distinction, migration failure/rollback semantics and acceptance mapping. B02 requires fresh source/DDL review and explicit physical schema, migration order and test fixtures. No SQL, Java, API, UI, cache, workflow or activation changes in B01. No retained assessor database use, threshold changes or DOC-08 resumption. Reconcile with merged DFR-A before merging this PR; exact-head documentation CI and review required. Functional tests remain NOT RUN here.
