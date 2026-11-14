# Spec 06 — Simulated ISO 8583 Authorization Boundary

## Status
- Phase: **Domain model and deterministic simulated authorization policy committed; CI #195 passed for the current increment. Fraud-service adapter added; no REST endpoint or persistence-backed authorization-response replay handling yet.** No authorization orchestration or REST endpoint implemented.
- Branch: `spec/06-iso8583-authorization`, reconciled onto `main` after PR #1 (Spec 04) and PR #2 (Spec 05) merged. Both are the required baseline for Spec 06 and later specifications.
- Objective: Introduce a testable, headless authorization-request/response boundary for the ATM-to-fraud-evaluation vertical slice. This is **simulation**, not issuer authorization, live banking integration, Postilion SDK use or certification.

## Scope and assumptions
- Model a minimal ISO 8583-like authorization flow for an ATM cash-withdrawal request, with a typed domain representation and explicit request/response correlation.
- Initial validated synthetic subset implemented: MTI 0100 request / 0110 response, DE3 six-digit processing code, DE4 twelve-digit positive minor-unit amount, DE11 six-digit STAN, DE37 twelve-character alphanumeric RRN, DE41 eight-character alphanumeric terminal ID, DE49 three-digit numeric currency. DE39 two-digit illustrative response code. DE7 and other fields are deferred until a profile decision; no complete ISO 8583 or wire-level compatibility claim.
- Use deterministic synthetic identifiers and test data. Never persist or log PAN, PIN, track data, cryptograms or real customer details.
- Keep fraud assessment separate from issuer-style funds authorization. An APPROVED fraud decision **does not imply sufficient funds or permission to dispense cash**.
- Preserve existing `FraudEvaluationCompleted` Avro contract, Spec 05 outbox behaviour, authentication and existing REST/Kafka paths. No new production Kafka event schema without an explicit contract decision.
- Do not introduce proprietary NDC/Diebold/Postilion integration, actual payment network connectivity or infrastructure provisioning.

## Proposed minimal workflow
1. Receive a validated synthetic ATM withdrawal authorization request through a headless interface.
2. Parse/normalise the agreed ISO 8583 field subset into an immutable domain command.
3. Validate message type, required fields, currency/amount, duplicate identifiers and correlation.
4. Call the existing fraud-evaluation boundary using an explicit adapter, without bypassing its persistence/outbox semantics.
5. Apply a separate deterministic simulated authorization policy (e.g. synthetic available balance and configurable limits); combine it with fraud outcome using documented precedence.
6. Return an authorization response with stable correlation fields and an explicit outcome code; **do not dispense cash** in this specification.
7. Persist or deterministically recover repeated requests so duplicates do not result in conflicting authorizations. Document whether the contract guarantees same response on replay.

## Decisions required before implementation
- Exact transport/interface: JSON REST carrying an ISO 8583 field model, or actual ISO 8583 message encoding. Default recommendation for this portfolio slice: JSON REST with ISO 8583 field semantics, not a claim of wire-level compatibility.
- Whether fraud evaluation is synchronous for authorization decisions or an explicitly correlated asynchronous workflow. Existing outbox publication alone is not a synchronous decision API.
- Which simulated authorization policy and response-code mapping are authoritative, including insufficient funds, fraud decline, malformed request, timeout and duplicate/reversal cases.
- Define stable request identity (terminal + STAN + date/RRN as appropriate), retention period and concurrency controls.
- Define what Spec 07 owns (ATM state machine and dispense simulation) and what Spec 08/09 own (integration, reversals, end-to-end demonstration) before introducing cross-spec behaviour.

## Proposed acceptance criteria
- [ ] Approved simulated withdrawal returns a correctly correlated response only when both fraud and synthetic authorization policies permit it.
- [ ] Fraud decline and insufficient-funds decline remain distinct and deterministic.
- [ ] Malformed MTI, missing fields, invalid amount/currency and invalid identifiers are rejected safely.
- [ ] Duplicate and concurrent requests produce no duplicate financial side effects or conflicting outcomes.
- [ ] Simulated timeout/unknown outcome is distinguishable from a definitive decline; recovery/retry policy documented.
- [ ] All output fields map to the agreed profile and never imply real issuer authorization.
- [ ] Existing fraud-service/outbox regression and CI remain green.
- [ ] Unit, integration and contract tests are recorded in an evidence register with exact CI links.
- [ ] No real cardholder data, external issuer connectivity or production deployment.

## Testing strategy
- Pure unit tests for field validation, amount minor units, code mapping, policy precedence and duplicate identity.
- REST contract tests for request/response field mapping and invalid inputs.
- PostgreSQL-backed integration tests for idempotency/concurrency where persistence is introduced.
- Focused integration tests for fraud decision integration and timeout/unknown-outcome behaviour.
- Existing Spec 05 regression tests remain authoritative for outbox guarantees.

## Non-goals and deferred work
- Actual ISO 8583 packager/socket transport, full message bitmap encoding, HSM/PIN handling, settlement/clearing, card network certification, physical ATM device commands, real cash dispense, production HA and issuer connectivity.
- A simulated response is evidence of application logic only.

