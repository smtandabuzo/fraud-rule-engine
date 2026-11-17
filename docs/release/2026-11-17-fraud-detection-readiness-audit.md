# Fraud Detection Readiness Audit — 17 November 2026

**Purpose:** Resume from `2026-11-17-pause-checkpoint-fraud-readiness.md` and assess the *portfolio-grade synthetic fraud platform*, not live banking or actual financial processing.

**Source inspected:** `spec/09-payment-lifecycle-recovery` branch source and tests, including the 9 `engine/rules` implementations and matching test classes, `FraudRuleEngine`, `AtmRuleAssessmentService` and test, API rule/proposal controllers, `RuleConfigService`, `SystemChangeProposalService`, the baseline fraud-rule specification, and the supplied 20 November release evidence. **This audit is source inspection, not execution of new fraud tests.** Retain exact CI and local evidence already recorded; no new runtime PASS is inferred.

## 1. Two distinct decision policies (do not conflate)

1. **General fraud engine** — `FraudRuleEngine.evaluate(Transaction)` selects enabled rules, evaluates them on virtual threads, sums only triggered weighted scores and caps at 100. Baseline decision bands: `0–29 APPROVED`, `30–69 FLAGGED`, `70–100 BLOCKED` (`docs/specs/00-fraud-rules-and-scoring.md`, `FraudRuleEngineTest`). The scoring weights come from `RuleConfigService`.
2. **ATM-specific V2 fraud gate** — `AtmRuleAssessmentService.assess` selects only `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST`; it returns `BLOCKED` if **any** applicable rule triggers, `APPROVED` only if all three clear, `UNAVAILABLE` if a required rule/config is absent, disabled or fails. It does not calculate general weighted risk scores or evaluate merchant rules. `AtmRuleAssessmentController` requires `ROLE_SYSTEM` and logs an opaque UUID. `AtmRuleAssessmentServiceTest` tests exclusion of merchant rules, clear/triggered result, missing/disabled/broken policy and invalid request. This is a deliberate channel-specific policy, NOT a claim that the complete general scoring engine drives the ATM response.
3. **Synthetic authority** — live approved ATM `SYN000000909` was observed to call the actual ATM-V1 fraud service with matching cross-service correlation; blocked/unavailable Compose smoke was fixture-driven, while earlier local blocked/outage cases are recorded separately. Do not use fixture-only results as evidence of a real rule invocation.

## 2. Fraud rule requirement-to-evidence inventory

| Rule | Implemented class | Located unit test | Current acceptance status / action |
| --- | --- | --- | --- |
| `AMOUNT_THRESHOLD` | `engine/rules/AmountThresholdRule.java` | `AmountThresholdRuleTest` | Unit source verifies `amount > threshold`, boundary/equality and configurable override. ATM applicable. **P0:** demonstrate a fresh high-amount ATM V2 assessment against live configured rules, record actual decision and safely restore any temporary config. |
| `TIME_OF_DAY` | `engine/rules/TimeOfDayRule.java` | `TimeOfDayRuleTest` | SAST window rule; ATM applicable. **P1:** audit configured window and end-to-end rule activation. Triggered reason string currently says 'outside [end]-23:59' even though trigger is inside [start,end), potentially confusing: documentation/diagnostic quality defect. |
| `COUNTRY_BLOCKLIST` | `engine/rules/CountryBlocklistRule.java` | `CountryBlocklistRuleTest` | Unit implementation supports configured code set; ATM applicable. Local blocked-country scenario previously operator exercised. **P0:** consolidate the exact fresh-RRN live BLOCKED `05` evidence and matching fraud-service log (do not rerun if sufficient evidence already exists). |
| `VELOCITY_CHECK` | `engine/rules/VelocityRule.java` | `VelocityRuleTest` | General fraud rule (NOT in ATM V2). **P1:** verify real Redis threshold/window behavior with fresh identities and metrics. |
| `DUPLICATE_DETECTION` | `engine/rules/DuplicateDetectionRule.java` | `DuplicateDetectionRuleTest` | General fraud rule (NOT ATM V2). **P1:** distinguish Redis fingerprint duplicates from durable transaction-ID idempotency. |
| `GEOGRAPHIC_ANOMALY` | `engine/rules/GeographicAnomalyRule.java` | `GeographicAnomalyRuleTest` | General fraud rule (NOT ATM V2). **P1:** exercise previously seen vs changed country against Redis. |
| `IDEMPOTENCY_CHECK` | `engine/rules/IdempotencyRule.java` | `IdempotencyRuleTest` | General fraud rule (NOT ATM V2). **P1:** demonstrate rejection-before-persist and explain difference from no-replay duplicate rule. |
| `MERCHANT_RISK` | `engine/rules/MerchantRiskRule.java` | `MerchantRiskRuleTest` | Requires merchant category. **P1, merchant repo boundary:** verify in `fraud-rules-engine-merchants`, not by fabricating merchant info on ATM. |
| `NEW_ACCOUNT_HIGH_VALUE` | `engine/rules/NewAccountHighValueRule.java` | `NewAccountHighValueRuleTest` | General/merchant rule (NOT ATM V2). **P1:** verify amount and new-account/customer prefix scenario through correct service. |

