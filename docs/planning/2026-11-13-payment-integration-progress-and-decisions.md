# Payment integration planning — progress and decision register

**Recorded:** 2026-11-13  
**Status:** Planning in progress; proposals are not implementation approval  
**Branch:** `spec/05-transactional-outbox` (stacked on Spec 04; PR #1 remains unmerged)  
**Purpose:** Preserve the codebase exploration, architectural reasoning, draft specifications, open questions, and next actions for the ATM/Cash Devices portfolio vertical slice.

## Objective and scope

Demonstrate a credible, tested ATM withdrawal → ISO 8583 adapter → payment orchestration → existing fraud assessment → simulated authorization → response, including fraud decline, duplicate request, dispense failure and correlated reversal. Target an initial **12–20 focused engineering hours** (provisional, not a commitment to production readiness). Long-term objectives: correctness, observability, variable-load handling, resilience, scalability, security and comprehensive verification.

This is a **simulated integration**; do not claim real issuer authorization, physical ATM dispensing, proprietary Postilion SDK integration, or an NDC/Diebold implementation.

## Source-reviewed baseline

Reviewed on `spec/05-transactional-outbox`:
- Root `pom.xml`: Java 25, Spring Boot 3.5.3; Maven modules `fraud-common`, `fraud-service`, `transaction-service`, `api-gateway`.
- `transaction-service/.../TransactionPublisher.java`: scheduled synthetic Kafka event source, opt-in (`transaction-service.demo-publisher.enabled=true`), disabled by default; not a payment transaction processor.
- `fraud-service/.../api/controller/FraudEvaluationController.java`: `POST /api/v1/evaluations/assess`, role-gated, returns 201 or 409 for duplicate ID.
- `fraud-service/.../api/dto/request/TransactionAssessmentRequest.java`: existing contract requires merchant ID, 4-digit MCC, customer/account IDs, amount, currency, country, etc.; ATM mapping must not fabricate fields.
- `fraud-service/.../domain/service/FraudEvaluationService.java`: both REST and Kafka ingestion invoke the real evaluation path; `@Transactional` saves evaluation and outbox record.
- `fraud-service/.../kafka/consumer/TransactionEventConsumer.java`: Kafka duplicates are skipped after `TransactionAlreadyProcessedException`.
- `fraud-service/.../persistence/repository/FraudEvaluationOutboxRepository.java` and `.../kafka/producer/FraudEvaluationOutboxWorker.java`: `FOR UPDATE SKIP LOCKED`; Kafka acknowledgement awaited while DB transaction/locks remain open; retry metadata. **Not yet runtime verified.**
- `fraud-service/.../kafka/producer/FraudEvaluationEventPublisher.java`: older direct async publisher exists; determine whether any active callers remain.
- `fraud-service/.../engine/FraudRuleEngine.java`: concurrently executes enabled rules using virtual threads; no demonstrated end-to-end deadline.
- `fraud-service/.../engine/rules/VelocityRule.java`: Redis-backed account velocity; verify retries and DB rollback interactions.
- `fraud-service/.../engine/rules/MerchantRiskRule.java`: MCC-based merchant risk; ATM applicability unresolved.
- `fraud-service/.../engine/rules/IdempotencyRule.java`: checks evaluation existence; distinct from payment request replay/idempotency.
- `fraud-service/.../config/SecurityConfig.java`: stateless API-key security, method authorization; payment integration should use a least-privilege service identity.
- `load-tests/locustfile.py`, `load-tests/spike_shape.py`: existing fraud API functional/load/stress/soak/spike workloads, not ATM lifecycle coverage.
- `docs/specs/BASELINE.md`, `docs/specs/_template.md`, `docs/adr/0004-command-query-separation.md`: preserve documented contracts and naming; ADR-0004 method signature appears older than current source.

Source inspection is **not** evidence that new changes pass CI or runtime tests.

## Decision register

| ID | Topic | Proposed decision / rationale | Status |
|---|---|---|---|
| PD-001 | Separation of concerns | Keep `fraud-service` responsible for risk assessment; payment orchestration must own authorization, ISO 8583 correlation, dispense and reversal lifecycle. | Proposed |
| PD-002 | Module | Prefer new Maven `payment-integration-service` rather than turning the synthetic `transaction-service` into a switch; preserve existing module responsibilities. | Proposed |
| PD-003 | Fraud interaction | Synchronous authenticated REST for immediate assessment; Kafka/outbox for asynchronous domain events. | Proposed |
| PD-004 | ISO 8583 | Define **one explicit profile** (framing, encoding, bitmap, mandatory/optional fields, response mapping); initial candidate MTIs 0200/0210 and 0420/0430, profile-dependent. | Proposed |
| PD-005 | Identity | Internal immutable payment ID, distinct from terminal/STAN/RRN and incoming message identity; STAN alone is not unique. | Proposed |
| PD-006 | Outcomes | Represent authorization, dispense and reversal outcomes separately; approval does not prove cash dispensed. | Proposed |
| PD-007 | Authorization | Deterministic **simulated** issuer authorization, distinct from fraud decision; fail safely on required dependency errors. | Proposed |
| PD-008 | Financial correctness | Exact money representation; durable state transitions; deterministic idempotent replay and correlated reversal. | Proposed |
| PD-009 | Fraud compatibility | Payment-specific mapping/adaptation, but **never invent merchant/customer/account context**; evaluate each rule's ATM applicability. | Proposed |
| PD-010 | Outbox | Retain authentic committed fraud-event publication, at-least-once semantics; verify and potentially shorten DB lock/ack boundary. | Existing work; verification pending |
| PD-011 | Operations | Extend current Micrometer/OpenTelemetry, structured logging and Locust tests; avoid sensitive-data logs and high-cardinality metric labels. | Proposed |
| PD-012 | Delivery | Cross-spec vertical slice first, production hardening later; spec → design → AI-assisted implementation → automated tests → human review → evidence. | Planning direction |
| PD-013 | Repository safety | Do not merge PR #1 or implement application changes without separate explicit approval; documentation commits are permitted by the user's request to keep progress on GitHub. | Constraint |

## Draft specifications and acceptance targets

- **Spec 05 — Transactional outbox:** real evaluation + outbox in one DB transaction; Kafka publication after commit; retries, crash recovery, concurrency, authenticity, no fabricated events; verify existing branch code and tests.
- **Spec 06 — Payment domain and fraud compatibility:** internal transaction identity, terminal/STAN/RRN, exact amount/currency, separate authorization/dispense/reversal outcomes, validated transitions, non-fabricated fraud context, explicit APPROVED/FLAGGED/BLOCKED/error policy, replay semantics.
- **Spec 07 — ISO 8583 adapter:** selected profile, request/response parsing and generation, validations, mapping, correlation; candidate 0200/0210 and 0420/0430.
- **Spec 08 — Headless ATM simulator:** deterministic withdrawal, fraud decline, dispense success/failure, authentic backend interactions.
- **Spec 09 — Payment lifecycle:** persisted authorization, dispense, reversal and unresolved states; duplicate-safe processing; no timeout-as-failure assumption; recovery and reconciliation.
- **Spec 10 — Dynamic rules:** preserve existing capabilities; future enhancement.
- **Spec 11 — Consistency:** verify Redis velocity updates under duplicate evaluations, concurrent requests, PostgreSQL rollback, Redis outage and restart.
- **Spec 12 — Observability:** transaction correlation, structured masked logs, metrics/traces, operational diagnostics; extend later to SLOs/dashboards/alerts.
- **Spec 13 — Verification:** functional, contract, integration, duplicate/concurrency, baseline load and targeted failure/recovery tests first; spike/stress/soak and extended hardening later.
- **Spec 14 — Evidence:** reproducible demo, diagrams, ADRs, test/CI results and clear implemented-vs-verified claims.

### Vertical slice acceptance checklist (proposed)

- [ ] Valid simulated ATM withdrawal enters real payment/fraud path and produces defined response.
- [ ] Fraud-blocked withdrawal declines and does not dispense.
- [ ] Approved authorization remains distinct from cash-dispense outcome.
- [ ] Dispense failure initiates a reversal correlated to the original transaction.
- [ ] Duplicate authorization/reversal requests do not create duplicate financial effects.
- [ ] Invalid/missing ISO or fraud-context inputs fail explicitly.
- [ ] Committed fraud evaluation maps to an authentic durable outbox event.
- [ ] Timeout/unknown outcomes remain distinguishable from confirmed failure.
- [ ] Relevant transaction state survives restart and is investigable.
- [ ] Focused tests and CI results recorded; demo reproducible.

## Open questions / blockers

1. Inspect **all nine** fraud rules and classify applicability to ATM withdrawals; determine how MCC-dependent rules are handled without fake merchant fields.
2. Choose ISO 8583 version/profile, field-level requirements, framing, and DE39 response-code policy.
3. Define authorization policy for fraud `FLAGGED`, unavailable/timeout, and whether existing fraud API needs a versioned extension.
4. Decide initial transport for simulator (HTTP API carrying structured ISO messages vs raw TCP), without implying production switch compatibility.
5. Confirm gateway route/security boundary and service credential provisioning.
6. Review active callers of direct Kafka publisher; test Spec 05 atomicity, ack ambiguity, lock duration, retry/restart, and concurrent workers.
7. Specify database schema/state-transition constraints and replay keys, plus reconciliation of uncertain outcomes.
8. Verify Redis velocity semantics and rollback/duplicate behaviour.
9. Reconcile outdated ADR descriptions with source; inspect existing tests and CI before implementation estimates are treated as reliable.

## Next actions

1. Finish read-only inventory of all fraud rules, gateway routes, persistence constraints and test coverage.
2. Finalize ADR(s) for module boundary, fraud interaction, transaction state model, and ISO profile.
3. Finalize Specs 06–09 and review acceptance criteria against the existing spec template.
4. Seek explicit approval before **application code changes**. Keep PR #1 unmerged.
5. After approval, implement a tested 12–20-hour vertical slice; document actual results, not projected outcomes.

## Existing GitHub work

- Spec 04: PR #1 open, not merged.
- Spec 05: `spec/05-transactional-outbox` contains in-progress outbox work; no verified Spec 05 CI/test evidence recorded.
- This document is a **planning checkpoint**, not an ADR acceptance, production certification, or implementation approval.
