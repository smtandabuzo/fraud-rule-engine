# Task 07: ISO 8583 ATM Demonstration Profile

## Status and scope
- **Design baseline:** ISO 8583:1987 **project-specific demonstration profile**, implemented as a synthetic-only codec, framing library and authorization-decision boundary; profile acceptance and PR merge remain subject to review.
- **Not** a certification of interoperability with a bank switch, Postilion, NDC/Diebold, or a full ISO 8583 standard implementation.
- **Implemented module:** `transaction-service` (`com.fraudengine.transaction.iso8583`); no standalone `payment-integration-service` or headless ATM simulator is deployed.
- **Verification:** CI #453 SUCCESS on `a329b79c34da8493fcf428b0258be26890403727`; CI #454 SUCCESS on the subsequent evidence-only commit `d9c12a7b4c9cc80e96a96552d34c09a44436eed0`. See the test catalogue and test-evidence document.
- **Current limitations:** The HTTP test targets a loopback Spec 06 contract stub, not the running fraud service; no production TCP listener, authenticated end-to-end persistence/replay validation, ATM dispense or financial posting/reversal effects.

## Transport and encoding (explicit project choices)
- TCP stream with unsigned **2-byte big-endian length prefix** (length excludes prefix).
- Message body: **4 ASCII digits MTI**, then **8-byte binary primary bitmap**, followed by data elements in ascending order.
- Support a secondary bitmap **only when DE90 is present**; reject other unsupported secondary data elements.
- Data elements are ASCII numeric or ASCII alphanumeric unless specified; fixed-length fields padded/validated per field contract.
- **Current v1 field set is fixed-length only.** No LLVAR field is defined or implemented. A future LLVAR extension would require an explicit field contract, implementation and tests; no PAN or track data is supported.
- Strict maximum frame size, read timeout and malformed-frame rejection; never log raw frames.
- Demo transport is not encrypted by this profile; use loopback/isolated test environment. A deployed network would require an approved transport-security design.

## Supported message types
- `0200` — financial request (withdrawal)
- `0210` — financial response
- `0420` — reversal advice
- `0430` — reversal advice response

## Field-level contract

| DE | Name | Encoding / length | 0200 | 0210 | 0420 | 0430 |
|---|---|---|---|---|---|---|
| 3 | Processing code | n6 fixed | R | R | R | R |
| 4 | Amount in minor units | n12 fixed | R | R | R | R |
| 7 | Transmission date/time | n10 MMDDhhmmss UTC | R | R | R | R |
| 11 | STAN | n6 fixed | R | R | R | R |
| 12 | Local transaction time | n6 hhmmss | R | O | O | O |
| 13 | Local transaction date | n4 MMDD | R | O | O | O |
| 37 | Retrieval reference number | an12 fixed | R | R | R | R |
| 39 | Response code | an2 fixed | — | R | — | R |
| 41 | Terminal ID | ans8 fixed | R | R | R | R |
| 49 | Currency numeric ISO 4217 | n3 fixed | R | R | R | R |

**Reversal original-data field DE90** requires a secondary bitmap (DE90 > 64). **Profile decision:** support a 16-byte primary+secondary bitmap whenever DE90 is present; primary bit 1 indicates the secondary bitmap. Reject unsupported secondary fields.

| DE | Name | Encoding | 0200 | 0210 | 0420 | 0430 |
|---|---|---|---|---|---|---|
| 90 | Original data elements | n42 fixed: original MTI n4 + original STAN n6 + original transmission datetime n10 + original acquiring institution ID n11 + original forwarding institution ID n11 | — | — | R | O |

DE90 institution IDs are **profile-defined synthetic identifiers**, consistently carried in the simulation's trusted terminal configuration. They must not be represented as actual banking institution IDs. If original institution IDs cannot be reliably constructed, reject reversal rather than invent them from unrelated fields. Future profile refinement may explicitly introduce DE32/DE33 and matching source values.

## Processing code and response policy
- DE3 withdrawal processing code: `010000` **project-profile choice**, not a universal ISO standard rule.
- DE39 initial response codes: `00` approved; `05` declined; `12` invalid transaction; `30` format error; `91` simulated issuer/switch unavailable; `94` duplicate/conflicting request; `96` processing error. Meanings are project-defined and must be validated against the chosen profile tests.
- Reversal `0430` code `00` only when reversal outcome is confirmed in the simulation; unknown outcome must not be reported as success.
- Replayed identical request must reproduce its prior business response; `94` is reserved for conflicting identity/payload, not legitimate retransmission.

## Correlation, state and security
- Internal immutable payment ID and message ID are independent of STAN, RRN and terminal ID.
- Reversal must correlate using DE90 original MTI/STAN/date/institution identifiers plus stored original transaction context; validate amount/currency/terminal/RRN consistency according to the profile.
- No PAN (DE2), PIN block (DE52), track data (DE35/45), MAC or production cryptography in v1.
- Account/customer context is supplied through a **trusted synthetic simulator fixture / server-side lookup**, not invented from ISO fields. Unmapped context causes explicit rejection.
- Use bounded timeouts, frame length limits, validation, masked structured logs, no raw sensitive payload logging.

## Acceptance criteria

**Verification snapshot:** Codec/bitmap/DE90 format, framing (including loopback socket timeout), malformed input, protocol correlation, privacy exception handling and synthetic authorization-boundary tests are CI verified. Cross-service persistence/replay, production listener security and payment/ATM lifecycle remain outside the verified slice. The checklist below is the original target contract, not a declaration that all items are complete; see the test catalogue for per-case status.
- [ ] Golden-message encode/decode tests for all four MTIs.
- [ ] Primary/secondary bitmap and DE90 round-trip tests.
- [ ] Length-prefix fragmentation/coalescing tests on TCP.
- [ ] Invalid MTI, bitmap, length, amount, currency, dates and missing fields rejected.
- [ ] 0200 ↔ 0210 identity and response-code correlation verified.
- [ ] 0420 ↔ 0430 reversal original-data correlation verified.
- [ ] Retransmission, conflicting duplicate, timeout and unknown-outcome tests.
- [ ] No unsupported fields silently accepted; no real PAN/PIN/test-secret leakage.
- [ ] Protocol simulator exercises actual payment/fraud path.

