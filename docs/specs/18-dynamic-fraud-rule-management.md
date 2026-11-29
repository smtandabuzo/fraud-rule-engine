# Spec 18 — Dynamic Fraud Rule Management

Status: PROPOSED — DFR-00 impact assessment open; no implementation or acceptance claimed.
Baseline: 277a7927ca5362ee00a9d37571f8d8702d480477. PR #143 merged at e84e02869dd3895264a148523cb2b3f9b95f5b10 after exact-head CI 1331 PASS. Post-merge CI and baseline tag remain outstanding. DOC-08 paused, not closed; retain its separate documentation branch.

## Objective and architectural decision (proposed)
Retain Java FraudRule strategies and existing independent maker-checker governance. Separate executable template type, stable rule instance identity, immutable configuration revision and effective ATM policy revision. Start with a stateless amount comparison template; no arbitrary expressions, Drools, ML or new stateful velocity semantics. An analyst can create an additional rule instance without redeployment. Existing mandatory controls cannot be removed or disabled through this feature.

## Impact assessment
Existing source review identified FraudRule/AbstractFraudRule, Spring collection injection, AtmRuleAssessmentService hardcoded ATM_RULES, RuleConfigEntity parameter map, RuleConfigService, FraudRuleController, SystemChangeProposalService, React App.tsx and Express BFF hardcoded evidence validation. Before implementation inspect migrations, transaction/cache consistency, all signed evidence producers/consumers, payment persistence and historical read adapters, tests and operational performance. Record exact paths and constraints. Do not assume old evidence contracts accept arbitrary rule identities.

## Proposed model and contracts
Template catalogue exposes supported channel, typed parameter schema, bounds and evaluator identity. Rule instance has immutable ID, display name and template ID. Configuration revisions and policy membership are immutable after activation; policy head advances atomically with approval and audit. Existing mandatory rules migrate without changing parameters or semantics. Historical ATM-V1 evidence remains readable and unchanged; do not invent historical revisions. New evidence must bind exact instance and policy revision, with explicit compatibility/version handling. PostgreSQL authoritative; cache must never permit stale or unapproved policy after successful activation. Define consistency and failure semantics before coding.

Proposed API operations (paths/schema subject to impact review): read template catalogue and effective policy; submit create-instance proposal with expected policy revision and validated parameters; approve/reject using existing trusted actor chain. No direct activation endpoint bypassing approval. Reject unknown templates, duplicate identities, invalid units/parameters, self-approval, stale and concurrent conflicting proposals. Bound instance count and evaluation cost. No user-controlled executable code.

## Focused increments
| Increment | Deliverable |
|---|---|
| DFR-00 | Impact review, baseline preservation, architecture and contract decisions |
| DFR-A | Authoritative typed template registry, no behaviour change |
| DFR-B | Versioned effective ATM policies and migration |
| DFR-C | Rule instance identity and stateless amount template |
| DFR-D | Governed API/BFF proposal contracts |
| DFR-E | Metadata-driven React creation form |
| DFR-F | Atomic independent approval, cache consistency and audit |
| DFR-G | Real synthetic ISO acceptance and historical evidence compatibility |
| DFR-H | Bounded metrics, tracing and evidence presentation |
| DFR-I | Regression, concurrency, resilience and existing performance gates |

## Acceptance matrix (all NOT RUN)
| ID | Expected result |
|---|---|
| DFR-T01 | Existing three mandatory rules and parameters preserved after migration |
| DFR-T02 | Registry rejects duplicate/unknown template and invalid parameters |
| DFR-T03 | Maker creates pending instance; fresh equivalent ISO remains approved |
| DFR-T04 | Unauthorized and self-approval requests rejected; no effective mutation |
| DFR-T05 | Independent checker activates instance atomically with policy revision and audit |
| DFR-T06 | Fresh equivalent ISO blocked by new instance without service restart/redeployment |
| DFR-T07 | Rejected/stale proposals cannot change effective policy |
| DFR-T08 | Concurrent approvals serialize; no lost update or duplicate instance |
| DFR-T09 | Dependency/cache failure fails closed; no stale approval after activation |
| DFR-T10 | Historical payment and signed evidence unchanged and readable |
| DFR-T11 | New payment evidence identifies exact instance/revision; React and SQL agree |
| DFR-T12 | Metrics and traces correlate safely without unbounded labels or sensitive data |
| DFR-T13 | Existing maker-checker, ISO, reversal/replay and performance gates remain satisfied |
| DFR-T14 | Real browser maker/checker journey and independent fresh ISO evidence on disposable CI |

## Migration and release safeguards
Additive migrations only; test against disposable representative legacy data before retained environment use. No database resets, credential rotation, weakening existing thresholds or modification of signed reversal authority. Preserve old evidence verification and document rollback compatibility; no destructive downgrade. Each increment requires focused PR, exact-head CI and recorded test outcomes. Do not mark skipped tests PASS. Resume DOC-08 only after functional acceptance; final integrated release and independent assessor review remain separate.

