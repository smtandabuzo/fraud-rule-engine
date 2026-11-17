# TC-09-013 — Trusted synthetic reversal-outcome contract (proposal)

**Status:** design proposal only; not implemented or accepted. Follow-up to [issue #9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9) and merged [PR #6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6). **Spec 09 remains PARTIAL.** This is a synthetic lab protocol; it is **not** an ISO 8583 issuer protocol, real settlement/compensation evidence, or a cash-dispense interface.

## Existing baseline (do not reimplement)

- The loopback ATM listener on `127.0.0.1` accepts synthetic `0200` and `0420`; the latter verifies the original identity and registers only one durable `PENDING` reversal attempt, returning **`0430/91`** regardless of duplicate advice.
- `JdbcPaymentReversalAttemptRepository` can token-fence transition `PENDING → UNKNOWN`; a verified HMAC **test fixture** can already atomically record `CONFIRMED` or `FAILED` and append immutable evidence. Exact replay is read-only and conflicting evidence is rejected.
- `SyntheticReversalOutcomeEvidence` includes `paymentId`, `attemptToken`, SHA-256 request fingerprint, original DE90, source reference, terminal outcome and observation timestamp, authenticated with versioned domain-separated HMAC-SHA256.
- HMAC verification alone proves only that an actor possessed the **fixture signing key**, not that a second service independently observed a reversal. Signing and observing must not be conflated.

## Narrow proposed trust boundary

```text
local operator / synthetic host
  └── signed request/observation?  [UNTRUSTED until verified]
       └── independent synthetic outcome authority
            ├── private, separately provisioned authority key or authenticated identity
            ├── append-once authoritative synthetic outcome register
            └── immutable observation for attempt token + original identity
                 └── payment reconciliation adapter
                      ├── strict authority/identity/expiry/policy validation
                      ├── token-fenced transactional evidence + state commit
                      └── only then optional correlated 0430 response
```

The synthetic authority **must not be the same untrusted caller supplying the advice**. Its receipt must come from a dedicated local test endpoint/store, with **independently provisioned** credentials and an explicit allowlist of authority identities. Do not place authority signing keys on incoming ISO fields, frontend requests or logs. The server's existing `TrustedTerminalResolver` controls terminal fixture provenance; it does **not** validate reversal outcomes.

## Proposed authority response envelope (new version; do not silently reinterpret the existing fixture format)

| Field | Validation |
| --- | --- |
| `schemaVersion` | Exact version string; reject unknown major versions |
| `authorityId` | Server-configured allowlisted synthetic authority; never selected by untrusted request |
| `paymentId`, `attemptToken` | Must match persisted payment and one registered reversal attempt |
| `requestFingerprint`, `originalDe90` | Exact match to stored command and recorded DE90 |
| `sourceReference` | Unique, immutable idempotency key, one authoritative outcome per attempt |
| `outcome` | `CONFIRMED`, `FAILED` or `UNKNOWN`; **UNKNOWN is not terminal** |
| `observedAt` | Bounded skew, timestamp freshness and monotonic ordering policy to be specified/tested |
| `proof` | Authenticated canonical bytes including domain, version, authority, attempt identity, outcome and timestamp; constant-time verification |

Use a **length-prefixed/domain-separated** canonical representation for signatures, not JSON text or concatenated free-form strings. Reject missing/malformed fields, wrong issuer/authority, mismatched references, unknown schema version and contradictory terminal states. Store only sanitized references/digests and the authority identity needed for audit; not credentials or raw financial payloads.

## State and acknowledgement contract

| Durable previous status | Verified authority observation | Permitted effect | Wire response |
| --- | --- | --- | --- |
| `PENDING` / `UNKNOWN` | missing, malformed, expired or unauthenticated | stay unresolved; no further side effect | `0430/91` |
| `PENDING` / `UNKNOWN` | valid `UNKNOWN` | safely mark or retain `UNKNOWN`; no authorization to repeat reversal | `0430/91` |
| `PENDING` / `UNKNOWN` | valid `CONFIRMED` | atomic final status + append-only source evidence | only a separately tested, semantically valid acknowledgement; never synthesize `00` just from fixture possession |
| `PENDING` / `UNKNOWN` | valid `FAILED` | atomic final status + append-only source evidence | explicitly specified and tested failure mapping; not `00` |
| `CONFIRMED` / `FAILED` | same authenticated evidence | immutable read-only replay | respond from committed state, with no new side effect |
| `CONFIRMED` / `FAILED` | different/contradictory observation | reject, alert and preserve original committed result | fail closed |

**Important protocol decision before implementation:** distinguish acceptance/receipt of `0420` advice from authoritative *completion* of reversal. Define exact `0430` DE39 semantics and whether later reconciliation is asynchronous; no successful response until this is explicitly reviewed. The existing `0430/91` is deliberate and safe for the current demo.

## Follow-up delivery as separate small PRs

1. **Contract + threat-model review (this PR):** agree on authority identity, authenticated envelope, failure taxonomy and response semantics. No runtime behavior change.
2. **Authority verifier + negative tests:** a new isolated adapter and tests for forged authority, stale keys, replay, conflict, mismatched DE90/attempt, expired evidence and observation ordering. No listener wire change.
3. **Persistent reconciliation integration:** connect trusted observation to existing payment-owned repository, with token fencing and evidence uniqueness; no second side-effect on retry.
4. **Wire/restart acceptance:** only after the response contract is accepted, implement correlated listener response and crash/restart integration evidence. Verify final `0430` with PostgreSQL.
5. **Operational runbook:** only then update TC-09-013 status and evidence with actual job IDs, exact SHA and test counts.

## Explicit non-goals and safeguards

- No real issuer/acquirer integration, cash dispense or money movement.
- No claim of end-to-end exactly-once external effects; only scoped durable transitions and replay protection.
- No Kafka/outbox, performance or alerting claims (tracked in [issue #10](https://github.com/smtandabuzo/fraud-rule-engine/issues/10)).
- No changes to the general fraud engine, merchant service or frontend dependency audit ([issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11)).
- No automatic retry after an uncertain reversal, no destructive migration/volume reset and no exposure of secret fixtures.
