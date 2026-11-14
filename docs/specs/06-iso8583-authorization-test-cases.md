# Spec 06 — Test-case catalogue (reconciliation in progress)

Related: [Specification](06-iso8583-authorization.md) · [Evidence](06-iso8583-authorization-test-evidence.md) · [Closure gate](SPEC-CLOSURE-GATE.md).

**Status:** Preliminary inventory from source paths at commit `5aa59ea8aa44f494e34b2ea118e2aeb4d963791c`. Test-class existence is not proof of scenario coverage or a passing test. Detailed method-level inspection and exact scenario mapping are still required.

| ID | Test class found in source | Intended area | Coverage assessment |
| --- | --- | --- | --- |
| TC-06-001 | `IsoAuthorizationModelTest` | ISO-like field validation and response correlation | PRESENT; methods and edge cases to reconcile |
| TC-06-002 | `SimulatedAuthorizationPolicyTest` | Synthetic authorization policy and fraud-decision precedence | PRESENT; methods to reconcile |
| TC-06-003 | `SimulatedAuthorizationWorkflowTest` | Internal fraud adapter mapping and error propagation | PRESENT; mocked boundary, not end-to-end |
| TC-06-004 | `AuthorizationReplayIdentityTest` | Replay key and request fingerprint collisions | PRESENT; methods to reconcile |
| TC-06-005 | `AuthorizationReplayEntityTest` | JPA mapping | PRESENT; not durable database proof |
| TC-06-006 | `DurableSimulatedAuthorizationServiceTest` | Replay coordination | PRESENT; mocked unit scope |
| TC-06-007 | `FraudServiceIntegrationTest` (Spec 06 methods) | PostgreSQL replay, rollback and simultaneous requests | Reported in specification; method-level and CI evidence reconciliation required |
| TC-06-008 | Not identified | External REST contract | NOT IMPLEMENTED / NOT VERIFIED |
| TC-06-009 | Not identified | Full-process restart, crash and recovery | NOT VERIFIED |
| TC-06-010 | Not identified | Production DDL deployment and schema validation | NOT VERIFIED |

## Required completion

For every implemented case, record requirement ID, exact test method, setup/preconditions, synthetic inputs, steps, expected and observed result, CI run/commit, and limitations. Distinguish skipped tests, untested paths, and accepted deferrals. Do not mark this catalogue complete until reconciled to the latest branch head.

## Source-method reconciliation — 2026-11-13

The following methods were inspected by name on branch commit `5a45b72add77c506307c86890a40b8e8a24d19de`. This is **source inventory**, not a per-method CI PASS assertion. CI #209 predates the documentation commits; the Surefire XML still requires individual-result reconciliation.

| Case | Exact executable test methods | Test level / boundary |
| --- | --- | --- |
| TC-06-001 | `IsoAuthorizationModelTest.preservesMinorUnitsAndStableCorrelation`; `rejectsMalformedAndZeroAmountRequests`; `rejectsMalformedResponses` | Unit; no wire codec |
| TC-06-002 | `SimulatedAuthorizationPolicyTest.approvesOnlyWhenFraudApprovedAndSimulatedFundsSufficient`; `declinesInsufficientFundsSeparatelyFromFraud`; `flaggedAndBlockedFailClosedEvenWithSufficientFunds`; `rejectsInvalidSyntheticBalanceAndNullFraudOutcome` | Unit; injected synthetic balance |
| TC-06-003 | `SimulatedAuthorizationWorkflowTest.delegatesToExistingFraudEvaluationAndPreservesCorrelation`; `propagatesFraudEvaluationFailureWithoutIssuingApproval` | Mocked fraud boundary |
| TC-06-004 | `AuthorizationReplayIdentityTest.identicalRequestsHaveSameKeyAndFingerprint`; `sameKeyWithDifferentAmountIsRejected`; `differentReplayKeyIsRejected` | Unit; synthetic identity profile |
| TC-06-005 | `AuthorizationReplayEntityTest.retainsImmutableResponseSnapshotFields` | Unit; not database schema validation |
| TC-06-006 | `DurableSimulatedAuthorizationServiceTest.firstRequestEvaluatesFraudAndStoresResponseSnapshot`; `identicalReplayReturnsCommittedResponseWithoutReevaluatingFraud`; `alteredContextWithSameKeyIsRejectedBeforeFraudEvaluation` | Mocked repository/lock behavior |
| TC-06-007 | `FraudServiceIntegrationTest.simulatedAuthorizationIdenticalReplayUsesCommittedResponseWithoutDuplicateOutbox`; `simulatedAuthorizationOuterRollbackRemovesReplayEvaluationAndOutbox`; `simultaneousIdenticalAuthorizationsSerializeAndCreateOneEvaluation` | Real PostgreSQL Testcontainer; no process crash |

