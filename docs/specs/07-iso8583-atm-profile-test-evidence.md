# Spec 07 — Verification Evidence

**Status:** NOT STARTED / NO SPEC 07 CI ACCEPTANCE YET.

## Baseline
- Base: `main` after merged Spec 06 PR #3, merge commit `0d94045d622b31c1716e642b375a702470ceaa42`.
- Branch: `spec/07-iso8583-atm-profile`.
- Existing Spec 06 CI #391 is inherited regression evidence, **not** evidence that Spec 07 protocol functionality exists.

## Evidence log

| Test case | Executable test class/method | Exact commit | CI run URL | Result | Limitation |
| --- | --- | --- | --- | --- | --- |
| TC-07-001–007 | Pending | Pending | Pending | NOT RUN | No protocol implementation yet |

**Closure:** requires exact-head CI, source/test mapping, negative/timeout/security coverage, documented exclusions, reviewer approval and explicit PR merge authorization. No production ISO interoperability claim.

## CI checkpoint — 2026-11-15

- [CI #399](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43645186445): **SUCCESS**, exact branch SHA `281f20a6e3c014deea9e75b2282fa1125bb906d7`. Verifies initial codec and first TC-07-001/002/004 tests under the repository workflow; do not infer independent golden-vector acceptance or production ISO compliance.
- Subsequent streaming TCP frame reader/writer and TC-07-003 / additional TC-07-004 tests were committed **after #399**. They require a fresh exact-head CI run. No socket-level timeout/real network fragmentation claim yet; stream tests are deterministic in-memory.

## CI #403 failure triage and correction — 2026-11-15

- [CI #403](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43682661764) **FAILED** at `4af7cadac3c115d379c4f4e01496a75ba628e3b6` in `transaction-service` test compilation; frontend and Terraform jobs passed.
- Exact compiler error: `AtmProfileFramingTest.java:[40,42] unreported exception java.io.IOException; must be caught or declared to be thrown`.
- Root cause: `tc07003RejectsTruncatedAndOversizedFrames` invokes the checked-exception-declaring `AtmProfileFraming.read` inside an `assertNull` lambda without handling the exception.
- Correction commit `da9303b5d05e2e18cb0cf2e638676eaf17c3b658`: test method declares `throws Exception`; production code unchanged.
- **Verification:** fresh CI at corrected head is pending. Do not record TC-07-003/004 as PASS until the new run succeeds.

## CI #405 regression recovery — 2026-11-15

- [CI #405](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43683121430): **SUCCESS**, exact head `c510e73584d92ff5035b9b988ebcedb3d2f46e72`; previous CI #403 test-compilation error corrected.
- Verifies TC-07-003 stream framing tests and additional TC-07-004 malformed bitmap/date tests at that commit. In-memory one-byte reads are not a live TCP network fault-injection test; socket read-timeout configuration remains unverified.
- Subsequent `AtmProfileCodecValidationTest` extends TC-07-004 and introduces partial protocol-only TC-07-005. **New exact-head CI pending**; do not claim these additional assertions passed yet.

## CI #408 and privacy follow-up — 2026-11-15

- [CI #408](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43683775742) **SUCCESS** at exact SHA `353d85e50fcf5f4b3babd06c4d902758e1b46a1c`. TC-07-004 extended malformed profile and TC-07-005 protocol response-correlation assertions passed as part of repository CI.
- New TC-07-006 `AtmProfilePrivacyTest` tests reject unsupported PAN/track/PIN data elements and ensure malformed profile/stream error messages do not echo synthetic identifiers or raw payload. **Not included in #408**; new CI pending. No blanket logging privacy or real TCP timeout certification.

## CI #411 and distinct MTI contract — 2026-11-15

- [CI #411](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43684404974): **SUCCESS** at exact SHA `ce601cc620cac9c7d399297ae45cdce10f846027`. TC-07-006 privacy negative tests included. Socket timeouts, full structured-log audit and live network fault-injection remain unverified.
- Accepted architecture: preserve Spec 06 `0100/0110` authorization and Spec 07 `0200/0210` financial MTIs as separate message contracts. A financial handler may reuse authorization decisions through a typed internal dependency, not wire-MTI rewriting. TC-07-007 implementation and end-to-end acceptance remain pending.

## CI #417 and pending decision-port integration — 2026-11-15

- [CI #417](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43684979750): **SUCCESS** at `96e517367ed9c3662873590951fcbd8d7e4915d7`. Typed financial-intent extraction verified; authorization and financial MTIs remain separate.
- Subsequent `AtmAuthorizationDecisionPort`, `AtmFinancialDecisionHandler`, and `AtmFinancialDecisionHandlerTest` are **CI pending**. They use a test double for the authorization port; no invocation of the real Spec 06 durable service yet. Decision handler returns UNKNOWN on a thrown authorization-port runtime failure, never approval; missing trusted context is rejected before invoking authorization. No 0210 financial completion, withdrawal posting or dispense behavior implemented.

## TC-07-007 decision outcome semantics — 2026-11-15

- Reviewed Spec 06 `DurableSimulatedAuthorizationService` and `SimulatedAuthorizationController`: durable replay collisions throw `IllegalStateException`, invalid inputs `IllegalArgumentException`, database lock/timeouts may be unknown; actual service is in `fraud-service`, whereas Spec 07 protocol library is in `transaction-service`. Do not add an invalid circular module dependency or duplicate the durable service.
- Updated decision handler so missing trusted terminal context rejects before authorization; invalid/conflicting authorization input rejects explicitly (without echoing exception details), while other runtime/transport failures yield UNKNOWN, never APPROVED. Tests updated for conflict vs transport uncertainty.
- **CI #422** was still running when last checked at prior SHA `ccd00c6cd0a05cb5e505a4e22f46e21ca5bc7fed`. New commits after that SHA require a fresh exact-head CI verification.
- Actual cross-module Spec 06 adapter, authenticated transport, bounded timeout, and live end-to-end test remain pending. Recommend explicit HTTP client adapter using the existing authenticated synthetic authorization endpoint or an extracted shared application contract, rather than coupling `transaction-service` to `fraud-service` internals.

## CI #425 and Spec 06 HTTP adapter slice — 2026-11-15

- [CI #425](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43685792972): **SUCCESS**, exact SHA `be79c4edfb556e76ff0249e284c3b4891b94af3b`. TC-07-007 decision-handler conflict vs UNKNOWN semantics verified.
- Subsequent `AtmAuthorizationHttpAdapter` calls the existing authenticated Spec 06 `POST /api/v1/simulated-authorizations` JSON contract using `X-API-Key`, bounded per-request timeout, HTTPS (localhost HTTP allowed for local testing), and validates the returned 0110 correlation fields. It sends a *separate internal* synthetic authorization request (0100) as a subordinate decision; **does not reclassify the original 0200 financial MTI**. Response 409/400 rejects; transport failure/non-200/invalid correlation produces UNKNOWN.
- `AtmAuthorizationHttpAdapterTest` mocks HTTP client responses and validates headers, request timeout, correlation, conflicting replay, transport uncertainty, and insecure remote endpoint rejection. **New CI pending**. No live authenticated integration, server-side context fixture implementation, full financial completion, or cash dispense. Credentials must be provisioned securely outside source control.

## CI #435 — HTTP adapter test fix verified (2026-11-15)

- [CI #435](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43689798318) **SUCCESS** at exact commit `9f703edaf19777b9a311b46c0314615d4a515d73` after fixing Mockito nested-stubbing and an extra parenthesis in `AtmAuthorizationHttpAdapterTest`.
- The GitHub Actions workflow passed including the transaction-service test suite. This verifies the HTTP adapter's **mocked** contract cases, not an authenticated live call to Spec 06, production security, a completed financial `0210` response, or cash dispensing.
- PR #4 remains open; trusted synthetic context provisioning, real cross-service integration and remaining Spec 07 network verification are outstanding.

## CI #453 — Spec 07 loopback transport and negative-path verification (2026-11-15)

- [CI #453](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43693916737) **SUCCESS** at exact SHA `a329b79c34da8493fcf428b0258be26890403727`. Build, Test & Coverage, Frontend Build & Tests, and Terraform Format & Validate all passed.
- **TC-07-003:** `AtmProfileSocketIntegrationTest.tc07003ActualLoopbackSocketAcceptsFragmentedAndCoalescedFrames` and `tc07003ActualLoopbackSocketEnforcesReadTimeoutOnIncompleteFrame` verify actual loopback TCP framing and bounded socket read timeout.
- **TC-07-007:** `AtmFinancialHttpIntegrationTest.tc07007RealHttpTransportUsesTrustedContextAndSeparateAuthorizationMti` verifies handler → trusted fixture resolver → HTTP adapter → synthetic Spec 06 contract stub, with distinct `0200` and `0100` message semantics.
- **TC-07-007 negative paths:** `AtmAuthorizationHttpAdapterTest.tc07007TimeoutAndInterruptedCallRemainUnknown`, `tc07007InvalidResponseAndTransientHttpStatusesRemainUnknown`, and `tc07007BadRequestRemainsExplicitRejection` verify safe handling of timeout, interruption, HTTP failures, malformed responses and explicit rejection.
- **Exclusions:** This is not a live fraud-service integration, database replay test, production TCP/TLS listener, Spec 09 financial lifecycle or Spec 08 ATM dispense. Spec 07 integration acceptance remains partial.

## Owner decision — approved TC-07-007 deferral (2026-11-15)

The project owner approved deferring the running Spec 06 integration verification. **TC-07-007 stays OPEN / PARTIAL**, despite CI-verified synthetic HTTP contract tests. Authentication, durable replay/persistence, conflict behavior and recovery against the actual running Spec 06 service remain unverified here.

**Re-entry:** Complete and record an isolated synthetic cross-service integration test during Spec 08/09 integration, before integrated demo acceptance. This decision is not a test PASS, not proof of payment completion and not approval to merge PR #4. The documentation commit recording this decision requires its own CI verification.
