# Task 07: ISO 8583 ATM Demonstration Profile

## Status and scope
- **Design baseline:** ISO 8583:1987 **project-specific demonstration profile**; finalized as the proposed implementation contract, subject to user approval of the profile.
- **Not** a certification of interoperability with a bank switch, Postilion, NDC/Diebold, or a full ISO 8583 standard implementation.
- **Modules:** proposed `payment-integration-service` and headless ATM simulator.
- **No implementation or tests yet.**

## Transport and encoding (explicit project choices)
- TCP stream with unsigned **2-byte big-endian length prefix** (length excludes prefix).
- Message body: **4 ASCII digits MTI**, then **8-byte binary primary bitmap**, followed by data elements in ascending order.
- No secondary bitmap in v1; reject unsupported bit 1 / DE > 64.
- Data elements are ASCII numeric or ASCII alphanumeric unless specified; fixed-length fields padded/validated per field contract.
- Variable length data elements use **2 ASCII digits length (LLVAR)**; no PAN or track data in the v1 profile.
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

**Reversal original-data field DE90** is part of the target reversal design, but it **requires a secondary bitmap (DE90 > 64)**. Therefore v1 must either (A) implement secondary bitmap and DE90 or (B) use a documented limited-profile correlation mechanism. **Decision: choose (A)** for the implementation target: a 16-byte bitmap (primary+secondary) whenever DE90 is present; primary bit 1 indicates secondary bitmap. The prior primary-only restriction above is superseded for DE90-bearing messages. The codec must reject all other unsupported secondary fields.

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