**19 test methods identified.** Missing: REST contract tests, process-crash/restart recovery, production DDL deployment verification, retention/STAN reuse, and additional conflict/concurrency cases. No unsupported PASS claims. The older summary table above is preliminary and superseded by this method-level inventory.

## TC-06-011 — Concurrent conflicting context with same replay identity

- **Automation:** `FraudServiceIntegrationTest.simultaneousConflictingAuthorizationsRejectCollisionWithoutDuplicateEffects`.
- **Preconditions:** PostgreSQL Testcontainer; two independent transactions, same synthetic ISO request/replay key, same timestamp, different synthetic available balances.
- **Steps:** Release two executor tasks together; each calls the transactional authorization service with conflicting context; inspect both outcomes and database state.
- **Expected:** Exactly one successful simulated response and one `IllegalStateException` collision; exactly one replay snapshot, fraud evaluation and outbox row.
- **Status:** **PASS — CI #216**, [GitHub Actions run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43428683093), tested commit `5a73484f486d623f87ecd474a9e9d77527c4ef15`. `FraudServiceIntegrationTest` completed 16 tests with zero failures/errors/skips, including this test; the method-level Surefire XML has not been separately inspected. The test does not prove a process crash, REST contract, or realistic STAN retention.

## TC-06-012 — SYSTEM-only JSON authorization boundary (CI pending)

- **Automation:** `SimulatedAuthorizationControllerTest.systemRoleReturnsCorrelatedSyntheticResponse`, `missingKeyIsUnauthorized`, `analystRoleIsForbidden`, `malformedIsoFieldIsBadRequest`, `conflictingReplayIsConflict`, `unsupportedCurrencyIsBadRequest`.
- **Preconditions:** Spring MVC slice, mock durable authorization service and API-key validator; synthetic ISO request and context.
- **Expected:** Valid SYSTEM request returns correlated MTI 0110 response; absent credentials 401; FRAUD_ANALYST 403; invalid MTI 400; replay collision 409; invalid simulated currency profile 400. Invalid request must not invoke the service.
- **Boundary:** Mocked controller tests; not a real PostgreSQL-backed HTTP integration test. Endpoint is JSON, not ISO 8583 wire protocol. **IMPLEMENTED; CI PENDING.**

### TC-06-012 regression checkpoint — CI #221 failed