## Evidence and change control
- **Spec 05 baseline:** [CI #189](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43412889345) passed all four jobs; fraud-service 261 tests (0 failures/errors, 1 skipped), integration suite 12 tests (0 failures/errors/skips).
- Keep Spec 06 tests, CI outcomes and assessor-facing documentation synchronized. Do not mark proposed tests as passed before inspecting logs.
- PR #2 merged with explicit user approval (merge commit `4b1b0cd14abeeab53534cf844a9c067c20f9d2b2`); Spec 06 changes remain unmerged pending separate approval. No autonomous local Podman changes or cloud provisioning.

## Implementation checkpoint — 2026-11-13

- Added immutable `IsoAuthorizationRequest` and `IsoAuthorizationResponse` records with format validation, minor-unit conversion, stable synthetic replay key and response correlation. These are Java domain models only; not an API, wire codec or authorization decision engine.
- Added `IsoAuthorizationModelTest` for valid correlation, minor-unit amount, malformed request, zero amount and invalid response code.
- **CI #195 passed**. Next: review profile choices (especially DE7, currency validation, STAN/RRN identity and response codes), implement a separately tested simulated authorization policy and integration adapter; preserve Spec 05 guarantees.

## Policy increment — 2026-11-13

- Added `SimulatedAuthorizationPolicy.decide` with a deliberately injected synthetic available balance (no real funds lookup). Response code `00` requires `FraudDecision.Approved` **and** sufficient synthetic funds; `51` means insufficient synthetic funds; `05` means fraud/risk decline (both FLAGGED and BLOCKED fail closed). These are illustrative code mappings, not an issuer contract.
- Added unit tests for approval, insufficient funds, fail-closed flagged/blocked decisions, invalid synthetic balance and null fraud outcome.
- This pure policy **does not reserve/debit funds**, perform fraud evaluation, provide replay-safe idempotency or integrate with an ATM. It must not be exposed as a working authorization API until those boundaries are addressed.
- **CI status: unverified.** Do not claim tests passed until an actual workflow run completes.

## Fraud integration increment — 2026-11-13

- Added internal `SimulatedAuthorizationWorkflow`, delegating to the existing transactional `FraudEvaluationService.evaluate` path so a successful evaluation continues to persist its Spec 05 outbox event. Synthetic transaction ID derives from terminal ID, STAN and RRN; amount maps minor units to decimal using two digits. The initial supported test currency profile is **DE49=710 / ZAR / ZA**; other combinations fail closed.
- The adapter accepts explicitly supplied synthetic customer/account identifiers, timestamp and simulated balance. It invokes the policy only after a synchronous fraud evaluation returns. It does not debit or reserve funds, implement an issuer interface or expose a REST endpoint.
- Added focused mocked-service tests for transaction mapping/correlation and failure propagation. These tests do **not** verify database atomicity; existing Spec 05 integration evidence covers the underlying fraud/outbox service, not this adapter end-to-end.
- **Important limitation:** duplicate transaction keys are rejected by the existing fraud service; the adapter does not yet retrieve and return a prior authorization response. Balance is caller-supplied and is not a trustworthy funds source. The synthetic key may require stronger identity/retention rules before external use.
- **CI #195 passed** for this increment.

## CI verification — #195 (2026-11-13)

- [CI #195](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43421737455) **PASS**: backend build/tests/coverage, PIT mutation testing, frontend build/tests, Terraform format/validate.
- Fraud-service **270 tests, 0 failures, 0 errors, 1 skipped**; PostgreSQL/Kafka integration suite **12 tests, 0 failures, 0 errors, 0 skipped**.
- This verifies compilation and current unit/regression tests for the ISO field records, simulated policy and internal fraud adapter. It **does not** establish a persisted replay-safe authorization service, external REST contract, funds ledger, full ISO 8583 wire protocol or end-to-end ATM workflow.
- Draft PR #3 remains unmerged pending explicit approval.

## Replay identity preparation — 2026-11-13

- Added `AuthorizationReplayIdentity` for the current synthetic field subset: replay key = terminal ID + STAN + RRN; SHA-256 fingerprint over length-prefixed request fields. A repeated key with altered request content must be rejected, not treated as a valid replay. Added tests for identical replay, changed amount with same key, and different keys.
- **Not yet durable idempotency:** the fingerprint is not persisted, no response is stored, no concurrent replay lock exists and no response is returned from a replay store. Existing fraud evaluation still rejects duplicate transaction IDs. Do not claim replay-safe authorization until persistence, transactional ordering and integration tests are implemented.
- The synthetic replay key omits transaction date and network scope; it requires a retention/uniqueness decision before it can model realistic STAN reuse. The current fingerprint covers the ISO request fields, not the separately supplied simulation context (including balance); this must be resolved before persisted response replay.
- CI verification for subsequent commits is pending.

## Durable replay schema increment — 2026-11-13

- Added JPA `AuthorizationReplayEntity` and `AuthorizationReplayRepository`, with a database primary key on synthetic replay identity and columns for request/context fingerprints, response code and creation time. Added a mapping-field unit test.
- **Not yet operational:** the internal workflow itself does not read/write the repository; the new `DurableSimulatedAuthorizationService` coordinates replay locking, response persistence and fraud evaluation in one Spring transaction. PostgreSQL concurrency/integration tests remain outstanding. These changes must not be described as functional persistent idempotency.
- **Deployment prerequisite:** production uses `ddl-auto=validate`, so an approved SQL DDL/schema deployment must create `simulated_authorization_replays` before this entity is deployed. No database migration was executed and no cloud/local infrastructure changed.
- A durable response requires atomic transaction coordination with the fraud evaluation and outbox; ensure no committed fraud/outbox event can exist without the corresponding response snapshot for this simulation workflow. Handle concurrent same-key requests and collision rejection explicitly.
- CI verification for this increment is pending.

## Durable replay coordination implementation — 2026-11-13

- Added `DurableSimulatedAuthorizationService.authorize` with `@Transactional` and PostgreSQL transaction-scoped advisory locking keyed by SHA-256-derived synthetic replay identity. Within that transaction it checks the stored request **and context** fingerprints, replays a matching stored response without calling fraud evaluation, or invokes the existing fraud workflow and flushes the response snapshot. The fraud evaluation/outbox service uses default transactional propagation and therefore joins this transaction in the configured Spring application. Any unchecked failure rolls the transaction back.
- Added focused mock-based tests for first request, identical replay and changed-context collision. **These do not demonstrate real PostgreSQL concurrency or transaction rollback guarantees.** Advisory lock hash collisions serialize unrelated requests but do not cause identity confusion because the full key is checked in the repository.
- Added review-only PostgreSQL DDL at `docs/sql/06-simulated-authorization-replays.sql`. It has **not** been applied. With production `ddl-auto=validate`, deployment requires an approved schema change first.
- Limitations: no REST endpoint; no PostgreSQL-backed concurrency/rollback integration test; no real funds debit/reservation; context fingerprint includes timestamp and synthetic balance, so a retry with different context is deliberately rejected rather than replayed; no retention policy for STAN reuse; only ZAR synthetic profile. No exactly-once or production-readiness claim.
- **CI verification pending for this increment.** Draft PR #3 remains unmerged.

## PostgreSQL integration tests added — 2026-11-13

- Added two tests to the existing Testcontainers-backed `FraudServiceIntegrationTest`: (1) identical authorization replay returns the committed response and produces one evaluation/outbox row, while changed simulation context is rejected; (2) outer transaction rollback removes the authorization replay snapshot, evaluation and outbox rows together.
- These tests use the real Spring context and PostgreSQL Testcontainer (`ddl-auto=create-drop` in test only), unlike the prior mocked coordinator tests. They do not yet exercise simultaneous competing requests; concurrent advisory-lock behaviour still requires a dedicated test.
- **CI verification pending** for this new commit. No schema DDL has been applied outside the disposable test database, and PR #3 remains unmerged.

## Concurrent replay integration checkpoint — 2026-11-13

- [CI #207](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43425635493) passed for the previous PostgreSQL replay/rollback test increment.
- Added `simultaneousIdenticalAuthorizationsSerializeAndCreateOneEvaluation` to the existing Testcontainers-backed `FraudServiceIntegrationTest`. It starts two independent executor threads at the same latch, invokes the public transactional authorization service with identical request/context, checks equal responses, and asserts one replay snapshot, one fraud evaluation and one outbox record. The PostgreSQL advisory lock is expected to serialize the competing transactions.
- **New concurrency test has not yet been verified by CI**; passing CI #207 predates this test. This test does not cover same-key/different-payload concurrency, process crashes or lock timeout behaviour. No claim of production readiness.

## Mandatory closure compliance review — 2026-11-13

Closure is governed by [SPEC-CLOSURE-GATE.md](SPEC-CLOSURE-GATE.md). **Status: OPEN / NOT COMPLIANT.** CI #209 succeeded for pre-documentation commit `5aa59ea8aa44f494e34b2ea118e2aeb4d963791c`, but a successful build does not substitute for traceability or acceptance review. Later documentation commits require fresh target-head reconciliation.

- [ ] Dedicated Spec 06 test-case catalogue with stable IDs, exact test methods, expected outcomes and negative/concurrency/recovery boundaries.
- [ ] Dedicated Spec 06 verification evidence register with run URL, commit SHA, test counts, skips and limitations; distinguish CI #209 from subsequent commits.
- [ ] Reconcile every acceptance criterion against executable tests and the actual branch implementation, including REST contract and missing end-to-end tests.
- [x] Known limitations recorded in this specification, including absent REST endpoint, no real funds ledger, unapplied production DDL and outstanding recovery/retention decisions.
- [ ] Review and approve closure explicitly; PR #3 remains draft and must not be merged on the basis of CI success alone.

## Synthetic JSON REST boundary increment — CI pending

- Added `POST /api/v1/simulated-authorizations`, restricted by `@PreAuthorize("hasRole('SYSTEM')")` and the existing API-key security filter. It accepts the ISO-like request and explicit synthetic simulation context, calls the durable replay service, and returns a correlated simulated response. This is **not** a raw ISO 8583 endpoint or issuer API.
- Added six MVC slice tests for response correlation, 401 missing key, 403 analyst role, 400 invalid MTI, 409 replay collision and 400 unsupported simulation profile. No full HTTP/PostgreSQL integration test yet.
- **CI pending**; do not mark REST acceptance complete before verification. Known limitations remain: caller-supplied balance, no real funds effect, unapplied deployment DDL, incomplete process recovery and STAN retention policy.

## REST controller regression verification — CI #223 (2026-11-13)

- [CI #223](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43431744539) **PASS** at code SHA `3050dc9a418b72b669d505435c0caf8c5f742f66`: all four CI jobs passed. Standard fraud-service suite **287 tests, 0 failures, 0 errors, 1 skipped**; `SimulatedAuthorizationControllerTest` **6 tests, 0 failures, 0 errors, 0 skipped**; JaCoCo coverage gate passed.
- This verifies the `null`-credential mock fix after CI #221 failed. Source-level REST interface and MVC security/validation contract are exercised with a mocked durable service; this **does not** close the outstanding PostgreSQL-backed end-to-end HTTP, timeout/unknown-outcome, process-crash recovery, production DDL and replay retention acceptance boundaries.
- Evidence: [Spec 06 CI register](06-iso8583-authorization-test-evidence.md). **Spec status remains OPEN** under [mandatory closure gate](SPEC-CLOSURE-GATE.md). Subsequent documentation commit heads require fresh CI reconciliation.

## Full HTTP and PostgreSQL replay integration increment (CI pending)

Added `SimulatedAuthorizationHttpIntegrationTest` for authenticated HTTP request → SYSTEM-restricted simulated authorization controller → real durable service → PostgreSQL replay/evaluation/outbox persistence. It checks identical HTTP replay, conflicting same-key balance input (409), and exactly one committed business/outbox pair. The test runs with disposable PostgreSQL/Redis Testcontainers and does **not** deploy the review-only production SQL script, verify process recovery or implement a funds ledger. **CI verification pending**; status remains OPEN under the mandatory closure gate.

## Mandatory logging privacy verification — pending

- [ ] Verify by automated tests and review that synthetic payment/customer fields, credentials and identifiers are masked or omitted in JSON logs, MDC, request/response logs and exception/error paths, including stack traces. Record exact test methods and CI evidence in the Spec 06 catalogue/register. **Not yet verified; Spec 06 cannot close until reconciled under the closure gate.**

## Sensitive-data logging protection increment — CI pending

The synthetic authorization controller now suppresses raw downstream `RuntimeException` details for unexpected errors, returning a generic HTTP 500 and emitting a generic controller error log without a throwable stack trace. Added an automated sentinel-based regression test that inspects the HTTP response and controller Logback events. **CI pending**. This is a narrow controller-path mitigation, not proof of comprehensive masking in other services, MDC, JSON encoders, or every exception path; closure privacy verification remains open.

## Authentication-filter path and MDC privacy increment — CI pending

Source review found that rejected API-key requests logged the untrusted request URI and reflected it in the error response. The filter now logs a fixed rejection message and uses a fixed `/api` error path. Added `ApiKeyAuthFilterPrivacyTest` cases for unauthorized path sentinel non-disclosure and `clientName` MDC lifecycle. **CI PENDING**. This is not evidence that every MDC value or exception path across the platform is sanitized. Spec remains OPEN.

## Current implementation and verification snapshot — 2026-11-13

This snapshot supersedes the initial proposal/status wording and historical CI-pending checkpoints above; those earlier sections remain a chronological audit trail.

- **Implemented and CI-verified:** Synthetic ISO-like domain models, deterministic simulated policy, fraud-service adapter, durable PostgreSQL response replay and outbox, concurrency/rollback scenarios, SYSTEM-restricted JSON HTTP endpoint and HTTP → PostgreSQL integration. This is a synthetic JSON interface, not a real ISO 8583 wire endpoint or issuer funds service.
- **TC-06-012 through TC-06-015:** PASS with bounded scope in [CI #238](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43435021050), commit `2051cd934444c823cdea93cc286315dd0478f404` (291 backend tests, 0 failures/errors, 1 skipped; controller suite 9 passed; HTTP integration 1 passed).
- **TC-06-016:** PASS with bounded scope in [CI #243](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43445232472), commit `a1c4588017a4240dba29f2d1daa589c2f5e64819`; all four workflow jobs passed. This includes unauthorized-path non-disclosure and `clientName` MDC lifecycle.
- **Observed logging privacy boundary:** `GlobalExceptionHandler` currently uses raw request URIs in multiple error bodies/log messages; some handlers include exception messages and the general handler logs a throwable/stack trace. `logback-spring.xml` includes all MDC fields in JSON and configures throwable serialization. The existing sentinel tests do not exercise all these paths or the final encoded JSON output. This is a distinct, unverified boundary; the previously verified controller and auth-filter tests are not evidence of universal log privacy.
- **Other unresolved acceptance boundaries:** Simulated timeout/unknown outcome versus definitive decline, process-crash/restart recovery proof, replay identity retention/STAN reuse, and production migration DDL validation are not established by the cited tests. No real cardholder data, real issuer connectivity, balance reservation or cash dispense is in scope.
- **Current closure decision:** OPEN. Historical CI successes apply to their respective source commits, not later documentation-only commits. The exact branch head, target-branch reconciliation and explicit review/merge approval remain to be checked at closure. See [test-case catalogue](06-iso8583-authorization-test-cases.md), [evidence register](06-iso8583-authorization-test-evidence.md) and [closure gate](SPEC-CLOSURE-GATE.md).

## Acceptance-criterion disposition review — 2026-11-13

This is a source-and-evidence reconciliation, not a new implementation or an approval to close. Earlier proposal checkboxes remain historical. The dispositions distinguish verified functionality from boundaries that still need a design decision or test.

| Original acceptance criterion | Observed implementation/evidence | Current disposition |
| --- | --- | --- |
| Approval requires fraud and synthetic funds policy | `SimulatedAuthorizationPolicyTest` plus HTTP/PostgreSQL path, CI #238 | **Implemented / tested** in synthetic profile; no real funds authority |
| Fraud and insufficient-funds declines distinct | Policy tests and code mapping `05` vs `51` | **Implemented / tested**; illustrative response codes |
| Invalid MTI, fields, amount, currency and identity rejected | Model and controller tests, CI #238 | **Implemented / tested** for validated synthetic subset; no full ISO wire format |
| Duplicate and concurrent requests do not create duplicate effects | PostgreSQL replay, rollback and concurrency integration tests, CI #216/#238 | **Implemented / tested** for defined scenarios; process termination and retention remain separate |
| Timeout/unknown outcome distinct from decline | No verified end-to-end timeout/unknown outcome state machine or recovery policy identified | **Open**; design/acceptance decision required |
| Output matches profile and does not imply issuer authorization | Domain correlation and controller tests, CI #238 | **Implemented / tested** for synthetic JSON subset; no wire certification |
| Existing fraud/outbox regressions and CI green | CI #243 passed code SHA `a1c4588017a4240dba29f2d1daa589c2f5e64819`; subsequent documentation commits not covered by that run | **Verified for cited code SHA; latest-head CI check pending** |
| Unit/integration/contract test evidence recorded | Catalogue and CI evidence register exist; historical pending labels now qualified by reconciliation | **Partially reconciled**; exact head and any remaining method-level evidence to inspect |
| No real cardholder data, issuer connectivity or production deployment | Synthetic boundary and documented non-goals; no production deployment evidence | **Within stated simulation scope**, not an independent security certification |

### Distinct closure decisions outstanding

1. **Timeout/unknown-outcome semantics:** whether to implement an explicit synthetic unknown state and retry/recovery test in Spec 06, or to narrow acceptance and defer to a named later specification.
2. **Process crash/restart and retention:** whether to require a restart-based replay test and a documented STAN/RRN reuse window now, or accept a scoped limitation with risk/owner.
3. **Schema deployment:** whether review-only SQL must be executed and validated against production-like PostgreSQL migrations before Spec 06 closure, or remain a deferred deployment requirement.
4. **Cross-cutting privacy:** the existing controller and auth-filter tests pass, but source review found separate raw URI/exception logging in `GlobalExceptionHandler`, and the JSON encoder includes all MDC fields. These require a separate security scope assessment rather than repeating completed controller/filter tests.

No closure/merge approval has been given. The PR remains draft. See [closure gate](SPEC-CLOSURE-GATE.md).

## Open decision register — replay identity, uncertain outcomes and shared security

These entries record unresolved design and verification questions; they are not implemented features or approved deferrals. They are considered alongside the deferred Spec 05 operational-hardening declarations in `docs/specs/05-transactional-outbox.md` on `main`.

| ID | Decision / concern | Current observed behaviour | Proposed direction and verification need | Status |
| --- | --- | --- | --- | --- |
| S06-D01 | Same replay identity with different request | The persisted replay key is derived from terminal/STAN/RRN; differing request fingerprint causes `IllegalStateException` mapped to HTTP 409 | Retain HTTP 409 as an application-level idempotency conflict for the synthetic JSON API; distinguish it from ISO DE39 and from a genuinely new authorization with a new identity. Test conflicting amount and immutable fields. | Existing behaviour; rationale recorded; contract review open |
| S06-D02 | Same replay identity with different simulation context | The context fingerprint includes customer/account, currency, country, timestamp and caller-supplied balance; any change yields HTTP 409 | Current deterministic simulation requires exact original context on retry. Decide whether future APIs separate immutable authorization input from mutable environmental state and persist the original context/decision independently. Test changed-balance retry and document semantics. | Existing behaviour; future design decision open |
| S06-D03 | Timeout / unknown outcome | No verified explicit unknown-outcome API contract or recovery workflow | Distinguish unconfirmed transport/DB timeout from definitive fraud/funds decline; never assume timeout means declined. Define retryable error contract and distinguish confirmed committed replay from uncommitted rollback, with failure-injection tests. | Priority for next increment; NOT IMPLEMENTED |
| S06-D04 | Replay after process termination | PostgreSQL replay snapshot is durable once committed, but no full JVM restart/termination test established | Verify retry after process termination and after commit-before-response failure; inspect DB replay/evaluation/outbox counts. | Open verification |
| S06-D05 | Replay identity retention and reuse | No agreed expiry/STAN reuse window; key combines terminal/STAN/RRN | Define retention and re-use policy, including collision/expiry handling, before production-like traffic. | Open design |
| S06-D06 | Deployment DDL | Review-only SQL; Testcontainers uses disposable schema generation | Evaluate production-like DDL deployment/migration separately from timeout/replay work; do not infer deployed schema from JPA test setup. | Separate deployment track |
| SEC-X01 | Shared exception logging | `GlobalExceptionHandler` includes request URI and some exception messages in logs/error bodies, and logs throwable stack traces for general exceptions | Assess sanitization across service boundaries and create focused sentinel-based tests; existing Spec 06 controller tests do not cover these global paths. | Shared security review open |
| SEC-X02 | Shared structured logging and MDC | Logstash JSON encoder includes MDC and serialized throwable data; `clientName` cleanup is verified, not arbitrary field redaction | Review origin/masking of all customer/payment MDC values and test final encoded JSON output in appropriate services. | Shared security review open |

### Related Spec 05 outstanding declarations (source: `docs/specs/05-transactional-outbox.md` on `main`)

| ID | Previously declared limitation | Relationship to current work | Status |
| --- | --- | --- | --- |
| S05-L01 | No full JVM restart test | Complements S06-D04 replay-recovery verification; outbox worker restart is a separate scenario | Deferred / unverified |
| S05-L02 | No downstream completed-event consumer deduplication guarantee | At-least-once outbox publication may be observed more than once downstream | Deferred |
| S05-L03 | No terminal retry exhaustion / dead-letter policy | Pending records continue retrying at capped delay | Deferred |
| S05-L04 | Publisher holds database row locks while awaiting Kafka acknowledgement | Throughput/lock-duration concern; separate from synthetic authorization advisory lock | Deferred |
| S05-L05 | Publication counter increments before PostgreSQL transaction commit | Metrics may not correspond exactly to committed publisher state | Deferred |
| S05-L06 | Persisted outbox reconstruction lacks some proposed serialized-payload metadata | Schema/diagnostics limitation; no evidence of lost event by itself | Deferred |

The Spec 05 core P0 outbox scope was verified historically; the limitations above are not reclassified as failures of that completed increment. The shared security review applies across specifications, and the existing TC-06-014/015/016 results remain valid within their tested boundaries. No merge or closure decision is implied.

## S06-D03 first implementation increment — CI pending

The SYSTEM-only synthetic JSON controller now distinguishes Spring database query timeout and lock-acquisition failure from definitive fraud/funds declines: HTTP **503**, generic **outcome unknown; retry identical request**. This is an HTTP API contract, **not ISO DE39**. The controller does not expose downstream exception details. Two MVC tests cover these failure categories and assert that no definitive decline is returned. **CI pending**. This does not yet establish real database timeout injection, crash-after-commit recovery, network failure handling, or a durable UNKNOWN state. S06-D03 remains partially implemented; S06-D04 remains open. Deployment DDL and SEC-X01/X02 remain separate.

## Closure review checkpoint — 2026-11-14

**Decision: OPEN / closure gate not yet satisfied.** [CI #264](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43454970224) passed at exact branch head `c9a869920bcc39b5ba5179d382919c411db38c26`; [CI #263](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43453943839) passed at `28341beaff9b8a6fd45a7d8d7891587724432270`. The latter backend log reported 297 tests, 0 failures, 0 errors, 1 skipped, JaCoCo checks passed, and `SimulatedAuthorizationContextRestartIntegrationTest` 1 passed. These results supersede earlier chronological CI-pending notes for TC-06-017/018/019. Documentation-only updates after CI #264 are not themselves verified by that run.

| Closure topic | Verified scope / observed boundary | Disposition |
| --- | --- | --- |
| Synthetic policy, correlation, authenticated JSON API, PostgreSQL replay, rollback and concurrent replay | Covered by recorded unit, MVC, HTTP and PostgreSQL integration CI | Verified within synthetic scope |
| TC-06-017 unknown outcome | Mocked controller timeout/lock exceptions produce generic HTTP 503, not DE39 decline | Verified for controller contract; real DB/network timeout injection open |
| TC-06-018 lost response | First HTTP call commits; client discards response; new client replays persisted result without duplicate evaluation/outbox | Verified; no actual network fault |
| TC-06-019 application restart | Two sequential Spring contexts share retained PostgreSQL; replay succeeds after first context closes | Verified; not abrupt JVM termination |
| S06-D04 abrupt process termination / commit-before-response crash | No separate JVM kill or precise fault injection evidence | Open: choose acceptance requirement or explicit deferred risk/owner |
| S06-D01/D02 replay request/context collisions | HTTP 409 for changed request or simulation context under same key | Verified behavior; contract/long-term semantics review open |
| S06-D05 STAN/RRN reuse and retention | No defined retention/expiry policy | Open design; required before production-like reuse |
| S06-D06 production schema | Review-only SQL; disposable JPA test schema, no deployment validation | Separate deployment workstream; not production-ready |
| SEC-X01 global exception handling | Raw URI/exception-message/throwable exposure noted in earlier source review | Security closure gap; inspect, remediate and test or explicitly constrain scope with risk/owner |
| SEC-X02 structured JSON logs/MDC | Controller/filter sentinel tests are bounded; arbitrary MDC and encoded JSON not certified | Security closure gap; inspect/test final encoder and data origins |
| Spec 05 inherited limitations | Outbox restart, downstream dedup, retry exhaustion, publisher locks, metric timing, payload metadata | Keep tracked as separate deferred operational hardening; do not claim covered by Spec 06 |
| Approval | No explicit closure or merge approval | PR #3 remains draft/unmerged |

**Next review sequence:** (1) inspect and test SEC-X01/X02 in shared logging paths, with exact CI evidence; (2) resolve whether S06-D04 crash injection and S06-D05 retention are required for this synthetic scope or explicitly deferred with owner/risk; (3) record production DDL and Spec 05 workstream owners without implying deployment; (4) reconcile catalogue/evidence/acceptance checkboxes and CI at final head; (5) request explicit approval before any PR merge. This is a review checkpoint, not a closure approval or implementation claim.

## Replay retention and STAN/RRN reuse — scoped design decision (2026-11-14)

**Observed source:** `IsoAuthorizationRequest.replayKey()` uses `terminalId:stan:retrievalReferenceNumber`; `DurableSimulatedAuthorizationService.authorize()` locks that identity, checks both request and simulation-context SHA-256 fingerprints, and replays the committed response if identical. `AuthorizationReplayEntity.createdAt` is persisted but there is **no expiry predicate or scheduled deletion** in this authorization path. Consequently the current implementation provides an **indefinite replay-identity reservation** while the row remains present; a later genuinely distinct synthetic request reusing the same terminal/STAN/RRN is rejected with HTTP 409 rather than treated as new, even if it arrives much later. This is a bounded synthetic simulator behaviour, not a general ISO 8583 or production issuer retention policy.

**Decision for this Spec 06 increment:** Do **not** silently introduce TTL-based deletion or STAN reuse, because removing a replay row can allow a retry to execute fraud evaluation and write a second outbox record. A time-only expiry without an explicit generation/epoch or immutable business transaction identifier would weaken the current idempotency guarantee. Preserve fail-closed collision behaviour for the current synthetic profile. Document the operational limitation as **S06-D05 OPEN / production-like reuse BLOCKED**.

**Future design gate before enabling identity reuse:** agree a synthetic transaction-generation identity and retention horizon, caller retry horizon, record/tombstone archival and purge semantics, treatment of retries after expiry, concurrency/transactional cleanup, database index/migration, and cross-service deduplication policy. Acceptance tests must include identical replay inside the horizon, changed payload/context conflict, identity reuse across a new generation, late retry after expiry, concurrent purge/replay, and exactly-once persisted evaluation/outbox effects per generation. Owner: project maintainer / architecture review; timing: before any production-like STAN reuse or retention automation. No implementation or CI verification of reuse is claimed.

**Crash-recovery gate (S06-D04):** The context-restart test demonstrates persistence across Spring context lifecycles in one JVM, not SIGKILL. To establish the stronger property, use a separately launched process and an explicit test-only pause *after PostgreSQL commit and before HTTP response delivery*, terminate the process, start a fresh process against retained PostgreSQL, replay the identical request, and compare response and evaluation/outbox/replay counts. Such a pause cannot be accurately inserted inside the `@Transactional` method before its commit. Avoid shipping fault-injection endpoints or production switches. This remains OPEN pending an isolated test harness; do not relabel the existing context restart as process-crash proof.

**Production schema gate (S06-D06):** Hibernate `create-drop` tests and review-only SQL do not validate production migration execution. A deployment-like PostgreSQL test must apply reviewed DDL independently, boot with `ddl-auto=validate`, exercise replay and rollback, and verify constraints. Until that passes, deployment readiness is NOT claimed. Inherited Spec 05 outbox limitations remain separately tracked.


## Cross-specification ownership and no-duplicate-implementation gate (2026-11-14)

**Baseline:** Specs 04 and 05 are merged into `main`; Spec 06 must consume their established behaviour. Before adding a feature or test, search the earlier spec, its test catalogue, and implementation, then classify the change as **REUSE**, **EXTEND WITH A DISTINCT REQUIREMENT**, **NEW IN OWNING SPEC**, or **DEFER**. A test added under a later spec must demonstrate a *new boundary* rather than repeat earlier acceptance evidence.

| Capability | Owner / existing evidence | Spec 06 action |
| --- | --- | --- |
| Fraud rule evaluation, transaction identity, and existing REST/Kafka evaluation paths | Earlier fraud-evaluation specifications | REUSE via existing service; do not fork fraud scoring or evaluation persistence. |
| Atomic evaluation and outbox creation, authentic Avro `FraudEvaluationCompleted`, broker ack/retry, at-least-once publication | Spec 05; TC-05-013/014, CI #316/#328 for default worker | REUSE. Authorization tests may assert one logical evaluation/outbox row as a *cross-boundary invariant*, but must not reimplement the publisher or claim new outbox delivery guarantees. |
| Outbox terminal retries, metrics, lease publisher, operator recovery | Spec 05 TC-05-015 through TC-05-018; deferred limitations, lease mode disabled by default | DEFER to Spec 05 operational hardening; no opportunistic hardening in Spec 06. |
| ISO-like request validation, correlation, fraud-to-authorization adapter, separate synthetic funds policy | Spec 06 | OWN and test; simulated authorization only, not real issuer or dispense permission. |
| Durable authorization-response replay, conflict detection, authenticated JSON HTTP boundary | Spec 06; TC-06 catalogue | OWN and test. Authorization replay is distinct from Spec 05 outbox replay: it prevents duplicate authorization decisions, not duplicate Kafka deliveries. |
| JVM crash after authorization DB commit but before HTTP response | Spec 06 TC-06-022, CI #309 | REUSE existing evidence; do not repeat the Spec 05 Kafka-ack/DB-status crash test. |
| Independent test schema / Hibernate validation | Spec 06 TC-06-023, CI #306 | REUSE existing evidence; test fixture is not an approved production migration. |
| ATM withdrawal state machine and cash dispense | Subsequent ATM-owning specification (planned Spec 07) | OUT OF SCOPE; never infer dispense from fraud APPROVED. |
| Downstream `FraudEvaluationCompleted` consumer deduplication and business effects | Specification owning the *actual consuming service* | OUT OF SCOPE until consumer, durable dedup store and atomic effect boundary are named; Spec 05 does not promise exactly-once. |
| Reversals and end-to-end ATM/payment scenario | Later owning integration/reversal specifications | OUT OF SCOPE except explicit contracts required for Spec 06. |

**Regression discipline:** preserve existing passing tests; only add new tests for new contracts, integration boundaries or uncovered negative/security cases. If a failure reveals an earlier-spec regression, fix it at the original owning component and update that original test catalogue/evidence, with a cross-reference from Spec 06. Do not rename/reclassify old tests as new acceptance work. Avoid duplicating TC-05-013/014 or TC-06-022/023.

**Current evidence:** Spec 06 branch head `50f1873ea1c7c7843300df9cd28333500ddfed16` passed standard CI #386 (GitHub Actions run 43641883662). This is a workflow-level PASS, not proof that every documented acceptance item is closed. PR #3 remains draft; no merge authorization. Historical status lines above are snapshots and may be superseded by the linked evidence register.


## Spec 06 P0 close-out and Spec 07 handoff — 2026-11-14

**Decision: P0 implementation substantially complete; FORMAL CLOSURE / PR MERGE PENDING.** Do not interpret this as production readiness or as permission to merge PR #3. The existing acceptance checklist near the top is historical and has not been silently checked off. CI #386 passed at `50f1873ea1c7c7843300df9cd28333500ddfed16`; subsequent Spec 05 documentation sync commits have not been verified by an exact-head CI run. PR #3 remains draft.

**P0 implemented boundary:** immutable ISO-like 0100/0110 synthetic field model; JSON REST SYSTEM-role access; real fraud evaluation through the existing service and Spec 05 outbox; separate deterministic synthetic-funds policy; correlated response codes; PostgreSQL-backed authorization replay, conflict rejection and concurrent request serialization. No actual ISO 8583 wire protocol, issuer funds ledger, cash dispense or proprietary ATM protocol.

**Evidence already owned by Spec 06:** TC-06-012/013 authenticated controller and HTTP contract; TC-06-017 safe HTTP 503 unknown-outcome retry guidance (CI #286); TC-06-022 committed authorization recovered after separate JVM termination before HTTP response (CI #309); TC-06-023 independently applied disposable SQL fixture, rollback and Hibernate validate (CI #306). CI #386 is a successful full standard workflow checkpoint for its exact SHA, not a guarantee that every privacy or production migration gate passed. Preserve the evidence register's older test counts and exact SHAs; do not re-run or rename Spec 05 TC-05-013/014 as Spec 06 tests.

**Explicit accepted-scope exclusions / unresolved review items:**
1. **Security (SEC-X01/SEC-X02):** existing privacy tests cover authentication-filter URI suppression/MDC cleanup, generic exception response/log events and an encoded JSON MDC allowlist. They do not certify every log message, allowlisted MDC value, throwable stack trace, third-party logger or actual deployed logging profile. Review before production use; no blanket privacy PASS.
2. **API compatibility:** generic sanitised 400/404/409/500 responses and retryable 503 semantics require consumer-contract review before treating them as a stable externally published API. No live client compatibility claim.
3. **Replay identity retention (S06-D05):** indefinite reservation of terminal/STAN/RRN identity; conflicting reuse fails closed. No TTL, purge, generation-aware reuse or production traffic acceptance. Follow-up owner: authorization architecture/operations, before production-like STAN reuse.
4. **Schema/deployment (S06-D06):** CI #306 proves independently applied **test fixture** and Hibernate validation, not approved production DDL migration or rollback deployment.
5. **Operational/fault limits:** no real issuer funds, actual network fault-injection matrix, full soak/production resilience, or manual PIT run for the current branch. Spec 05 lease hardening is deferred and not required for Spec 06 P0.

**Closure gate:** verify latest branch head CI after documentation reconciliation; ensure catalogue/evidence are aligned; obtain explicit reviewer approval for the narrowed P0 scope and documented exclusions. Until then status is **READY FOR P0 REVIEW**, not CLOSED. Do not merge PR #3 autonomously.

**Spec 07 handoff:** next specification owns a **headless synthetic ATM withdrawal state machine and dispense simulation**, consuming Spec 06's authenticated authorization contract and correlated outcome. Model request -> authorization -> approved/declined -> simulated dispense success/failure and a safe terminal state. A fraud APPROVED result alone must never trigger dispense; only a positive simulated authorization permits advancing. Specify idempotent ATM command identity and state transitions; do not duplicate Spec 06 response replay or Spec 05 outbox publishing. Real cash hardware, NDC/Diebold, real issuer funds, reversals and cross-service consumer deduplication belong to their separately identified owners. Before starting Spec 07 implementation, inventory earlier specs and record its own stable TC-07 IDs, acceptance tests, and CI evidence.


## Formal Spec 06 P0 acceptance — 2026-11-14

**Status: CLOSED — narrowed simulated-authorization P0 accepted by project owner for merge of PR #3.** Explicit approval received to close and merge with the documented limitations. Exact pre-closure tested head: `1753351d9b4503fa82fd2bc338a2d286927d80f9`; [CI #391](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43643646629) **SUCCESS** (Backend Build, Test & Coverage; Frontend Build & Tests; Terraform Format & Validate). This documentation-only acceptance commit occurs **after** the tested SHA; no new code or tests were introduced by the acceptance record. Prior historical OPEN/PR-draft statements are superseded for the narrowed P0 acceptance decision.

**Accepted exclusions:** no real issuer authorization, ATM hardware/dispense or ISO 8583 wire interoperability; no approved production migration; no terminal/STAN/RRN reuse after retention expiry; no universal logging/stack-trace privacy certification or external API compatibility approval; no production resilience/soak guarantee; no downstream Kafka consumer exactly-once guarantee. Spec 05's opt-in lease publisher remains disabled by default and **not accepted**; TC-05-015–018 hardening remains deferred. These exclusions must be resolved by their owning workstreams before any production-like rollout.

**Handoff:** Spec 07 owns the synthetic ATM withdrawal/dispense state machine; reuse existing fraud, transactional outbox and authorization replay, without copying their implementation or acceptance tests. This acceptance authorizes PR #3 merge, **not production deployment**.
