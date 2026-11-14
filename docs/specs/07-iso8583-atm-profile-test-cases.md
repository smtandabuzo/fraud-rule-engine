# Spec 07 — ISO 8583 ATM Demonstration Profile Test Catalogue

**Status:** PLANNED — no Spec 07 executable test has passed yet. Source baseline: Spec 06 merged commit `0d94045d622b31c1716e642b375a702470ceaa42`. Preserve stable TC IDs and update this file with exact executable class/method, test fixture, expected result, CI run and limitations as implementation proceeds.

| ID | Requirement / scenario | Expected acceptance | Status |
| --- | --- | --- | --- |
| TC-07-001 | 0200/0210 golden-message codec | Deterministic round-trip and valid primary bitmap, fixed/variable lengths | NOT IMPLEMENTED |
| TC-07-002 | 0420/0430, DE90 | Secondary bitmap and original-data n42 round-trip, strict correlation fields | NOT IMPLEMENTED |
| TC-07-003 | TCP stream framing | Unsigned 2-byte length; fragmented/coalesced frames; maximum-size rejection | NOT IMPLEMENTED |
| TC-07-004 | Strict malformed input | Invalid MTI, unsupported bit, date, amount, currency, length or missing DE rejected safely | NOT IMPLEMENTED |
| TC-07-005 | Protocol correlation/retransmission | Response retains correct STAN/RRN/terminal/currency; identical replay preserves outcome, conflicting duplicate rejected by existing Spec 06 logic | NOT IMPLEMENTED |
| TC-07-006 | Privacy/security | Synthetic-only fixtures; no raw frame or sensitive identifiers in logs; bounded timeouts | NOT IMPLEMENTED |
| TC-07-007 | Loopback authorization adapter | Validated 0200 maps to existing Spec 06 authorization; declines/unknown never imply dispense | NOT IMPLEMENTED |

**Excluded:** ATM client/scenario runner/dispense (Spec 08); durable payment lifecycle and reversal business effects (Spec 09); Spec 05 outbox crash/retry and Spec 06 replay implementation (reuse, no duplicate test IDs). All test methods and CI evidence are pending.