`missingKeyIsUnauthorized` failed with a mock-fixture `NullPointerException` (missing API key passed as `null` to a `switch`) in [CI #221](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43431042466). The test fixture was corrected in commit `3050dc9a418b72b669d505435c0caf8c5f742f66`; corrected behaviour is **awaiting CI verification**. Do not mark TC-06-012 PASS based on CI #221.

### TC-06-012 — confirmed CI #223 regression result

**PASS at source commit `3050dc9a418b72b669d505435c0caf8c5f742f66`** — [CI #223](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43431744539), `SimulatedAuthorizationControllerTest` **6 run, 0 failed, 0 errors, 0 skipped**. The missing-key 401 regression is now verified. This supersedes the earlier `CI PENDING` note for the fix and the historical CI #221 failure. MVC slice tests mock durable persistence; no end-to-end PostgreSQL-backed HTTP assertion is claimed. Reference [verification evidence](06-iso8583-authorization-test-evidence.md).

## TC-06-013 — Authenticated HTTP replay against PostgreSQL (new; CI pending)

- **Automation:** `SimulatedAuthorizationHttpIntegrationTest.authenticatedHttpReplayAndCollisionPersistOneEvaluationAndOutbox`.
- **Preconditions:** Full Spring Boot random-port HTTP server, API-key authentication with SYSTEM client seeding, PostgreSQL 16 and Redis Testcontainers; scheduled outbox publication disabled. The test creates a disposable schema with `ddl-auto=create-drop` and does not validate production migration deployment.
- **Steps:** Send a synthetic JSON authorization with valid API key; resend identical payload; send conflicting synthetic available balance with same replay identity; query replay, fraud evaluation and outbox repositories.
- **Expected:** First and repeated response HTTP 200 with identical correlated response; conflicting request HTTP 409; one replay snapshot, one persisted evaluation and one outbox event.
- **Status:** IMPLEMENTED in commit `be95fa023fc38e207042e125d8ad1b9931a0cc87`, **CI PENDING**. No claims about process crash/restart, issuer balances or full ISO wire support.

## TC-06-014 — Sensitive-data suppression on unexpected authorization errors (CI pending)

- **Automation:** `SimulatedAuthorizationControllerTest.unexpectedExceptionSuppressesSensitiveDataInHttpResponseAndLogs`.
- **Setup:** Mocked authorization service throws a synthetic RuntimeException whose message contains a sentinel customer identifier; attach an in-memory Logback appender to the authorization controller.
- **Expected:** HTTP 500 body does not expose the sentinel; controller log message and throwable proxy do not expose the sentinel. Assertions use AssertJ (not JVM-disabled `assert`).
- **Implementation:** Unexpected RuntimeExceptions are translated to a generic error and a non-sensitive structured log message, without logging the original exception/stack trace in the controller. **CI PENDING.**
- **Limitations:** Covers the controller's unexpected-error path only, not all services, MDC fields, third-party libraries, all request/response logging or full JSON encoder output. Broader privacy gate remains OPEN.

## TC-06-015 — Sensitive exception details suppressed in 400 and 409 responses (CI pending)

- **Automation:** `SimulatedAuthorizationControllerTest.invalidInputExceptionDoesNotExposeSensitiveData` and `replayCollisionExceptionDoesNotExposeSensitiveData`.
- **Input:** Downstream `IllegalArgumentException` or `IllegalStateException` with synthetic customer/payment sentinel in the exception message.
- **Expected:** HTTP 400/409 respectively; sentinel absent from response. These tests do not assert log content or cover third-party stack traces. **CI PENDING**.

**Privacy review observation:** `ApiKeyAuthFilter` places `clientName` in MDC and logs the raw request URI for unauthorized requests. `logback-spring.xml` automatically includes all MDC fields and serializes throwable stack traces in JSON. Therefore full logging privacy cannot be certified from the controller-only tests. Review whether `clientName` is a safe pseudonym and whether any request URI/path variable can carry customer or payment data; add explicit negative log tests before closure.

## TC-06-016 — Unauthorized path and MDC privacy (CI pending)

- **Automated tests:** `ApiKeyAuthFilterPrivacyTest.unauthorizedRequestDoesNotLogOrReflectSensitiveRequestPath` and `authenticatedClientMdcIsClearedAfterRequest`.
- **Security change:** The authentication filter no longer logs the untrusted raw request URI for rejected credentials and returns a fixed `/api` error path rather than reflecting an attacker-controlled path.
- **Assertions:** A synthetic sensitive path marker is absent from the HTTP 401 body, captured authentication-filter log messages and captured MDC values; the authorized request sees the expected client MDC value inside the filter chain, and it is removed after the chain returns.
- **Status:** IMPLEMENTED, CI PENDING. Coverage is restricted to the authentication filter and does not prove universal MDC masking, all exception paths, or complete log JSON output sanitization.

## Verification status reconciliation — 2026-11-13

This section records the latest observed verification results for cases that have older implementation-time status notes above. The earlier entries remain as chronological history.

| Case | Observed result | Evidence | Coverage boundary |
| --- | --- | --- | --- |
| TC-06-012 | PASS | [CI #223](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43431744539), commit `3050dc9a418b72b669d505435c0caf8c5f742f66`; [CI #238](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43435021050), commit `2051cd934444c823cdea93cc286315dd0478f404` | Controller MVC slice and role/validation checks |
| TC-06-013 | PASS | CI #238, commit `2051cd934444c823cdea93cc286315dd0478f404`; HTTP integration test: 1 passed | Authenticated HTTP and disposable PostgreSQL persistence |
| TC-06-014 | PASS | CI #238; controller suite: 9 passed | HTTP 500 and controller log-event privacy sentinel |
| TC-06-015 | PASS | CI #238; controller suite: 9 passed | HTTP 400/409 response privacy sentinels |
| TC-06-016 | PASS | [CI #243](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43445232472), commit `a1c4588017a4240dba29f2d1daa589c2f5e64819`; four workflow jobs passed | Unauthorized request-path log/response sentinel and `clientName` MDC cleanup |

**Observed limitations:** These results do not establish privacy across every application logger, arbitrary MDC field, global exception stack trace, or the complete JSON encoder output. Spec 06 also has separate outstanding acceptance criteria and remains OPEN. CI #240 recorded a Jackson test-fixture error subsequently corrected and verified by CI #243. Historical CI runs verify their respective source commits rather than later documentation revisions.

## TC-06-017 — Unconfirmed database outcome is not a decline (CI pending)

- **Automated tests:** `SimulatedAuthorizationControllerTest.databaseQueryTimeoutReturnsRetryableUnknownOutcomeNotDecline` and `databaseLockFailureReturnsRetryableUnknownOutcomeNotDecline`.
- **Input:** Mocked durable service throws Spring `QueryTimeoutException` or `CannotAcquireLockException`.
- **Expected:** HTTP **503 Service Unavailable**, generic message indicating outcome unknown and identical retry, no synthetic sensitive exception sentinel in response and no simulated DE39 fraud/funds decline.
- **Boundary:** Controller-level mocked-service contract only. This does not simulate a process crash, actual PostgreSQL lock timeout, network disconnect, or prove that the server knows whether an earlier commit succeeded. No client retry automation or durable UNKNOWN database state is introduced.
- **Status:** IMPLEMENTED; CI PENDING.

### TC-06-017 verification checkpoint

**PASS — [CI #254](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43449946489)** at commit `38ae77ab77f3cc0e73f656e8ab38f247841b2ab3`: all four jobs passed; standard fraud-service suite 295 tests, 0 failures, 0 errors, 1 skipped. This supersedes the implementation-time CI PENDING entry for the two mocked-controller tests. No real database failure injection or restart is demonstrated.

## TC-06-018 — Recovery of committed authorization after client discards response (CI pending)

- **Automation:** `SimulatedAuthorizationHttpIntegrationTest.committedAuthorizationCanBeRecoveredWhenCallerDiscardsFirstResponse`.
- **Setup:** Real Spring Boot HTTP server, SYSTEM API key, PostgreSQL and Redis Testcontainers; outbox publisher disabled to inspect persisted records.
- **Steps:** Submit unique synthetic authorization, discard the successful response from the client's perspective, verify committed replay row, retry identical payload through a separate HTTP client, compare response with persisted code and inspect evaluation/outbox rows.
- **Expected:** Retry returns HTTP 200 with the committed correlated response; exactly one evaluation and one outbox row for the replay identity.
- **Boundary:** The first HTTP call completes and its response is deliberately discarded. This is not a JVM/process crash, network interruption, service restart, or commit-before-response fault injection. The latter remain open under S06-D04.
- **Status:** IMPLEMENTED; CI PENDING.

### TC-06-018 verification checkpoint

**PASS — [CI #257](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43451243517)** at exact commit `4a7aff9408cd7f81eb8ffb9a6f23fa13a0740281`. `SimulatedAuthorizationHttpIntegrationTest`: 2 tests, 0 failures/errors/skips. Standard fraud-service suite: 296 tests, 0 failures, 0 errors, 1 skipped. The original implementation-time CI PENDING note is historical. Scope remains a lost-response simulation, not a process-restart test.

## TC-06-019 — Persisted authorization recovery across application-context restart (planned; not implemented)

- **Purpose:** Establish a distinct restart boundary beyond TC-06-018's client-discarded-response scenario.
- **Preconditions:** One PostgreSQL Testcontainer and Redis Testcontainer remain running across two **separate** Spring Boot application-context lifecycles; a deterministic synthetic request/context and API key are available. The database schema must not be dropped between lifecycles.
- **Steps:** (1) Start context A with test-only schema creation and the outbox publisher disabled. (2) Submit the request via authenticated HTTP; verify replay, evaluation and outbox records committed. (3) Close context A. (4) Start context B against the **same PostgreSQL database** with `spring.jpa.hibernate.ddl-auto=validate`, not `create-drop`. (5) Retry the identical HTTP request through context B. (6) Compare the response and count persisted records.
- **Expected:** Context B returns the exact original correlated response; one replay row, one evaluation and one outbox row exist for that identity. No second fraud evaluation is performed.
- **Safety:** Avoid reusing the existing `@SpringBootTest` context with `create-drop` for this scenario, because closing it may delete the schema. Isolate startup/shutdown and test data from other integration tests.
- **Boundary:** Closing/restarting Spring contexts within one test JVM is **not** equivalent to a JVM/process crash. A separate process-termination/fault-injection test would still be required for that stronger claim.
- **Status:** PLANNED; NO IMPLEMENTATION OR CI EVIDENCE.

### TC-06-019 implementation checkpoint — CI pending

Added `SimulatedAuthorizationContextRestartIntegrationTest.committedReplaySurvivesClosingAndReopeningApplicationContext`: one PostgreSQL and Redis container are retained while two independent embedded-server Spring contexts run sequentially. First context creates schema without dropping on close; second uses Hibernate `validate`, sends identical HTTP request and verifies replay/evaluation/outbox counts. The test is conditional on Docker availability. **CI PENDING**. This is a Spring application-context restart within the same JVM, not abrupt process termination.

### TC-06-019 verification checkpoint — PASS

[CI #263](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43453943839) **PASS**, tested commit `28341beaff9b8a6fd45a7d8d7891587724432270`. `SimulatedAuthorizationContextRestartIntegrationTest` executed 1 test with 0 failures/errors/skips; overall fraud-service suite 297 tests, 0 failures, 0 errors, 1 skipped. This supersedes the earlier CI-pending implementation note. **Boundary:** two application-context lifecycles within one JVM, not an abrupt JVM/process termination.

## TC-06-020 — Encoded JSON MDC allowlist (CI pending)

- **Automation:** `StructuredLoggingPrivacyTest.jsonEncoderOmitsUnexpectedMdcKeys`.
- **Input:** A real `LogstashEncoder` encoding a Logback event with an allowlisted trace identifier and an unexpected MDC key containing a synthetic sensitive sentinel.
- **Expected:** JSON includes the allowed trace identifier, omits the unexpected key, and does not contain the sentinel.
- **Implementation:** Commit `bebb9afdb16bcc0723f4731f5efbeeba80ae9432`. **CI PENDING.**
- **Boundary:** The test configures the encoder with the same explicit key list as the XML; it does not load/verify the production XML, sanitize allowlisted values, or cover message/throwable contents. SEC-X02 remains partially verified pending broader review.

## TC-06-021 — Global exception-handler sensitive path and message suppression (CI pending)

- **Automation:** `GlobalExceptionHandlerPrivacyTest.unexpectedErrorDoesNotReflectUriOrExceptionDetails` and `invalidArgumentDoesNotReflectUriOrExceptionDetails`.
- **Setup:** Mock request URI and thrown exception contain a synthetic sensitive sentinel.
- **Expected:** Preserve HTTP 500/409 status respectively; use fixed `/api` error path; omit sentinel from response message.
- **Implementation:** `GlobalExceptionHandler` updated at `a75c838be6aa30231a04534e63711db272919567` to avoid untrusted URI and raw exception detail in error bodies and log messages; focused test committed at `c0ea5ff734b1bf11bc4b98b5bc3fd973d82d9135`.
- **Status:** IMPLEMENTED / CI PENDING. **Limitations:** Tests do not inspect emitted log events, complete JSON output, all handler branches, or other loggers. Replacing detailed validation/error messages with generic text may affect existing clients; compatibility regression review required. SEC-X01 remains open.

## Test-case register reconciliation — 2026-11-14

This checkpoint supersedes stale implementation-time `CI PENDING` markers **only for test methods already present at the verified commit**. It does not convert unimplemented tests into passing tests.

**Verified baseline:** [CI #286](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43567425935), exact commit `6a960f6d0bb9071bd64c77c3f2f1729723934004`, all standard jobs PASS; fraud-service **302 tests, 0 failures, 0 errors, 1 skipped**, JaCoCo checks PASS. CI #285 also PASS at `33593e5bcfc5c49ad8375d30206b7913d01d63d8`. PIT is manual-only and was not run.

| Test case | Reconciled status | Evidence / limitation |
| --- | --- | --- |
| TC-06-001–TC-06-016 | Existing implemented cases retained; previously recorded per-case CI checkpoints remain authoritative | CI #286 is a suite-level green checkpoint, not independent new fault-injection proof for every scenario. |
| TC-06-017 | PASS (mocked timeout/lock exception -> safe HTTP 503 unknown outcome) | CI #286; corrected global handler and contract test. Actual PostgreSQL/network timeout injection NOT verified. |
| TC-06-018 | PASS (discarded successful response and identical HTTP retry) | CI #257 and suite-level CI #286. NOT a JVM crash. |
| TC-06-019 | PASS (sequential Spring contexts with shared PostgreSQL in one JVM) | CI #263 and suite-level CI #286. NOT abrupt process termination. |
| TC-06-020 | PASS (focused JSON encoder MDC allowlist) | CI #286; does not load production XML or certify all logs. |
| TC-06-021 | PASS (global exception response-path/message suppression and focused log-event checks) | CI #286; compatibility and full logging privacy review remain open. |

**Additional regression:** `SimulatedAuthorizationHttpIntegrationTest.authenticatedHttpReplayAndCollisionPersistOneEvaluationAndOutbox` was extended at `caee67233309664f09f2099f445283c608138dab` to assert a changed DE4 amount with identical terminal/STAN/RRN returns HTTP 409. This commit postdates CI #286; **CI verification pending** for that additional assertion.

## TC-06-022 — Abrupt JVM termination after authorization commit, before HTTP response (PLANNED)

- **Purpose:** Demonstrate recovery across an actual process boundary rather than only a lost client response (TC-06-018) or same-JVM application-context restart (TC-06-019).
- **Preconditions:** Dedicated, isolated PostgreSQL and Redis; a separate service JVM; deterministic unique synthetic request and API key; outbox publishing disabled for deterministic row counts; test-only commit-to-response pause/hook in the HTTP request lifecycle **after transaction completion**, never inside an uncommitted `@Transactional` method.
- **Steps:** Start service subprocess against retained PostgreSQL; send authorization; confirm durable replay/evaluation/outbox commit using an independent DB connection while the HTTP response is withheld; forcibly terminate JVM; start fresh service subprocess against the same DB with Hibernate `validate`; retry identical request; compare response with committed snapshot and query persisted counts.
- **Expected:** Original caller sees no usable response; retry returns the committed correlated response; exactly one replay, one evaluation and one outbox record for that identity; no second evaluation.
- **Safety / boundary:** Test-only fault hook must not be exposed in production or through an unauthenticated API. Verify the actual after-commit boundary; a delay before commit or orderly Spring-context close does **not** satisfy this case.
- **Status:** **PLANNED / NOT IMPLEMENTED / NO CI EVIDENCE.** Tracks S06-D04.

## TC-06-023 — Independently applied PostgreSQL schema and Hibernate validation (PLANNED)

- **Purpose:** Test deployment-like database setup without Hibernate generating the schema under test.
- **Preconditions:** Disposable PostgreSQL instance, versioned reviewed SQL DDL covering replay/evaluation/outbox objects and constraints, explicit migration/application order, and Spring startup with `spring.jpa.hibernate.ddl-auto=validate`.
- **Steps:** Create an empty database; apply reviewed SQL independently of Hibernate; start application in validation mode; execute authenticated authorization and exact replay; verify unique replay identity and atomic evaluation/outbox effects; exercise rollback/failure case; inspect database constraints.
- **Expected:** SQL application succeeds, Hibernate validation succeeds without altering schema, replay and failure cases preserve expected durable rows and uniqueness; DDL discrepancies fail the test.
- **Boundary:** Does not prove actual production deployment, historical migration upgrades or full issuer integration.
- **Status:** **PLANNED / NOT IMPLEMENTED / NO CI EVIDENCE.** Tracks S06-D06.

**Outstanding design gate S06-D05:** STAN/RRN retention and reuse remain fail-closed; no TTL/reuse automation or test evidence is claimed. API 400/404 compatibility and broader security/privacy review also remain open. Spec 06 and PR #3 remain open/draft.

### TC-06-022 incremental implementation checkpoint — post-commit response boundary

Added `SimulatedAuthorizationHttpIntegrationTest.committedRowsAreVisibleWhileHttpResponseIsWithheld` in `2b976b9361b59ba7270654251343b553a9f624de`, with test-only `@ControllerAdvice` registration correction in `b46bd3a7920ef136db3e7db20e344bf616925ad5`. A request-specific test header arms a latch in `ResponseBodyAdvice.beforeBodyWrite`, which runs after the authorization service returns; an independent test thread checks that the replay, evaluation and outbox records are committed while the response remains gated, then releases it. The test advice is defined only in test sources and is not a production endpoint.

**Status:** IMPLEMENTED / CI PENDING for the **post-commit visibility prerequisite**. **TC-06-022 itself remains INCOMPLETE**: the test does not launch or kill a separate JVM, restart a fresh process, or prove crash recovery. It must not be marked PASS solely because this narrower test passes. The pause has a 20-second fail-safe; no production fault-injection switch was added.

### TC-06-023 incremental implementation checkpoint — independently executed replay-table DDL

Added `AuthorizationReplayDdlIntegrationTest.reviewedReplayDdlEnforcesIdentityAndFingerprintConstraints` at `3c29c5cb07a5e6a2b2a596008719152ecddc195b`. This test starts disposable PostgreSQL 16, loads `docs/sql/06-simulated-authorization-replays.sql` directly via JDBC (without Hibernate schema creation), confirms the table exists, and checks primary-key duplicate rejection, malformed fingerprint rejection and oversized response-code rejection by PostgreSQL SQLSTATE. Docker availability is a test prerequisite.

**Status: IMPLEMENTED / CI PENDING for the replay-table DDL subtest. TC-06-023 remains PARTIAL / NOT COMPLETE:** no independent DDL has yet been applied for the *entire* fraud evaluation/outbox schema; no service startup with `ddl-auto=validate` against that independently created schema; no end-to-end rollback assertion. Do not claim deployment-like schema verification based on this subtest alone.

### CI #290–#294 failure triage and correction — 2026-11-14

[CI #292](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43568515196), [CI #293](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43568617027) and [CI #294](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43568627657) failed their backend jobs because `SimulatedAuthorizationHttpIntegrationTest.committedRowsAreVisibleWhileHttpResponseIsWithheld` timed out waiting for the response gate at line 173 (20 seconds). Source inspection confirmed the test accidentally sent `withKey(payload)` rather than `withPauseKey(payload)`, so the `X-Spec06-Test-Pause` header required by test-only `ResponseBodyAdvice` was missing. Fixed in commit `510ca9f91de8592d3bd3f223682c2050eb5a58ce`. **TC-06-022 post-commit subtest: CI PENDING after correction; full crash test still NOT IMPLEMENTED.**

In CI #294, `AuthorizationReplayDdlIntegrationTest` **PASS (1 test, 0 failures/errors/skips)** on commit `eddf24a5abcb49c05cb6cd1ec7665beaa84ac3ba`, despite the unrelated overall backend failure. **TC-06-023 replay-table DDL subtest PASS; complete schema validation remains OPEN.** Do not mark CI #294 overall PASS.

### TC-06-022 separate-JVM harness checkpoint — 2026-11-14

Added test-source-only `AuthorizationCrashTestServer` at `215ec6b267b7c1ea37334fec34837f7171d63cf3`, followed by `2a1996ae57f2aa1831163e6e5c4ac09a3211bd5f` to use `@TestConfiguration` rather than a component-scanned `@Configuration`. The child-JVM entry point starts the real application with explicit test-only response advice, writes a marker file at the HTTP response-writing boundary for a request carrying `X-Spec06-Test-Pause`, and waits indefinitely for the **parent test to forcibly terminate the process**. The test hook exists only in `src/test/java` and is not an application endpoint.

**Current status: INCOMPLETE / CI PENDING.** No parent orchestration has yet been implemented to launch the child with a stable test runtime classpath, independently check committed replay/evaluation/outbox rows, kill the child, restart it, retry and assert no duplicates. The child helper alone is not a runnable automated crash-recovery verification and must not be marked PASS. The existing same-JVM post-commit boundary test remains verified by CI #296.

### TC-06-023 complete independent schema validation — implementation checkpoint (2026-11-14)

Added `docs/sql/06-independent-test-schema.sql` (commit `3dd6f2051ce8d2efd4cd52122017bbfd1d54d975`) covering the mapped evaluation, rule result, outbox, rule configuration, API key, audit, proposal and authorization replay tables. Added `AuthorizationIndependentSchemaIntegrationTest` (commit `25d263fd76115f80297be55d1d5697f477e7e7bc`) which starts isolated PostgreSQL/Redis containers, executes SQL independently through JDBC, boots the full application with `spring.jpa.hibernate.ddl-auto=validate`, performs a real authenticated authorization and identical replay, and checks one durable replay/evaluation/outbox row.

**Status: IMPLEMENTED / CI PENDING.** Hibernate validation and the functional assertions have not yet been confirmed by CI. SQL is a test fixture and must not be represented as an approved production migration. Additional negative rollback/fault cases and deployment migration sequencing remain separate. Preserve previous replay-table-only CI #296 PASS without claiming this broader test passed.

### TC-06-022 separate-JVM crash/recovery implementation — CI PENDING (2026-11-14)

Added child HTTP readiness marker in `AuthorizationCrashTestServer` (commit `b62821d44232cf475bd704b6add3e7b305b9f151`) and parent `AuthorizationJvmCrashRecoveryIntegrationTest` (commits `4e5410c01282fa06d74d43b65d121904f6f2f9b7`, `ab63b9f51c9cda5382a741259a00d57add7a805f`). Parent starts PostgreSQL/Redis Testcontainers, launches a real separate JVM using the test classpath, waits for its bound HTTP port, submits a synthetic authorization carrying the test-only pause header, waits for the after-commit response marker, verifies committed replay/evaluation/outbox rows through independent JDBC, forcibly terminates the child process, starts a fresh JVM against the retained PostgreSQL with Hibernate `validate`, retries the exact request, and verifies HTTP 200 and one row in each table.

**Status: IMPLEMENTED / CI PENDING; not yet PASS.** This is a real-process kill test rather than the earlier same-JVM response gate, but child process startup, timing and restart must be confirmed by CI. The test does not establish Spec 05 outbox publication recovery, downstream Kafka deduplication, or production deployment readiness.

## Resumption after Spec 05 scope freeze — 2026-11-14

**Dependency baseline:** Spec 05 default transactional outbox P0 recovery verified (TC-05-013/014, CI #328), and branch CI #380 passed. The opt-in lease publisher remains disabled and its advanced hardening deferred; no Spec 06 acceptance depends on enabling it. Do not conflate Spec 05 consumer deduplication with Spec 06 authorization-request replay.

**Next Spec 06 execution order (no new tests marked PASS by this note):**
1. Reconcile exact implemented authorization REST endpoint and existing Spec 06 test method names against current source and CI logs; correct any outdated 'not implemented' historical status in a dated checkpoint rather than rewriting the audit trail.
2. Identify remaining P0 acceptance gaps for authenticated request/response correlation, deterministic fraud/insufficient-funds precedence, durable replay, conflicting duplicate payloads and concurrency.
3. Confirm separate-JVM authorization after-commit/pre-response crash test result and independently migrated PostgreSQL schema-validation test; preserve distinct failure boundaries.
4. Only implement the next genuine missing P0 scenario; defer speculative protocol expansion and production integrations. Keep the PR draft pending explicit merge approval.

**Status:** RESUMED / RECONCILIATION NEXT. This is a plan, not an assertion of test completion.

## Spec 06 P0 evidence reconciliation after Spec 05 freeze — 2026-11-14

This checkpoint supersedes historical `CI PENDING` statements for the specific cases below, without erasing earlier failures or implying production deployment.

| Case / decision | Exact evidence | Verified boundary | Remaining decision |
| --- | --- | --- | --- |
| TC-06-022 / S06-D04 | [CI #309](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571359577), commit `ab63b9f51c9cda5382a741259a00d57add7a805f` | **PASS:** real child JVM terminated after PostgreSQL commit and before HTTP response, new JVM replays identical request, one replay/evaluation/outbox row | No live issuer or Kafka downstream deduplication claim |
| TC-06-023 / S06-D06 | [CI #306](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43571208511), commit `208863186eab84d63079e4b8fae2246eca3f7aa6` | **PASS:** independent complete SQL test fixture, rollback assertion, Hibernate `validate`, authenticated authorization/replay | Fixture is not a reviewed production migration |
| TC-06-017 / S06-D03 | [CI #286](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43567425935) and recorded MVC tests | **PASS within MVC contract:** DB timeout/lock errors map to HTTP 503 with safe `outcome unknown; retry identical request` | No real database/network fault injection |
| S06-D05 | Documented indefinite reservation of terminal/STAN/RRN identity | **Scoped decision:** fail-closed HTTP 409 on reuse/conflict; no TTL purge | Generation-aware retention/reuse is deferred before production-like traffic |
| Current branch baseline | [CI #380](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43639919494) at `15788084a7963e8c9cb903699109233b772a00bd` | **PASS** backend, frontend and Terraform for code through that SHA; PIT remains manual | Subsequent documentation commits #381–#384 were in progress at this review |

**P0 next step:** Reconcile the actual Spec 06 acceptance checklist and remaining security/API contract risks; do not reimplement the verified JVM-crash and independent-schema tests. SEC-X01/SEC-X02, production migration approval and identity reuse remain distinct decisions. PR #3 remains draft and unmerged.


## Spec 06 P0 closure catalogue reconciliation — 2026-11-14

**Current disposition: READY FOR REVIEW; not formally CLOSED.** Existing TC-06-001 through TC-06-023 entries and their historical CI notes remain the source of executable method-level mappings. Do not duplicate previously tested functionality in the next specification.

| Ownership / test group | Latest supported disposition | Scope boundary |
| --- | --- | --- |
| TC-06-001–007, 011 | Implemented model, policy, workflow, replay identity, durable persistence and concurrency tests | Synthetic domain and PostgreSQL; not wire ISO 8583 or real issuer funds |
| TC-06-012/013 | CI #223/#238 PASS at recorded commits | Authenticated MVC/HTTP and one logical evaluation/outbox on replay |
| TC-06-014–016 | CI #238/#243 PASS at recorded commits | Controller response and filter-level privacy; not global log certification |
| TC-06-017 | CI #254/#286 PASS at recorded commits | Safe 503 unknown outcome in mocked/controller contract; no injected network outage |
| TC-06-022 | CI #309 PASS | Separate JVM after-commit/pre-response crash and identical replay; not Kafka publication crash |
| TC-06-023 | CI #306 PASS | Independent test SQL, rollback and Hibernate validate; not approved production migration |
| SEC-X01 / SEC-X02 | Privacy test classes present; CI #386 standard workflow PASS at exact prior SHA | Additional deployed-encoder/allowlisted-value/throwable and API compatibility review still OPEN |

**No additional Spec 05 tests required:** TC-05-013/014 belong to the outbox publisher; TC-05-015–018 are deferred hardening. Downstream `FraudEvaluationCompleted` consumer deduplication belongs to the actual consuming service, not this authorization HTTP replay layer.

**Pre-closure checklist:** exact latest-head CI, source-to-test reconciliation, explicit acceptance of exclusions, reviewer approval, and separate merge approval. Preserve test IDs and historical failures. Spec 07 must introduce TC-07 IDs only for new ATM state-machine/dispense boundaries.


## Owner-approved Spec 06 P0 test catalogue closure — 2026-11-14

**P0 ACCEPTED with explicit exclusions**, not blanket completion of every historical checkbox or deferred test. CI #391 passed at `1753351d9b4503fa82fd2bc338a2d286927d80f9`. Existing TC-06 mappings and separate CI #309 (TC-06-022) / #306 (TC-06-023) remain authoritative. SEC-X01/SEC-X02 global privacy and API compatibility review, production schema approval and replay-identity retention/reuse remain **DEFERRED**, not PASS. No new tests are introduced by this documentation commit. Spec 05 TC-05-015–018 remain deferred under Spec 05; do not duplicate them as Spec 07 work.