**Coverage interpretation:** Matching source and test classes are located for all nine; this alone does not prove current live rule configuration, all high-value end-to-end paths or merchant repository independence.

## 3. Configuration/governance evidence

- `RuleConfigService` loads cached persisted config, controls enabled/weight/parameters and invalidates the cache on an approved update.
- `FraudRuleController` exposes listing/config and proposal endpoints with `RISK_MANAGER`/`ADMIN` authorization.
- `SystemChangeProposalController` exposes approval/rejection to these roles; `SystemChangeProposalService.approve` locks a proposal, rejects self-approval, updates the approved rule config and records `RULE_APPROVED` audit state in a transaction.
- `SystemChangeControllersTest` contains MockMvc route/role tests; the baseline cites `SystemChangeProposalServiceTest` for maker/checker behavior.
- **P0 evidence gap:** run one bounded synthetic *configuration governance* acceptance path showing `PENDING` does not change the active rule, proposer cannot self-approve, second permitted actor approves, new transaction evaluates using changed config, and audit entry is persisted. Use distinct test identities, no real credentials in logs.
- **Do not assert full UI+Keycloak login is verified** without independent UI/OIDC session evidence.

## 4. Concrete code-quality/security observations

1. **SEC-10 risk:** `FraudRuleEngine.evaluate` currently logs `transaction.transactionId()` as a raw field and wraps rule-execution exception messages in a `FraudEngineException` (`Rule evaluation failed: ...`). This is not demonstrated safe for arbitrary user-derived identifiers or exception strings. Add targeted negative sentinel tests; if they fail, sanitize/log opaque correlation and safe error codes without breaking traceability. **Priority P0 for wider fraud-service security**, separate from the passing narrow ATM HTTP-client log test.
2. **Rule diagnostics:** `TimeOfDayRule` triggered reason description is misleading relative to its actual comparison (see above). Correct wording with a unit assertion in a later focused change, not by broad refactor.
3. **Redis failure policy:** `RedisCircuitBreakerFacade` explicitly returns neutral/null/false on faults for velocity, duplicate and geographic checks; normal general fraud scoring can therefore continue without those triggers. ATM V2 only uses independent three-rule policy and returns UNAVAILABLE if those fail. Document this as a known degraded-risk policy rather than claiming globally fail-closed behavior. **P1 explicit failure matrix**, consider metrics.
4. **ATM policy availability:** `AtmRuleAssessmentService` requires exactly three distinct selected rules; missing/disabled/config failures fail closed. It creates a synthetic ephemeral `Transaction` with null merchant/category/IP; don't silently introduce merchant data.
5. **Decision semantics:** general score thresholds and ATM any-trigger-block are materially different. Portfolio diagrams and presentations MUST state which decision engine a scenario exercises.

## 5. P0 before 20 November — limited to synthetic demonstration

| ID | Action | Evidence needed | State |
| --- | --- | --- | --- |
| FDR-P0-01 | Consolidate low-risk and blocked-country *live* ATM evidence | Fresh RRN, real `ATM-V1` service decision and matched sanitized UUID | Approved path verified; blocked evidence needs reconciliation |
| FDR-P0-02 | Verify high-value amount-threshold *live* ATM case | Chosen local-only synthetic amount and current config, response `05`, matching decision trace and payment record; avoid changing production-like rules | OPEN |
| FDR-P0-03 | Verify/record minimum fraud-service authorization boundaries | unauthenticated 401 / non-SYSTEM 403 / SYSTEM 200 in a controlled environment, without printing credentials | Existing tests/source documented; operator run not freshly verified |
| FDR-P0-04 | Security review of raw transactionId and exception-message paths | Test failure/sanitized logs and errors; never emit real identifiers | OPEN |
| FDR-P0-05 | Publish truthful consolidated release architecture and test summary | `docs/CURRENT-IMPLEMENTATION-STATUS.md`, single deployment runbook, links to CI #752 and Compose #45 | OPEN |

## 6. P1 post-release for complete platform

