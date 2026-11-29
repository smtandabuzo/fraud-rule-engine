# Spec 18 — Dynamic Fraud Rule Management

Status: PROPOSED — DFR-00 impact assessment open; no implementation or acceptance claimed.
Baseline: 277a7927ca5362ee00a9d37571f8d8702d480477. PR #143 remains open; reconcile and preserve accepted baseline before application changes. DOC-08 paused, not closed; retain its separate documentation branch.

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
