# Spec 07 — ISO 8583 ATM Demonstration Profile Test Catalogue

**Status:** IMPLEMENTED IN PART — CI #453 SUCCESS at `a329b79c34da8493fcf428b0258be26890403727` and CI #454 SUCCESS at `d9c12a7b4c9cc80e96a96552d34c09a44436eed0`. The historical progress notes below retain their original timestamps; earlier “CI pending” labels describe the state at the time, not the current status. See `07-iso8583-atm-profile-test-evidence.md` for exact verification and exclusions. Source baseline: Spec 06 merged commit `0d94045d622b31c1716e642b375a702470ceaa42`.

| ID | Requirement / scenario | Expected acceptance | Status |
| --- | --- | --- | --- |
| TC-07-001 | 0200/0210 golden-message codec | Deterministic round-trip and valid primary bitmap, fixed/variable lengths | CI VERIFIED — scoped codec tests |
| TC-07-002 | 0420/0430, DE90 | Secondary bitmap and original-data n42 round-trip, strict correlation fields | IMPLEMENTED — CI PENDING |
| TC-07-003 | TCP stream framing | Unsigned 2-byte length; fragmented/coalesced frames; maximum-size rejection | PARTIAL — CI verified framing; production listener excluded |
| TC-07-004 | Strict malformed input | Invalid MTI, unsupported bit, date, amount, currency, length or missing DE rejected safely | PARTIAL — CI verified malformed-input tests |
| TC-07-005 | Protocol correlation/retransmission | Response retains correct STAN/RRN/terminal/currency; identical replay preserves outcome, conflicting duplicate rejected by existing Spec 06 logic | PARTIAL — CI verified protocol correlation; durable replay owned by Spec 06 |
| TC-07-006 | Privacy/security | Synthetic-only fixtures; no raw frame or sensitive identifiers in logs; bounded timeouts | PARTIAL — CI verified privacy tests; runtime logging audit excluded |
| TC-07-007 | Financial protocol/authorization boundary | Validated 0200 remains a financial message; explicitly typed internal authorization dependency; no financial completion or dispense inferred from authorization alone | PARTIAL — CI verified handler, stub HTTP and failure tests; live Spec 06 excluded |

**Excluded:** ATM client/scenario runner/dispense (Spec 08); durable payment lifecycle and reversal business effects (Spec 09); Spec 05 outbox crash/retry and Spec 06 replay implementation (reuse, no duplicate test IDs). Test methods and CI evidence are recorded in subsequent sections and the evidence file; cross-service and lifecycle acceptance remain outstanding.

## Implementation mapping — first codec slice

- **TC-07-001:** `AtmProfileCodecTest.tc07001RequestAndResponseGoldenRoundTrip` — 0200/0210 round trips and framing, not yet independent byte-for-byte golden fixture.
- **TC-07-002:** `AtmProfileCodecTest.tc07002ReversalSecondaryBitmapAndOriginalData` — 0420/0430 DE90 and secondary bitmap round trips; business reversal correlation remains Spec 09.
- **TC-07-004:** `AtmProfileCodecTest.tc07004RejectsUnsupportedFieldTruncationAndInvalidAmount` — partial malformed-input coverage; expand invalid dates, unsupported bitmap bits, malformed response and currency cases.
- **All three:** source in `transaction-service/src/main/java/com/fraudengine/transaction/iso8583/AtmProfileCodec.java`; tests in `transaction-service/src/test/java/com/fraudengine/transaction/iso8583/AtmProfileCodecTest.java`. CI pending; no acceptance PASS claimed.

## Follow-up stream framing slice — CI pending

- **TC-07-003:** `AtmProfileFramingTest.tc07003FragmentedFrameReadsAndCoalescedFrames`, `tc07003RejectsTruncatedAndOversizedFrames`. Uses a deliberately one-byte-at-a-time input stream, sequential frames, truncated prefix/body and oversized prefix; actual socket timeout behavior remains pending.
- **TC-07-004 additional:** `AtmProfileFramingTest.tc07004RejectsUnsupportedBitmapAndInvalidDate`. Unsupported DE2 bit and invalid transmission month rejected. Broader malformed cases remain.
- **Source:** `transaction-service/src/main/java/com/fraudengine/transaction/iso8583/AtmProfileFraming.java`; tests in `transaction-service/src/test/java/com/fraudengine/transaction/iso8583/AtmProfileFramingTest.java`.
- **Baseline:** CI #399 PASS at `281f20a6e3c014deea9e75b2282fa1125bb906d7` covers the **prior codec slice only**; does not verify this new framing slice.

## CI #405 and follow-up validation mapping