- Independently verify broad scoring end-to-end, enabled/disabled rule changes, maker/checker, Redis-backed velocity/duplicate/geography, event provenance and Kafka outbox at current integrated source revision.
- Test Redis partial/outage behavior, service restart, concurrency, untrusted failures and bounded latency; produce loss/duplicate/fail-open trade-off record.
- Complete Spec 10 masking/security across logs, outbox/Avro, gateway, persistence, secrets, metrics and traces.
- Create reproducible full-stack local Compose deployment, health/runbook and optional AWS low-cost environment; annotate ownership across ATM/merchant repos.
- Produce operational metrics/dashboard, throughput + latency/soak baseline, and architecture/ADR/portfolio evidence.

## 7. Execution discipline

Do not merge PR #6, mutate existing local database/Redis or rotate secrets automatically. Execute new live scenarios only with operator-controlled synthetic fixtures and fresh RRNs. Keep status OPEN until matching tests/commands, SHA, logs and evidence are captured.

**Next implementation recommendation:** write a focused ATM high-value threshold test (real `AmountThresholdRule` with Spring config; no mocks), plus a negative fraud-engine sentinel logging test; then run the affected Maven module and CI. If the source review uncovers test equivalents, reuse them rather than duplicating.


## 17 November — focused real ATM amount-threshold test added (verification PENDING)

- Commit `df9d2d9` updates `AtmRuleAssessmentServiceTest` with `atmRealAmountRuleBlocksAboveConfiguredThresholdButNotAtThreshold`.
- The test constructs **actual** `AmountThresholdRule`, `TimeOfDayRule` and `CountryBlocklistRule` objects, uses a mocked **configuration service only**, and runs the real `AtmRuleAssessmentService` selection/policy path. Configured amount threshold is `100.00 ZAR`, different from the constructor default. No mock rule outcomes.
- Expected synthetic scenarios: `10_000` minor units (= R100.00) **APPROVED**, `10_001` minor units (= R100.01) **BLOCKED**, `5_000_001` minor units (= R50,000.01) **BLOCKED**. Synthetic ZA country and SAST daytime ensure other ATM rules clear.
- **Not a live HTTP/ISO/PostgreSQL test.** The original smoke harness fixes the amount at 10_000 minor units; a true fresh-RRN high-value live run still needs controlled scenario configuration or a narrowly scoped harness extension. Do not claim FDR-P0-02 live PASS based solely on this unit test.
- **NOT YET TESTED** on GitHub Actions or operator Maven. Run the focused fraud module test then capture exact commit and CI evidence; review any Mockito strictness or Java compilation failures before marking PASS.


## 17 November evening — ATM V2 CI and fail-closed exception boundary