## Dependencies
- Task 06 domain/assessment compatibility and Task 09 transaction persistence/reversal state machine.
- Task 08 simulator uses this same documented profile.


## Implementation kickoff and cross-spec ownership gate — 2026-11-14

**Starting baseline:** Spec 06 PR #3 merged into `main` at `0d94045d622b31c1716e642b375a702470ceaa42`. This specification proceeds on branch `spec/07-iso8583-atm-profile`. The kickoff baseline had no implementation or tests; later sections and the current status above supersede that historical state.

**Spec 07 owns:** strict project-specific binary-bitmap/ASCII-field codec, 2-byte big-endian TCP framing, supported MTI/DE profile validation, correlated 0200/0210 and 0420/0430 message contracts, bounded frame and read timeouts, rejection of unsupported fields, safe synthetic-only diagnostics. Implement the smallest testable protocol library and loopback transport adapter before any ATM state machine.

**Must REUSE, not reimplement:** Spec 06 synthetic authorization request identity, fraud adapter, funds policy, durable HTTP replay and failure semantics; Spec 05 transactional fraud outbox and recovery. Spec 07 may map validated profile fields into the existing authorization boundary but must not create a second fraud evaluation or duplicate persisted authorization response/replay logic.

**Other owners:** Spec 08 headless ATM client, dispense success/failure and scenario runner; Spec 09 payment lifecycle, durable payment state, reversal processing and reconciliation. Spec 07 tests DE90 encoding/correlation **format**, not reversal business effects. The earlier profile's 'protocol simulator exercises actual payment/fraud path' criterion is an integration dependency requiring Specs 08–09, not an isolated Spec 07 P0 codec closure gate.

**Protocol choices to verify before implementation:** unsigned 2-byte network-order length prefix excluding the prefix; ASCII MTI; 8-byte primary bitmap and 8-byte secondary only for DE90; fixed and LLVAR field lengths; strict field order, unsupported-field rejection, maximum frame size, valid numeric dates/amount/currency; synthetic trusted context rather than PAN/PIN/track. No real ISO certification or production network-security claim.

**First acceptance sequence:** TC-07-001 codec golden 0200/0210; TC-07-002 0420/0430 and DE90 secondary bitmap; TC-07-003 fragmentation/coalescing and frame-size bounds; TC-07-004 invalid bitmap/field/date/amount/currency/MTI; TC-07-005 correlation/retransmission identity without duplicate authorization effects; TC-07-006 log/privacy synthetic sentinel and malformed input; TC-07-007 loopback adapter -> existing Spec 06 authorization with explicit mapping and safe unknown outcome. No TC-07 test is PASS at kickoff. Record executable class/method, CI SHA, run URL and exclusions in dedicated catalogue/evidence files before closure.

**Safety:** never infer physical cash dispensing from fraud APPROVED or ISO response code alone. No real cardholder data, PAN, PIN, track, issuer network, proprietary ATM protocol or physical device operation. PR requires explicit acceptance and merge approval under `SPEC-CLOSURE-GATE.md`.


## Accepted architectural clarification — 2026-11-15

**Keep message classifications separate.** Spec 06 synthetic authorization remains `0100` request / `0110` response. Spec 07 ATM financial-message profile remains `0200` request / `0210` response, plus `0420` / `0430` reversal message *format*. These MTI pairs have different semantics and must **not** be relabelled, blindly translated, or treated as interchangeable.

**Integration design:** The financial-message handler may call the existing Spec 06 authorization **capability as a subordinate decision dependency**, using an explicit internal application contract and server-side trusted synthetic context. It must not rewrite a `0200` financial message into a purported `0100` ISO message, and must not return a `0210` as though the authorization response alone completed a withdrawal. Payment lifecycle and durable financial effects belong to Spec 09; headless ATM dispense simulation belongs to Spec 08. Spec 07 owns validation, encoding, transport framing and protocol correlation only. Preserve the already merged Spec 06 API, replay and outbox behavior.

**TC-07-007 scope correction:** Do not require direct `0200 -> 0100` MTI mapping. For Spec 07, verify the protocol-facing handler can parse a financial request, derive a safe internal authorization command via an explicitly documented boundary, and propagate a simulated authorization decision without claiming financial completion. Full withdrawal outcome and reversal effects are cross-spec integration acceptance in Specs 08–09. A network endpoint and production switch interoperability are out of scope.

## Owner-approved cross-service integration deferral — 2026-11-15

The project owner explicitly approved deferring **TC-07-007's running Spec 06 service integration**. TC-07-007 remains **OPEN / PARTIAL**. The existing loopback HTTP contract-stub test verifies request shape, trusted synthetic context, MTI separation, correlation and safe response handling, but does **not** verify the running Spec 06 service's authentication, durable persistence, replay, conflict or recovery behavior.

Revisit this requirement as a cross-service acceptance gate during Spec 08/09 integration, **before any end-to-end payment/ATM demo is accepted**. Use an isolated synthetic environment and capture executable test evidence, exact CI run and commit. The approved deferral permits consideration of Spec 07 protocol-only closure with an explicit exception; it does not authorize marking TC-07-007 PASS, treating authorization as financial completion, or merging PR #4 without a separate approval.