- [CI #405](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43683121430) **SUCCESS** at `c510e73584d92ff5035b9b988ebcedb3d2f46e72`: validates first codec, streaming framing and related test changes; TC-07-003 can be treated as **CI-verified for in-memory stream fragmentation/coalescing and bounds**, not real socket timeout or production network behavior.
- **TC-07-004 expanded (new CI pending):** `AtmProfileCodecValidationTest.tc07004RejectsInvalidCurrencyDateTimeProcessingCodeAndResponseShape`, `tc07004RejectsUnsupportedSecondaryBitsAndIncorrectLengthPrefix`.
- **TC-07-005 partial (new CI pending):** `AtmProfileCodecValidationTest.tc07005ResponsePreservesProtocolCorrelationFields`; verifies protocol response fields only. Existing Spec 06 replay and conflict semantics are reused and must not be duplicated as a new persistence implementation.

## CI #408 and TC-07-006 privacy slice

- [CI #408](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43683775742) **SUCCESS** at `353d85e50fcf5f4b3babd06c4d902758e1b46a1c`. Expanded TC-07-004 and protocol-correlation-only TC-07-005 tests now CI verified.
- **TC-07-006 new tests:** `AtmProfilePrivacyTest.tc07006MalformedFrameDoesNotEchoPayloadOrSensitiveIdentifiers`, `tc07006StreamingFailureSuppressesRawPayload`, `tc07006NoPanPinOrTrackDataElementAccepted`. Test code added after #408, **CI pending**. These assert exception-message privacy and unsupported DEs, not a complete runtime logging audit or socket timeout test.

## CI #411 and accepted boundary decision

- [CI #411](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43684404974) **SUCCESS** at `ce601cc620cac9c7d399297ae45cdce10f846027`; TC-07-006 exception-message privacy and unsupported sensitive-DE tests are CI verified. This does not constitute complete logging/timeout certification.
- **TC-07-007 contract correction:** Financial `0200/0210` and authorization `0100/0110` remain separate. Financial-message handler can use Spec 06 decision capability through a typed internal boundary; never blindly rewrite MTIs. Payment effects are Spec 09 and ATM dispense is Spec 08.

## TC-07-007 initial executable boundary (CI pending)

- `AtmFinancialAuthorizationBoundary.extract` derives a typed internal `AuthorizationIntent` from a validated 0200 financial request, without altering its MTI or claiming approval/financial effects. The record intentionally excludes customer/account data and any dispense state.
- `AtmFinancialAuthorizationBoundaryTest.tc07007ExtractsInternalIntentWithoutChangingFinancialMessageType` and `tc07007RejectsResponseAsRequestAndDoesNotCreatePaymentOutcome` are committed but not yet CI verified.
- **Still outstanding:** trusted server-side context resolution, actual call to Spec 06 durable authorization capability, safe timeout/unknown-outcome behavior and protocol response orchestration. No end-to-end integration claim.

## CI #417 and TC-07-007 decision port slice

- [CI #417](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43684979750) **SUCCESS** at exact SHA `96e517367ed9c3662873590951fcbd8d7e4915d7`; typed intent extraction and MTI separation tests verified.
- **New CI pending:** `AtmAuthorizationDecisionPort` defines a trusted server-side simulation context, authorization decision statuses and a narrow authorization dependency; `AtmFinancialDecisionHandler` invokes the dependency after resolving terminal context, without fabricating 0210 financial completion.
- **Tests pending:** `AtmFinancialDecisionHandlerTest.tc07007UsesTrustedResolverAndSingleAuthorizationDependency`, `tc07007UnknownAuthorizationOutcomeCannotBeTreatedAsApproval`, `tc07007MissingTrustedContextRejectsBeforeAuthorization`.
- **Not yet implemented:** real adapter invoking the Spec 06 durable service, trusted fixture lookup implementation, timeout wiring, financial state/response. Unit-test decision port uses fakes; **do not claim end-to-end integration**.

## TC-07-007 trusted synthetic fixture resolution — CI pending

- `ConfiguredAtmTrustedContextResolver` provides an immutable, explicitly supplied terminal allowlist implementing `TrustedContextResolver`. It returns no account/customer context for unknown terminals, rejects malformed terminal identifiers and invalid fixture configuration, and copies its configuration defensively.
- `ConfiguredAtmTrustedContextResolverTest.tc07007KnownTerminalResolvesOnlyExplicitTrustedFixture` and `tc07007DefensivelyCopiesFixturesAndRejectsUntrustedConfiguration` exercise allowlisted/unknown terminals and configuration isolation.
- **Scope limit:** This is an in-memory trusted fixture resolver, not yet a Spring-wired authenticated end-to-end integration, a secret manager, or a deployed terminal registry. No financial outcome or cash dispensing is claimed. Await exact-head CI before marking PASS.

## TC-07-003 real loopback TCP verification — CI pending

- `AtmProfileSocketIntegrationTest.tc07003ActualLoopbackSocketAcceptsFragmentedAndCoalescedFrames` verifies two valid `0200` frames over an actual loopback TCP socket, including a deliberately split length prefix and consecutive frames.
- `AtmProfileSocketIntegrationTest.tc07003ActualLoopbackSocketEnforcesReadTimeoutOnIncompleteFrame` verifies that a configured finite socket read timeout raises `SocketTimeoutException` when only one prefix byte arrives.
- **Limitations:** This is loopback-only protocol framing, not a deployed TCP listener, TLS, network fault injection, service authorization integration or ATM simulation. Exact-head CI must pass before recording the tests as verified.

## TC-07-007 executable loopback HTTP contract path — CI pending

- `AtmFinancialHttpIntegrationTest.tc07007RealHttpTransportUsesTrustedContextAndSeparateAuthorizationMti` starts a loopback HTTP stub, calls `AtmFinancialDecisionHandler` with a validated `0200`, resolves an explicitly allowlisted synthetic terminal, and exercises `AtmAuthorizationHttpAdapter` over a real HTTP connection.
- The stub checks the SYSTEM API-key header, separate internal `0100` authorization request, trusted synthetic account context, and responds with correlated `0110` decline; the handler must return `DECLINED` without changing the original financial MTI or claiming financial completion.
- **Scope limit:** The server is a contract stub, **not the running Spec 06 fraud-service**. This verifies transport, payload and orchestration, not durable replay, persistence, role enforcement, or an end-to-end payment lifecycle. CI pending.

## TC-07-007 negative authorization HTTP contract tests — CI pending

- `AtmAuthorizationHttpAdapterTest.tc07007TimeoutAndInterruptedCallRemainUnknown`: HTTP timeout and interrupted call cannot produce approval; interrupted status is preserved.
- `AtmAuthorizationHttpAdapterTest.tc07007InvalidResponseAndTransientHttpStatusesRemainUnknown`: unauthorized/forbidden/rate-limited/server-error responses and malformed or incomplete JSON cannot produce approval.
- `AtmAuthorizationHttpAdapterTest.tc07007BadRequestRemainsExplicitRejection`: HTTP 400 remains an explicit invalid-request rejection rather than a success or silent decline.
- These tests use a mocked HTTP client and synthetic data; no live service, retry, or durable state guarantee is asserted. Await exact-head CI before marking verified.

## Current verification and closure decision — CI #454

- [CI #453](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43693916737) **SUCCESS** at `a329b79c34da8493fcf428b0258be26890403727`: includes the loopback TCP tests, real HTTP transport against a synthetic Spec 06 contract stub, and timeout/HTTP failure/malformed-response tests.
- [CI #454](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43694119912) **SUCCESS** at `d9c12a7b4c9cc80e96a96552d34c09a44436eed0` (documentation evidence update). This is not a claim that the live Spec 06 service was started.
- **Open integration gap:** A running Spec 06 service with authenticated request handling, durable replay and conflict behavior has not been exercised by Spec 07 tests. Keep TC-07-007 **PARTIAL** until covered or explicitly deferred by an approved cross-spec gate.
- **Out of scope for Spec 07:** Physical or simulated ATM dispense (Spec 08), durable financial posting/reversal state machine (Spec 09), switch certification, production TCP/TLS listener.
- **Closure:** No merge or final acceptance is implied by passing CI. Obtain explicit user approval after review of outstanding integration and deployment limitations.

## Approved deferral — TC-07-007 live Spec 06 integration (2026-11-15)

**Decision: APPROVED DEFERRED REQUIREMENT; TC-07-007 remains OPEN / PARTIAL.** The project owner explicitly approved deferring a test against the **running Spec 06 service** (authenticated HTTP request, durable authorization replay, conflict response and persistence) rather than treating the existing synthetic HTTP contract-stub test as full integration acceptance.

**Current verified scope:** Typed financial intent, trusted allowlisted synthetic context, separate `0200` financial and `0100` internal authorization semantics, real loopback HTTP to a contract stub, safe negative/unknown outcomes and CI-verified tests.

**Re-entry gate:** Before claiming end-to-end ATM/payment integration or closing TC-07-007, start the actual Spec 06 service with its required dependencies in an isolated synthetic test environment; verify authenticated request acceptance and rejection, correlated authorization outcomes, same-identity replay, conflicting-identity rejection, durable database effects and failure recovery. Record executable test names, environment, CI run and SHA. No live customer/payment credentials or data.

**Ownership and timing:** Cross-service integration gate to be revisited during Spec 08/09 integration planning, before integrated demo acceptance. Spec 07 protocol-only PR may be reviewed for closure with this documented exception; deferral is **not** permission to mark TC-07-007 PASS, claim a completed withdrawal, or merge PR #4 without separate explicit merge approval.
