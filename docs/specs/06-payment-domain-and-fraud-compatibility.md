# Task 06: Payment Domain and ATM Fraud Compatibility

## Status
- **Design:** Finalized for implementation planning (2026-11-13); no application implementation or runtime verification.
- **Target layer:** Java
- **Target modules:** proposed `payment-integration-service`; versioned ATM assessment contract in `fraud-service` only when separately approved.
- **Dependencies:** Task 05 outbox verification, existing fraud baseline, Task 07 ISO profile.
- **Approval boundary:** This document does not authorize application code changes.

## Key entry points
- `fraud-service/.../api/dto/request/TransactionAssessmentRequest.java`
- `fraud-service/.../domain/model/Transaction.java`
- `fraud-service/.../domain/service/FraudEvaluationService.java`
- `fraud-service/.../engine/FraudRuleEngine.java`
- `fraud-service/.../engine/rules/*Rule.java`
- `fraud-service/.../engine/rules/RedisCircuitBreakerFacade.java`
- `docs/specs/00-fraud-rules-and-scoring.md`

## Verified source findings — all nine rules

| Rule | Actual input/behavior | ATM policy |
|---|---|---|
| `AMOUNT_THRESHOLD` | BigDecimal amount > configured threshold (default 50000) | Applicable; preserve strict > boundary |
| `VELOCITY_CHECK` | Redis sorted-set keyed by account; records transaction ID and event time | Applicable with trustworthy account ID; test retry/rollback/concurrency |
| `COUNTRY_BLOCKLIST` | Exact country code membership | Conditional on verified terminal/acquirer location; fail if mandatory context missing |
| `DUPLICATE_DETECTION` | Redis key account:merchant:amount; not a payment replay key | Not applicable unchanged; payment dedup separate |
| `GEOGRAPHIC_ANOMALY` | Redis prior country per account; get-and-set | Conditional on verified location; evaluate mutation/rollback semantics |
| `IDEMPOTENCY_CHECK` | Checks persisted fraud evaluation by transaction ID | Retain for merchant baseline; payment idempotency must be enforced independently |
| `MERCHANT_RISK` | Merchant category membership | Exclude from ATM policy; no fabricated MCC |
| `NEW_ACCOUNT_HIGH_VALUE` | Demo 'NEW' prefix on account/customer ID plus amount | Do not claim genuine account age; exclude until authoritative age context |
| `TIME_OF_DAY` | SAST hour interval, default 00:00–04:59 | Applicable; validate timezone and boundary |

`RedisCircuitBreakerFacade` returns neutral values when Redis fails: velocity null, duplicate false, geography null. This can suppress fraud signals. `FraudRuleEngine` runs enabled rules concurrently with virtual threads and no proven overall deadline. Both are risk controls requiring policy and tests.

## Requirements

- **PAY-06-01** Payment aggregate uses immutable internal ID; distinct message identity and original transaction linkage; stores terminal ID, STAN, RRN, timestamps, processing code, amount and currency.
- **PAY-06-02** Represent authorization, dispense and reversal outcomes separately. Never infer dispensing from approval. Persist valid transitions with optimistic locking or equivalent concurrency guard.
- **PAY-06-03** Use exact minor units or fixed-scale decimal money. No binary floating point. Explicit ISO numeric currency mapping.
- **PAY-06-04** Existing merchant assessment API and rule configuration semantics remain backward compatible.
- **PAY-06-05** Introduce a **versioned, channel-aware ATM assessment contract** (proposed path `/api/v2/evaluations/assess`, exact route subject to API review). Do not populate required merchant ID/MCC/IP/customer/account fields with fabricated values. Distinguish known, absent and inapplicable context; require account identity through a trusted simulation context or reject when unavailable. The adapter alone cannot make the old contract ATM-safe.
- **PAY-06-06** Evaluate only an approved channel-specific rule policy. Explicitly record excluded rules and reasons. Merchant-risk, merchant-based duplicate detection and demo account-age inference do not apply unchanged to ATM.
- **PAY-06-07** Map `APPROVED`, `FLAGGED`, `BLOCKED`, error, timeout and unavailable to documented **fraud-gate** outcomes; authorization remains a separate decision. Proposed initial policy: APPROVED → continue to simulated authorization; FLAGGED/BLOCKED → decline (unless a future manual-review state is explicitly designed); timeout/error/missing critical context → no approval, persist unresolved/rejected assessment appropriately.
- **PAY-06-08** Distinguish message retransmission from a conflicting new transaction; deterministic response replay without duplicate financial effect. STAN alone is not unique. Preserve DE90 original-data correlation for reversal.
- **PAY-06-09** Define service-to-service authentication, least privilege, sensitive-data masking, trace propagation, bounded latency, and non-high-cardinality metrics.
- **PAY-06-10** Redis-backed rules require explicit failure policy; critical fraud controls must not silently disappear under infrastructure outage. Test PostgreSQL rollback after Redis updates and concurrent same-ID evaluations.

## Constraints & guardrails
- No proprietary Postilion, real issuer authorization, real PIN/PAN, physical cash control, or PCI certification claims.
- Keep existing Avro contracts and merchant rules unchanged unless explicitly approved.
- Preserve immutable fraud evaluation and existing idempotency baseline.
- Use existing Java 25/Spring Boot 3.5 baseline; avoid unnecessary services/infrastructure.

## Acceptance / test criteria
- [ ] Merchant assessment regression suite remains green.
- [ ] ATM contract rejects fabricated/incomplete context; supported trusted context maps correctly.
- [ ] All nine rules have channel applicability tests or explicit exclusion tests.
- [ ] Fraud decision and issuer-simulator authorization outcomes are independent.
- [ ] Replay/conflicting-request/concurrent-request cases produce deterministic results.
- [ ] Amount and currency boundaries, SAST time boundaries, and missing context covered.
- [ ] Redis outage, duplicate velocity update, DB rollback and fraud deadline failure tested.
- [ ] No sensitive ISO or customer data in logs.

## Out of scope
- ISO wire codec (Task 07), ATM simulator (Task 08), payment lifecycle implementation (Task 09), production-grade performance certification (Task 13).

## Outstanding implementation choices
- Concrete route/versioning and backward-compatible internal rule-context representation.
- Provenance of simulated account/customer and terminal country; policy for unsupported input.
- Transaction uniqueness keys and DB schema constraints; exact fraud timeout budget based on measured latency.
