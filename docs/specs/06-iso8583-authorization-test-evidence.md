# Spec 06 — Verification evidence register

Related: [Test cases](06-iso8583-authorization-test-cases.md) · [Specification](06-iso8583-authorization.md) · [Closure gate](SPEC-CLOSURE-GATE.md).

**Status: OPEN — evidence reconciliation required.** A successful CI workflow is not proof that every acceptance criterion is covered.

| CI run | Tested commit | Observed workflow outcome | Scope/limitations |
| --- | --- | --- | --- |
| [#195](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43421737455) | Historical increment | PASS as recorded in specification | Domain model, policy and mocked adapter; no REST or persisted replay proof |
| [#205](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43424438571) | `2a195018cb974667ca2481597a0178398c80b88e` | PASS (GitHub Actions) | Does not verify later PostgreSQL tests |
| [#207](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43425635493) | `4d01525b81a03da793deb111eb9a37b41cdc6f8e` | PASS (GitHub Actions) | Predates subsequent concurrency increment |
| [#208](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43426501321) | `7a8051ddff8024e31ff1db6336d177c3518afc74` | PASS (GitHub Actions) | Exact per-test evidence not yet reconciled |
| [#209](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43426538131) | `5aa59ea8aa44f494e34b2ea118e2aeb4d963791c` | PASS (GitHub Actions) | Latest observed pre-documentation code head; inspect job summaries/artifacts for exact test counts and skips |

## Known limitations and required verification

- No implemented REST endpoint/contract or full ATM/ISO wire integration.
- No actual funds reservation/debit or production issuer connectivity.
- Production DDL exists as review-only SQL and has not been deployed.
- Process crash/restart, STAN reuse/retention, full concurrency edge cases and operational failure policies remain unverified or undecided.
- The new closure-policy/documentation commits postdate CI #209. Obtain a new green run for the actual target head and reconcile exact test results before closure.

Do not infer production readiness, exactly-once effects or complete ISO 8583 compatibility from these CI results.

## CI #209 job and artifact inspection — 2026-11-13

GitHub Actions API confirms all four jobs **success**: Build, Test & Coverage; Mutation Testing (PIT); Frontend Build & Tests; Terraform Format & Validate. Available (not expired at inspection): `surefire-reports`, `jacoco-report`, `pact-contracts`, `pit-mutation-report`. **The individual Surefire XML contents were not downloaded or inspected**, so test-by-test PASS counts and skips remain to be reconciled. This is workflow-level evidence, not per-scenario certification.

Current documentation branch has advanced beyond the code SHA tested by #209. A new head-commit CI result is required before closing the specification. No live REST contract or crash-recovery evidence has been established.

## New negative concurrency test — awaiting verification

Commit `5a73484f486d623f87ecd474a9e9d77527c4ef15` adds `simultaneousConflictingAuthorizationsRejectCollisionWithoutDuplicateEffects` against PostgreSQL Testcontainers. **Not yet CI verified**. Record the first CI run on this commit or a descendant, exact per-test result, and any failures before marking PASS. Earlier CI #209 cannot verify this test.

## CI #216 — concurrency regression verified (2026-11-13)

- **Source:** [CI #216](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43428683093); event: pull request; tested commit `5a73484f486d623f87ecd474a9e9d77527c4ef15`.
- **Result:** PASS, all four jobs: Build, Test & Coverage; Mutation Testing (PIT); Frontend Build & Tests; Terraform Format & Validate.
- **Backend job log:** fraud-service **281 tests, 0 failures, 0 errors, 1 skipped**; `FraudServiceIntegrationTest` **16 tests, 0 failures, 0 errors, 0 skipped**. The integration suite includes `simultaneousConflictingAuthorizationsRejectCollisionWithoutDuplicateEffects`, which was added on the exact tested commit. The job log establishes suite-level success; per-method Surefire XML has not been independently parsed.
- **Coverage:** JaCoCo reports `All coverage checks have been met`. The exact percentage was not extracted.
- **Skipped test:** `FraudEvaluationCompletedBrokerVerificationTest` in the regular fraud-service suite (broker-dependent). Other Pact verification execution in CI must be evaluated separately; green workflow is not proof that the skipped test ran in that suite.
- **Artifacts available at inspection:** `surefire-reports`, `jacoco-report`, `pact-contracts`, `pit-mutation-report`.
- **Boundary:** Tests simulate authorization and PostgreSQL transactions; no REST endpoint, issuer authorization, cash ledger, process-crash replay, production DDL migration, or end-to-end ATM functionality is demonstrated.
- **Head reconciliation:** Later documentation commits postdate tested SHA. Obtain fresh CI for current PR head before closure. **Closure status: OPEN**.

## SYSTEM-only JSON controller increment — CI pending

Added `SimulatedAuthorizationController` at `POST /api/v1/simulated-authorizations` with `SYSTEM` method authorization and synthetic JSON contract. Six MVC slice tests cover valid correlation, unauthenticated and unauthorized access, malformed MTI, collision and invalid currency. **No CI result yet for this increment.** It does not demonstrate a real issuer, cash dispense, live balance source, or PostgreSQL-backed HTTP end-to-end test. Existing global exception handler maps generic IllegalArgumentException to 409, so the controller deliberately converts input errors to HTTP 400; this remains subject to test verification.

## CI #221 failure and corrective action — 2026-11-13

- **Run:** [CI #221](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43431042466), tested source commit `bb245744a95cf9c38efae3ae385d6e8d0e935ed5`. **FAIL / not accepted as verification.**
- **Observed failing test:** `SimulatedAuthorizationControllerTest.missingKeyIsUnauthorized` encountered `NullPointerException` in the mocked `ApiKeyValidator` test setup at line 42, where a Java `switch` received `null` for a missing API key. The PIT job failed during Maven tests before mutation analysis could complete. The job log showed `287 tests, 0 assertion failures, 1 error, 31 skipped` in the PIT job's test phase; these figures are **not** the normal full backend suite result.
- **Fix:** Commit `3050dc9a418b72b669d505435c0caf8c5f742f66` adds explicit `null` handling in the mock to return `Optional.empty()` and allow the intended HTTP 401 assertion. Production authentication logic was not changed.
- **Verification:** FIX IMPLEMENTED / **NEW CI PENDING**. Do not change the test-case status to PASS until a new run verifies the fixed commit (or descendant) and all required jobs.

## CI #223 — verified REST contract regression (2026-11-13)

- **Run:** [GitHub Actions CI #223](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43431744539) — **PASS** (first attempt), tested source commit `3050dc9a418b72b669d505435c0caf8c5f742f66`.
- **Jobs:** Build, Test & Coverage; Mutation Testing (PIT); Frontend Build & Tests; Terraform Format & Validate — **all four passed**.
- **Standard backend execution:** fraud-service **287 tests, 0 failures, 0 errors, 1 skipped**. `SimulatedAuthorizationControllerTest`: **6 tests, 0 failures, 0 errors, 0 skipped**. The prior `missingKeyIsUnauthorized` test-fixture NPE from CI #221 is resolved in this source commit.
- **Coverage:** JaCoCo check reports `All coverage checks have been met` (exact percentage not extracted). Uploads included `surefire-reports`, `jacoco-report`, `pact-contracts`, `pit-mutation-report`; all present and unexpired at inspection.
- **PIT job distinction:** Its prerequisite Maven test execution recorded **287 tests, 0 failures, 0 errors, 31 skipped** (including Testcontainers integration tests); the mutation-testing job itself completed successfully. Do **not** conflate PIT's skips with the standard backend suite or claim integration tests were run as part of PIT.
- **Verification boundary:** These six HTTP tests use a mocked durable authorization service and do not establish PostgreSQL-backed HTTP end-to-end authorization, crash/restart replay, production DDL deployment, real funds handling or ISO 8583 wire compatibility.
- **Commit reconciliation:** PR #3's documentation head is later than tested code commit. This register update also advances the head; require fresh head verification and acceptance reconciliation before any completion/merge.

## Full HTTP → PostgreSQL integration (pending CI)

New `SimulatedAuthorizationHttpIntegrationTest.authenticatedHttpReplayAndCollisionPersistOneEvaluationAndOutbox` added at code commit `be95fa023fc38e207042e125d8ad1b9931a0cc87`. This test uses real HTTP and API-key authentication with Testcontainers PostgreSQL/Redis to assert response replay, collision and single evaluation/outbox persistence. **Not yet CI-verified**. Record exact test result, source commit, failures/skips and run link before marking PASS. Disposable JPA schema is not production DDL validation.

## CI #227 — failed infrastructure-dependent backend job (2026-11-13)

- [Run #227](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43433056054), code SHA `be95fa023fc38e207042e125d8ad1b9931a0cc87`: **FAIL**, Build, Test & Coverage failed; PIT, Frontend and Terraform jobs succeeded.
- **Observed standard backend result:** 288 tests, 0 failures, 1 error, 1 skipped. `SimulatedAuthorizationHttpIntegrationTest`: **1 test, 0 failures, 0 errors, 0 skipped**, proving the new real HTTP → PostgreSQL replay/collision scenario passed on this run.
- **Actual failing test:** Existing `FraudServiceIntegrationTest` (16 tests, 0 assertion failures, 1 startup error). Kafka Testcontainers image `confluentinc/cp-kafka:7.7.1` exited with code **126** and timed out waiting for Kafka startup. This is a CI container-startup failure, not a proven Spec 06 HTTP defect. Root cause of exit 126 has not been independently established.
- **Action:** Requested **rerun of failed jobs** for run #227, attempt 2. **Pending verification**; do not mark the overall workflow PASS until attempt 2 completes successfully.
- **Boundary:** Even after a green rerun, the production DDL, process crash/restart, and STAN/replay-retention questions remain open. CI #227 targets an earlier code commit than the latest documentation head.

## Unexpected-error log privacy regression — CI pending

Added `SimulatedAuthorizationControllerTest.unexpectedExceptionSuppressesSensitiveDataInHttpResponseAndLogs` and a sanitized unexpected-error handler to `SimulatedAuthorizationController`. The test uses a synthetic sensitive-data sentinel and inspects HTTP response and captured controller log events. **No passing CI evidence yet.** This verifies neither every log source nor all exception paths; the mandatory privacy closure gate remains incomplete.

## Additional 400/409 privacy regression and MDC review — CI pending

Added two tests ensuring that synthetic sensitive-data sentinels in `IllegalArgumentException` and `IllegalStateException` messages do not leak into HTTP 400/409 responses. **CI pending**. Source inspection confirms `ApiKeyAuthFilter` writes `clientName` to MDC and logs request URI, while the JSON encoder includes all MDC fields and throwable stack traces. No evidence yet establishes universal masking across MDC, exception handlers and all services. This remains an explicit closure blocker.

## CI #238 checkpoint and authentication-filter privacy increment

[CI #238](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43435021050) **PASS**, tested exact prior branch head `2051cd934444c823cdea93cc286315dd0478f404`. All four jobs passed. Backend logs: **291 tests, 0 failures, 0 errors, 1 skipped**; `SimulatedAuthorizationControllerTest` **9 passed**; `SimulatedAuthorizationHttpIntegrationTest` **1 passed**; `FraudServiceIntegrationTest` **16 passed**; JaCoCo gate met. This verifies the earlier controller privacy tests, **not** the subsequent filter changes.

Following this checkpoint, `ApiKeyAuthFilter` was changed to avoid logging/reflection of untrusted request paths. Two new `ApiKeyAuthFilterPrivacyTest` cases verify synthetic path marker suppression and `clientName` MDC lifecycle. **New changes: CI PENDING.** The broad closure requirement for other MDC fields, JSON encoder output, and exception paths remains OPEN.

## CI #240 failure — privacy test Jackson fixture (resolved in code; CI pending)

[CI #240](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43444390645) **FAIL** at commit `70166383cde105c102af3537bcac462ab5fa29b6` (attempt 1). **Build, Test & Coverage**: 293 tests, 0 assertion failures, 1 test error, 1 skipped. **Mutation Testing (PIT)** also failed during its test phase. Frontend and Terraform jobs passed. The sole reported test error was `ApiKeyAuthFilterPrivacyTest.unauthorizedRequestDoesNotLogOrReflectSensitiveRequestPath`: its test-only plain Jackson `ObjectMapper` could not serialize the `Instant` in `ErrorResponse.timestamp` (missing Java time module). This was a test fixture setup error, **not proof that a sensitive value leaked**. Test-only fix commit `a1c4588017a4240dba29f2d1daa589c2f5e64819` registers `JavaTimeModule` on both test-created mappers; production serialization and privacy assertions are unchanged. **Fix awaiting CI verification.** Earlier CI success cannot verify this later fix.

## CI #243 — authentication-filter privacy fix verified

[CI #243](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43445232472) **PASS** (attempt 1) on exact commit `a1c4588017a4240dba29f2d1daa589c2f5e64819`. All four jobs passed: **Build, Test & Coverage**, **Mutation Testing (PIT)**, **Frontend Build & Tests**, **Terraform Format & Validate**. This verifies the corrected Jackson Java-time fixture and the authentication-filter privacy tests at that SHA. The later documentation-only commit is not the tested head; do not equate historical CI with the latest branch SHA. **Spec 06 stays OPEN** pending wider logging/MDC/exception-path coverage and the remaining closure criteria.

## TC-06-017 implementation checkpoint — CI pending

The synthetic authorization controller now maps Spring `QueryTimeoutException` and `CannotAcquireLockException` to generic HTTP **503** with an explicit **unknown/unconfirmed** outcome and identical-retry guidance. Two MVC slice tests assert this contract, absence of a definitive simulated decline and non-disclosure of a synthetic sensitive marker. **No passing CI evidence yet for this increment.** It does not prove crash-after-commit recovery or actual PostgreSQL timeout handling; existing durable replay integration tests cover committed identical retries in a running application.

## CI #254 — TC-06-017 timeout/unknown-outcome contract verified

[CI #254](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43449946489) **PASS** on exact commit `38ae77ab77f3cc0e73f656e8ab38f247841b2ab3`. All four jobs passed: Build, Test & Coverage; Mutation Testing (PIT); Frontend Build & Tests; Terraform Format & Validate. Standard fraud-service backend **295 tests, 0 failures, 0 errors, 1 skipped**; JaCoCo reported all coverage checks met. This verifies compilation and execution of the two newly added controller tests in the full passing suite. CI #251 failed earlier because malformed Java string literals prevented test compilation; the fix is included in #254. These mocked-service tests verify HTTP 503 unknown-outcome behaviour for `QueryTimeoutException` and `CannotAcquireLockException`, not a real PostgreSQL timeout or JVM restart. The documentation update is later than the tested SHA.

## TC-06-018 lost-response retry increment — CI pending

Added a Testcontainers-backed real HTTP test for committed-response recovery when the client discards the original successful response. The retry uses a separate HTTP client and checks replay/evaluation/outbox persistence. **No passing CI evidence yet.** This demonstrates an application-level lost-response scenario only; it does not prove process termination/restart or network-fault recovery.

## CI #257 — TC-06-018 committed-response replay verified

[CI #257](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43451243517) **PASS**, exact tested commit `4a7aff9408cd7f81eb8ffb9a6f23fa13a0740281`. All four jobs passed: Build/Test/Coverage, PIT, Frontend, Terraform. Standard fraud-service suite **296 tests, 0 failures, 0 errors, 1 skipped**; JaCoCo checks met. `SimulatedAuthorizationHttpIntegrationTest` **2 tests, 0 failures, 0 errors, 0 skipped**, including TC-06-018. [CI #256](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43451205280) also PASS at implementation commit `58daa497282432c4039aa046cb3a13293a2098ea`. **Boundary:** test discards a successfully received first HTTP response and retries using a separate client; no process termination/restart, transport drop or commit-before-response fault injection. S06-D04 remains partially verified.

## TC-06-019 context-restart test implementation — CI pending

Implementation commit `f4748cb4c9e0462af2697d4625f98351e2705aae` adds two sequential independent Spring Boot embedded-server contexts over one retained PostgreSQL Testcontainer, with schema creation on first startup and schema validation on second. Test checks identical HTTP replay and one evaluation/outbox record. **No passing CI evidence yet**; context restart is not JVM kill/restart or post-commit pre-response fault injection.

## CI #260 / #261 — TC-06-019 startup failure; correction awaiting CI

[CI #260](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43452898297) at commit `f4748cb4c9e0462af2697d4625f98351e2705aae` and [CI #261](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43452926704) at commit `e56688a9c24b23298390f37c6942f78050c68274` failed the Build/Test/Coverage job on `SimulatedAuthorizationContextRestartIntegrationTest.committedReplaySurvivesClosingAndReopeningApplicationContext`: first manually launched Spring context attempted `localhost:5432` rather than the Testcontainers JDBC endpoint. #261: 297 backend tests, 0 failures, 1 error, 1 skipped; PIT, Frontend and Terraform jobs passed. This was a startup configuration error, not a replay assertion failure. Fix commit `08d17a6be355e70b056a3a70e101b8295754d10a` passes the test settings as Spring command-line arguments to override application defaults. **Fix CI pending; TC-06-019 remains unverified.**

## CI #263 — TC-06-019 context restart verified (PASS)

[CI #263](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43453943839) **PASS** at exact tested commit `28341beaff9b8a6fd45a7d8d7891587724432270`. All four jobs passed: Build/Test/Coverage, Mutation Testing (PIT), Frontend, Terraform. Fraud-service suite: **297 tests, 0 failures, 0 errors, 1 skipped**; JaCoCo checks passed. `SimulatedAuthorizationContextRestartIntegrationTest`: **1 test, 0 failures, 0 errors, 0 skipped**. [CI #262](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43453924179) also **PASS** at fix commit `08d17a6be355e70b056a3a70e101b8295754d10a`. **Scope:** independent Spring contexts sequentially share retained PostgreSQL data, with schema validation on second startup. **Not demonstrated:** OS process kill/JVM restart, a crash precisely between DB commit and HTTP response, or Kafka downstream deduplication. Prior CI #260/#261 startup errors were corrected.

## SEC-X01 / SEC-X02 source inspection and first mitigation — CI pending

Source inspection of `GlobalExceptionHandler`, `ApiKeyAuthFilter` and `logback-spring.xml` found raw request URI and exception-message propagation in multiple global handler responses/logs and throwable serialization in the general handler; these remain **SEC-X01 OPEN**. The API-key filter's invalid-key path uses a fixed message/path and cleans `clientName` MDC after authenticated requests, consistent with previously scoped tests.

For SEC-X02, `logback-spring.xml` previously allowed the Logstash JSON encoder to include arbitrary MDC keys. Commit `a685977827fbb673dd7486b8de20c2bdc9dc9b11` adds explicit MDC key allowlisting (`traceId`, `spanId`, `clientName`, `transactionId`, `customerId`). **CI pending; no final JSON encoder sentinel test yet.** This mitigation does not sanitize values within allowlisted fields, redact log messages, or prevent throwable serialization. Both SEC-X01 and SEC-X02 remain open pending targeted tests, review and risk disposition.

## CI #265–#269 — jobs fail before runner steps (2026-11-14)

[CI #269](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43563102992), head `8448075f966b439aeda14908e1c615270a7b609d`, **FAIL**. [CI #265](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43562464417), head `d56064738d7b52202d70e5469189845d2bf1b06b`, also **FAIL**; intermediate #266–#268 likewise failed. In inspected #265 and #269 GitHub Actions API job records, **all four jobs** (backend, PIT, frontend, Terraform) ended in approximately 1–2 seconds with **empty step arrays and no assigned runner name**. Job-log retrieval for #269 returned a missing-blob/404 error. This is consistent with a pre-execution Actions/runner/account/workflow scheduling issue; **specific cause unconfirmed**. No Java compilation, tests or Terraform execution is evidenced by these failed runs.

**Disposition:** No PASS claim for `a6859778` JSON MDC configuration or `bebb9afd` TC-06-020 test. Inspect GitHub Actions run UI/annotations, runner availability and account/billing/usage restrictions, then rerun at an exact head SHA. The last verified green run remains [CI #264](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43454970224) at `c9a869920bcc39b5ba5179d382919c411db38c26`. SEC-X01/SEC-X02 and Spec 06 closure remain OPEN.

## SEC-X01 follow-up — generic path correction and log-event regression (CI pending)

Source review after `a75c838b` found accidental leading whitespace in generic error paths (`" /api"`). Corrected to `"/api"` and removed obsolete path logging placeholders at `566165f41b5c113c8ca18f595a2ab93bbcabaf0e`. `GlobalExceptionHandlerPrivacyTest.unexpectedErrorDoesNotLogSensitiveExceptionDetails` added at `9856258f0e47c995ef2ec8d5041048a8558d3c75`; asserts the captured Logback event has no synthetic sensitive exception message and no throwable proxy. **CI PENDING.** Does not prove privacy of other loggers or encoded production JSON.

[CI #270](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43563406464) through [CI #273](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43563596730) also report failures; the prior #270 job metadata shows empty step arrays and no runner assignment. No regression PASS claims until executable CI results exist.

## CI cost control — PIT on demand (2026-11-14)

To limit GitHub-hosted runner usage under the owner's $12 monthly Actions budget, automatic `.github/workflows/ci.yml` PR/main jobs no longer include PIT (`0daf6cdc24212d3d77544c13502fbd1b4085baaa`). The same PIT command, Java 25 runner with Java 22 compile target, and mutation-report upload are preserved in `.github/workflows/pit-mutation.yml` with `workflow_dispatch` only (`6c6b0797b1dc441b06f58d5e4d7373da7379997e`).

**Policy:** Run PIT intentionally for significant fraud/authorization decision logic changes, before applicable release or closure when mutation evidence is required, and when the available budget permits. Manual PIT is **not automatically covered** by a green standard CI run; record its exact run URL and SHA separately. GitHub may require the workflow file to be present on the default branch before manual dispatch becomes available in the Actions UI; do not merge PR #3 merely to enable dispatch. Existing Spec 06 acceptance and closure requirements remain unchanged.

## CI #279 regression triage and security follow-up (2026-11-14)

[CI #279](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43566540753) executed at `87a169cab736fdd08690d6a06a600e6a4c69e162`: frontend and Terraform jobs PASS, backend FAIL (fraud-service **301 tests, 4 failures, 0 errors, 1 skipped**). PIT was not run, per the on-demand policy. Failures: two `SimulatedAuthorizationControllerTest` timeout/lock tests expected the safe phrase `outcome unknown` but the global `ResponseStatusException` handler emitted only `Service Unavailable`; `FraudRuleControllerTest.updateConfig_unknownRule_returns404` and `FraudEvaluationControllerTest.findById_invalidUuidFormat_returns400` expected previous detailed error text rather than sanitized messages.

Fixes: `8bf1f0deb7bf189df6f89f646707b0d50cef2925` restores safe generic HTTP 503 `outcome unknown; retry identical request`; `dae0664c37831c542c3bfb5158c3fdc98fd725a3` and `3abb4f05d7cbb551b039d0537c0ffd7c15d7c8a2` align two tests to sanitized 404/400 contracts; `f30ce9fd03057f4b303b8787b66a1fca7332fb89` adds `GlobalExceptionHandlerPrivacyTest.retryableDatabaseTimeoutPreservesSafeUnknownOutcomeContract` asserting the 503 body preserves recovery guidance without reflecting a synthetic exception sentinel.

**Status:** fixes implemented, exact-head CI PENDING; #280–#282 were in progress when checked. Changing public 400/404 messages remains an API compatibility decision, not automatically accepted merely because tests are updated. SEC-X01/X02 and overall closure remain OPEN.

## CI #286 — exact-head green checkpoint (2026-11-14)

[CI #286](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43567425935) completed **SUCCESS** at exact branch commit `6a960f6d0bb9071bd64c77c3f2f1729723934004`. Jobs: backend Build, Test & Coverage **PASS**; Frontend Build & Tests **PASS**; Terraform Format & Validate **PASS**. Fraud-service Surefire summary: **302 tests, 0 failures, 0 errors, 1 skipped**. JaCoCo reported **all coverage checks met**. Maven reactor reported **BUILD SUCCESS**. PIT is manual-only and **was not executed** in this run. This verifies the committed security/HTTP regression corrections through that SHA, superseding CI #279–#284 failures; it does not establish crash-after-commit SIGKILL, real PostgreSQL/network fault injection, production DDL migration execution, replay-identity reuse, or full cross-service privacy certification.

**Closure disposition: OPEN.** S06-D04 abrupt process termination, S06-D05 production-like retention/reuse policy, S06-D06 independently applied schema validation, and API error-message compatibility review remain explicit gates or limitations. PR #3 stays draft/unmerged pending review and approval.

## CI #296 — post-commit response gate and independent replay DDL verified (2026-11-14)

- **Run:** [CI #296](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43568982492)
- **Exact tested commit:** `42ab525c70eb21caf0ba789a0ff9fd94d86195dd`
- **Overall:** SUCCESS; backend Build, Test & Coverage, Frontend Build & Tests, and Terraform Format & Validate all SUCCESS.
- **Backend:** 304 tests, 0 failures, 0 errors, 1 skipped; JaCoCo check passed.
- **TC-06-022 prerequisite:** `SimulatedAuthorizationHttpIntegrationTest` ran 3 tests, 0 failures/errors/skips, including `committedRowsAreVisibleWhileHttpResponseIsWithheld`. Missing test header fixed at `510ca9f91de8592d3bd3f223682c2050eb5a58ce`. **Only the post-commit visibility subtest is PASS**; true child-JVM termination/restart remains NOT IMPLEMENTED.
- **TC-06-023 prerequisite:** `AuthorizationReplayDdlIntegrationTest` ran 1 test, 0 failures/errors/skips, executing reviewed replay DDL independently in PostgreSQL and testing constraints. **Only replay-table DDL subtest is PASS**; complete independently applied schema and Hibernate `validate` remain NOT IMPLEMENTED.
- **Historical failures:** CI #290–#294 failed due to missing `X-Spec06-Test-Pause` header in the new test; CI #295 and #296 both succeeded after the correction. Earlier failure evidence is retained; it is not rewritten as a pass.
- **Scope:** Spec 06 remains OPEN; PR #3 remains draft/unmerged; PIT is manual-only and not part of this run.

## CI #305 — independent full-schema validation verified (2026-11-14)

- [CI #305](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571098748), exact commit `93fda32603f86bd27f3dfe8feacfc13d36cbce27`: overall SUCCESS.
- `AuthorizationIndependentSchemaIntegrationTest`: **1 test, 0 failures, 0 errors, 0 skipped** (5.521 s). The test executes `docs/sql/06-independent-test-schema.sql` through JDBC before application startup, boots Spring/Hibernate with `ddl-auto=validate`, then verifies authenticated authorization replay and one replay/evaluation/outbox record.
- Backend suite: **305 tests, 0 failures, 0 errors, 1 skipped**; JaCoCo check and build SUCCESS. Frontend and Terraform also SUCCESS.
- **Scope:** TC-06-023 independently applied complete-schema fixture plus Hibernate validation and positive replay is CI PASS. The later explicit rollback assertion (commit `20886318`) is **not covered by CI #305** and remains pending its own run. The SQL fixture is not an approved production migration.
- **TC-06-022:** separate-process JVM crash/recovery tests were added after this run and remain CI PENDING. Do not claim crash recovery from CI #305.

## CI #306 — independent-schema rollback assertion verified (2026-11-14)

[CI #306](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571208511) **SUCCESS**, exact branch head `208863186eab84d63079e4b8fae2246eca3f7aa6`. `AuthorizationIndependentSchemaIntegrationTest`: **1 test, 0 failures/errors/skips** (4.982 s). Its expanded implementation applies independent SQL, inserts a replay snapshot inside a JDBC transaction, rolls back, checks absence from a separate connection, starts Spring with Hibernate `ddl-auto=validate`, and verifies authenticated authorization/replay with one durable replay/evaluation/outbox row. Backend **305 tests, 0 failures, 0 errors, 1 skipped**; build SUCCESS. The SQL remains a test fixture, not an approved production migration. TC-06-022 child-JVM crash/restart implementation was committed after this run and is not covered by CI #306.

## TC-06-022 real JVM crash/recovery — CI #308 failure superseded by CI #309 PASS (2026-11-14)

- [CI #308](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571350001) **FAILED** at commit `4e5410c01282fa06d74d43b65d121904f6f2f9b7`: `AuthorizationJvmCrashRecoveryIntegrationTest` asserted that an HTTP future remained incomplete *after* killing the server JVM. The connection can complete exceptionally on process termination, so that post-kill assertion was invalid. This is a harness assertion issue, not demonstrated replay loss.
- Commit `ab63b9f51c9cda5382a741259a00d57add7a805f` removed the post-kill future assertion while preserving the pre-kill no-response check, independent committed DB row checks, forced process death, fresh-JVM boot with Hibernate validate, identical retry and single replay/evaluation/outbox checks.
- [CI #309](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571359577) **PASS** at exact commit `ab63b9f51c9cda5382a741259a00d57add7a805f`. `AuthorizationJvmCrashRecoveryIntegrationTest`: **1 test, 0 failures, 0 errors, 0 skipped**, 28.29 s. Backend **306 tests, 0 failures, 0 errors, 1 skipped**; JaCoCo, frontend and Terraform SUCCESS.
- **Disposition:** TC-06-022 real JVM commit-before-HTTP-response recovery **CI VERIFIED** for the test's synthetic request, durable PostgreSQL state and fresh-JVM replay. Does not establish real Kafka outbox publication recovery (Spec 05 TC-05-013), exactly-once Kafka delivery, production retention/identity reuse or migration approval. PR #3 remains draft.


## P0 close-out evidence and release boundary — 2026-11-14

- **Latest independently confirmed standard CI:** [#386](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43641883662), **SUCCESS**, tested exact commit `50f1873ea1c7c7843300df9cd28333500ddfed16`. This verifies the workflow result at that SHA, not the later documentation synchronization commits or a manually dispatched PIT run. Job-specific Surefire totals for #386 were not retrieved in this reconciliation and are not invented.
- **Distinct verified acceptance:** [#309](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571359577), TC-06-022, real child JVM crash/replay; [#306](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571208511), TC-06-023, independent disposable SQL/rollback/Hibernate validate; [#286](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43567425935), safe retryable HTTP 503 and regression fixes. Refer to earlier sections for exact SHA and test counts.
- **Security source inventory:** `StructuredLoggingPrivacyTest.jsonEncoderOmitsUnexpectedMdcKeys` checks encoded JSON omission of an unexpected MDC key; `ApiKeyAuthFilterPrivacyTest` checks unauthorized path suppression and MDC cleanup; `GlobalExceptionHandlerPrivacyTest` checks several generic error paths and absence of sensitive throwable logging. These are bounded assertions, not proof of global production log redaction. The production JSON configuration explicitly allowlists operational MDC keys but still supports throwable serialization; allowlisted values and unrelated logger messages are not exhaustively covered.
- **Remaining formal gate:** the branch changed after CI #386 for documentation reconciliation; verify the exact new head, review the narrowed P0 exclusions and obtain explicit approval before closure/merge. PR #3 remains draft. No production deployment, issuer authorization, full ISO wire profile, real cardholder-data handling, terminal/STAN identity reuse or production schema migration claim.
- **Next-spec dependency:** Spec 07 should reuse Spec 06's correlated authorization result and Spec 05's existing evaluation/outbox. Do not reimplement request replay or outbox crash/retry tests; introduce ATM state-machine and dispense-only acceptance tests under TC-07.


## Formal acceptance verification — CI #391 and owner approval (2026-11-14)

- **Workflow:** [GitHub Actions CI #391](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43643646629), run ID `43643646629`, exact tested commit `1753351d9b4503fa82fd2bc338a2d286927d80f9`, overall **SUCCESS**.
- **Jobs:** `Build, Test & Coverage` SUCCESS; `Frontend Build & Tests` SUCCESS; `Terraform Format & Validate` SUCCESS. No job-level test totals extracted for this run; do not invent them. Manual PIT is not asserted as part of #391.
- **Scope:** all prior branch code and tests through the tested merge commit, including default Spec 05 outbox regression suite and Spec 06 authorization tests. Subsequent closure-record commits are documentation-only and not individually CI-verified.
- **Owner decision:** explicit approval to close narrowed Spec 06 P0 with the recorded exclusions and merge PR #3 into `main`. This is not production deployment approval, production migration sign-off, lease publisher acceptance, or downstream exactly-once certification.