## DFR-00 source findings — 2026-11-29
- RuleConfigEntity uses rule_name (64 chars) as primary key, mutable weight/enabled/updated_at and parameter map (key 64, value 255). RuleConfigRepository pessimistically locks a configuration row. No schema change in DFR-A.
- RuleConfigCache caches all configurations under rule-configs/all; RuleConfigService uses request-thread snapshot and CacheEvict on update. Commit/eviction ordering and concurrent repopulation are not proven safe for versioned activation. Future policy head must be authoritative, with immutable revision-keyed snapshots.
- AuthenticatedAtmFraudHttpClient requires ATM-V1, 4096-byte maximum, five detailed fields, at most three two-field outcomes. JdbcAtmFraudEvidenceRepository enforces the three known names, distinct outcomes, exactly three non-triggered outcomes for approval and at least one triggered for blocking. Preserve legacy contract and rows; introduce explicit new contract before activation. Fraud evidence is authenticated, distinct from signed compensation receipts.
- DFR-A limited to Java metadata for existing three mandatory ATM controls, parameter keys and mandatory classification. Preserve evaluator order, validators, fail-closed semantics, API shape, persistence, cache and all legacy evidence. No frontend/BFF change in A.
- Remaining gates: inspect evidence DDL/read adapters and gate DTO, approval transaction/cache configuration, migration strategy and regression inventory; verify post-merge baseline CI and preserve tag. DFR-00 remains OPEN.

## DFR-00 baseline and DFR-A implementation checkpoint
Baseline e84e02869dd3895264a148523cb2b3f9b95f5b10: push CI 46251139190 SUCCESS (documentation checks executed; Java/frontend jobs skipped by change detection). Operator published annotated tag v1.0.0-atm-assessment, peeled to exact baseline; branch synchronised at 48efde7. Tag protection not verified.
Evidence DDL restricts policy_version to ATM-V1; history API reads stored JSON unchanged. Approval locks proposal/config rows in transaction; Redis eviction is not explicitly transaction-aware (potential stale repopulation, not reproduced). Future migration must preserve legacy rows and version contracts; no migration in A.
Regression inventory: AtmRuleAssessmentServiceTest, AtmRuleParameterValidatorTest, AtmStaleProposalConcurrencyIntegrationTest, SystemChangeProposalServiceTest, AuthenticatedAtmFraudHttpClientTest, JdbcAtmFraudEvidenceRepositoryTest, SyntheticAtmPaymentHistoryApiTest, real browser maker-checker and confirmed reversal, existing performance gates. Detailed future migration acceptance remains required before B.
DFR-A introduces immutable AtmRuleRegistry for mandatory names, categories and parameter keys; existing validators retain value constraints, evaluation order remains injected list order. No schema/API/cache/evidence/frontend changes. New AtmRuleRegistryTest covers legacy metadata, unknown rules and immutability. Duplicate map keys rejected by Map.of construction; no dynamic registration API. All new and regression tests NOT RUN pending CI. DFR-00 scoped readiness for A established; future increment-specific impact checks remain open. DOC-08 paused.

### DFR-A acceptance evidence — PR 144
Prior head 768a63751dda376d5c771ea09e57ffef3dfe25a6, CI 1333 (46252827812): SUCCESS. Main Maven reactor 620 tests, 617 passed, 3 skipped, zero failures/errors; dedicated broker verification subsequently passed 2 and 3 tests. Focused suites: registry 3/3, assessment 9/9, controller 8/8, validator 7/7, stale proposal concurrency 1/1, proposal service 10/10, authenticated HTTP client 5/5, JDBC evidence 1/1, history API 2/2. Coverage and Pact gates passed. One loopback test remained skipped; no fresh browser or benchmark execution in that run.
TC-18-A-001,003–006,008–010: prior-head backend PASS; reverify latest head. TC-18-A-002: static Map.of rejects duplicate keys by JDK contract; no runtime registration exists, so structural safeguard only, not an executed duplicate-definition test. Dedicated registry-construction test deferred until configurable construction exists; do not claim PASS. TC-18-A-007 and 011: three additional assessment tests committed c5601f342044e311981e40488f14246b389e55c1, covering duplicate implementations (extra and replacement), ordered approval evidence, and blocking short circuit; NOT RUN at time of writing. TC-18-A-012: prior backend regression PASS; fresh Spec 15 benchmark and real Playwright acceptance pending on latest head. Existing thresholds unchanged. No production code changed in hardening. DFR-A remains OPEN; DFR-B not started; DOC-08 paused.

### DFR-A final functional evidence — 2026-11-29
Tested PR head: acbf7a6fa142f6861764dcbabcc93c2fd7f50db7. This section supersedes the earlier pending execution statuses, not the historical records.
- [CI 1335](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46255192601): PASS; registry 3/3, assessment 12/12, controller 8/8, validator 7/7, stale proposal concurrency 1/1, proposal service 10/10, authenticated client 5/5, JDBC evidence 1/1, history API 2/2. Coverage and Pact gates passed; dedicated broker verification 5/5. Three reactor skips included two broker tests subsequently executed and one payment loopback test still skipped.
- [Real Playwright](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46255681426): PASS, seven browser tests across four groups; fresh approved/blocked ISO, independent SQL, confirmed reversal and replay, distinct maker/checker, forged/self/editor denial, invalid and stale proposals, fresh governed blocked ISO and historical approval preservation.
- [Spec 15](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46255657481): PASS, 10-user steady preflight 1180 requests, 9.91 requests/s, zero failures, p95 110 ms (limit 750), p99 140 ms (limit 1500), monitoring 21/21. Not end-to-end ISO TPS. Disposable context verified.
- [Spec 13](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46255765315): PASS, isolated fresh synthetic ISO and monitoring acceptance job.
- TC-18-A-001,003–011: PASS for bounded backend scope; TC-18-A-012 PASS for bounded regression scope. TC-18-A-002 DEFERRED / NOT EXECUTED: static Map.of duplicate-key safeguard is structural, not a dedicated duplicate-definition test. Duplicate evaluator implementations are separately tested. Require dedicated duplicate-definition construction test before configurable registry construction is accepted.
- Functional gates satisfied on the tested SHA. This documentation-only reconciliation creates a new head; final merge remains conditional on exact-head CI and regression evidence per the existing release rule. DFR-B not started; DOC-08 paused. No runtime activation or migration claimed.