- Independently inspected [GitHub CI #753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816), run ID `44134945816`: `Build, Test & Coverage` job **SUCCESS** for application commit `df9d2d9950e211323dc7c75709659a3c69a33356`, covering `atmRealAmountRuleBlocksAboveConfiguredThresholdButNotAtThreshold`. Frontend and Terraform were selectively SKIPPED (not counted as PASSED).
- Added `AtmRuleAssessmentServiceTest.atmRuleExecutionFailureReturnsUnavailableWithoutLeakingDependencyDetails` at commit `61447ad8`. A selected synthetic ATM rule throws an exception containing a synthetic sentinel; `AtmRuleAssessmentService` must fail closed to `ATM-V1/UNAVAILABLE` and not include the internal marker in the response. **Source committed, CI/Maven NOT YET VERIFIED**.
- **Scope isolation:** ATM V2 directly invokes `AtmRuleAssessmentService` and three rule classes; it does *not* invoke `FraudRuleEngine.evaluate` or `FraudEvaluationService.evaluate`. No modification of those shared general/merchant pathways has been made. Scope security checks only to ATM V2 controller/policy/client until explicit broader review.
- Open after test execution: controlled real HTTP/ISO high-value case (the fixed-amount live smoke program cannot currently generate it), authentication 401/403 evidence and a scoped ATM controller correlation/log sentinel regression. Avoid expanding source changes ahead of testing.


## 17 November 2026 19:30:39 SAST — focused ATM V2 fail-closed test local PASS

- Operator supplied a Maven log for `mvn -pl fraud-service -am -Dtest=AtmRuleAssessmentServiceTest -Dsurefire.failIfNoSpecifiedTests=false test -B --no-transfer-progress` after a fast-forward pull from `e276fca` to `a246b5d`.
- `AtmRuleAssessmentServiceTest`: **6 tests, 0 failures, 0 errors, 0 skipped**, `Fraud Service` SUCCESS, reactor **BUILD SUCCESS**, elapsed 8.154 seconds, finished `2026-11-17T19:30:39+02:00`. **OPERATOR-OBSERVED LOCAL PASS**, not a new claim of completed full-stack regression.
- The six passing tests include `atmRuleExecutionFailureReturnsUnavailableWithoutLeakingDependencyDetails` (exception sentinel suppressed from ATM-V1 outcome) and the previously added real amount-threshold boundary case. No shared `FraudRuleEngine` or `FraudEvaluationService` implementation change was made.
- JaCoCo reported **class/execution-data mismatch** for `ApiKeyAuthFilter`, `FraudEvaluationService`, `GlobalExceptionHandler`; this targeted `mvn test` result is NOT valid evidence of aggregate current coverage. Next full `mvn clean verify` should rebuild fresh report before using coverage percentages. Legacy Mockito `MockBean`, dynamic agent and Guava Unsafe warnings are maintenance items, not this test's failure.
- GitHub [CI run #754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696), commit `61447ad8cba29cf76b6717cd46828dac027ee345`: `Detect changed areas` SUCCESS, `Build, Test & Coverage` **IN PROGRESS at last connector check**; frontend/Terraform selectively SKIPPED. Do not mark CI passed unless its Java job completes successfully.


## CI #754 — ATM V2 rule exception boundary PASS (17 November 2026)

- GitHub [Build, Test & Coverage #754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) run ID `44137562696`, application commit `61447ad8cba29cf76b6717cd46828dac027ee345`: **Build, Test & Coverage SUCCESS**, **Detect changed areas SUCCESS**; Terraform and frontend selectively **SKIPPED**, not counted as passed.
- Confirms CI regression of ATM-only `AtmRuleAssessmentServiceTest.atmRuleExecutionFailureReturnsUnavailableWithoutLeakingDependencyDetails`. Operator separately reported local **6/6 PASS** at `2026-11-17T19:30:39+02:00`. The scope is narrow: an ATM policy exception returns `ATM-V1/UNAVAILABLE` and omits a synthetic exception marker from the response.
- **FDR ATM policy exception gate: PASS (local + Java CI).** No general `FraudRuleEngine` or `FraudEvaluationService` refactor was made. Outstanding distinct items: controller-level auth/validation/logging tests and optional live high-value ATM ISO demonstration.


## 17 November — dedicated ATM V2 controller security regression added (CI PENDING)

- Commit `352469ca`: new `fraud-service/src/test/java/com/fraudengine/authorization/AtmRuleAssessmentControllerTest.java` with **six WebMvc/MockMvc tests** using mocked ATM policy and synthetic API keys. No changes to runtime classes, `FraudRuleEngine`, `FraudEvaluationService` or merchant service.
- Test scenarios: no/invalid key -> 401 and no policy call; valid `RISK_MANAGER` key -> 403; SYSTEM key -> only ATM-V1 decision; malformed JSON/zero amount/invalid country -> 400 and no policy call; malformed correlation marker never logged alongside synthetic account/customer IDs; valid UUID remains in audit log for cross-service correlation.
- This validates the **controller/security filter boundary** via `@WebMvcTest`, not live API keys, database persistence or an independently running container. Existing live SYSTEM HTTP 200 and matching cross-service UUID remains separate operator evidence.
- **New test file not yet executed** when committed; do not claim six controller tests PASSED until matching Maven/CI evidence. Run targeted `AtmRuleAssessmentControllerTest` plus `AtmRuleAssessmentServiceTest` before broader verification. Potential MockMvc context or Mockito compatibility should be addressed only if failures appear.


## CI #755 — ATM V2 controller security gate VERIFIED (17 November 2026)

- [GitHub Actions #755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583), run ID `44140445583`, tested application commit `352469ca7da0b97901837e0b6e31615296fc5cc6`: Java `Build, Test & Coverage` **SUCCESS**.
- Independently inspected Java job `134241615788`: `Build, test and enforce coverage` SUCCESS, JaCoCo upload SUCCESS, Surefire test results upload SUCCESS, Pact publishing/provider verification and fraud-service `Can I deploy?` steps SUCCESS. This is the workflow gate's result, not a claim of a deployed service.
- `AtmRuleAssessmentControllerTest` adds 6 controller-focused tests: missing/invalid API key 401; RISK_MANAGER 403; SYSTEM 200; malformed JSON/zero amount/invalid country 400; invalid correlation marker excluded from ATM controller log; valid UUID preserved. These six tests were included in the green Java job; individual test counts are not asserted from job status alone.
- Frontend and Terraform jobs were **SKIPPED** under selective CI; no claim of frontend, Terraform, physical environment deployment or live HTTP negative-case acceptance.
- **ATM V2 controller test CI gate PASS**. No changes to general `FraudRuleEngine`, `FraudEvaluationService` or merchant repo.
