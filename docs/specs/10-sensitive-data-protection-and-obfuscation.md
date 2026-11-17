# Task 10: Sensitive Data Protection, Masking and Obfuscation

## Status and scope
- Cross-cutting security requirement recorded 2026-11-13; implementation and verification **pending**.
- Applies to all current and planned modules: fraud-service, transaction-service, api-gateway, transactional outbox, Kafka, PostgreSQL/Redis, ISO 8583 adapter, payment-integration-service, headless ATM simulator, CI, tests, tracing, metrics, error responses and operational tooling.
- This document defines acceptance requirements; it does **not** claim that the existing application already complies.
- Coordinate with Specs 05–09; do not change their functional contracts silently.

## Security principles
- **SEC-10-01 — Data minimization:** classify sensitive fields at input boundaries (payment credentials/PAN, national identifiers, customer/account identifiers, authentication tokens, secrets, IP addresses and other personal data). Collect, propagate and retain only what is needed for a defined business purpose.
- **SEC-10-02 — Application code:** centralize reusable masking/redaction and safe error formatting; avoid secrets, identifiers and unredacted payloads in exception messages, `toString()`, debug dumps, audit events and generated DTO logging. Validate inputs before persistence or publication. Use opaque correlation IDs wherever possible.
- **SEC-10-03 — Logs and telemetry:** redact sensitive values **before** logging or exporting traces, spans, baggage, metrics labels, exception stack-context, HTTP bodies and Kafka payloads. Prefer allowlisted structured fields. Never log full PAN, PIN/PIN block, CVV, access tokens, passwords or full national identifiers. Avoid high-cardinality personal identifiers as metric labels.
- **SEC-10-04 — Database writes:** do not persist unnecessary sensitive fields. For fields needed operationally, use irreversible tokenization/hash or partial masking **when plaintext is not required**; where reversible values are required, use appropriately managed encryption at rest, access controls and retention/deletion policy. Masking is not a substitute for encryption, and irreversible masking must not break reconciliation or payment correctness.
- **SEC-10-05 — Events/outbox:** review each existing Avro field for necessity. Restrict sensitive fields in outbox and Kafka; where the current contract requires them, document justification, access controls, encryption/retention and migration plan. Never silently modify the authoritative `FraudEvaluationCompleted` Avro contract under Spec 05.
- **SEC-10-06 — ISO 8583/ATM:** treat card data and any PIN-related fields as high sensitivity; exclude real cardholder and secret material from the simulator. Use synthetic, non-sensitive test values. Do not record raw ISO 8583 frames containing sensitive fields in logs or test artifacts.
- **SEC-10-07 — Secrets:** use secret managers/environment injection appropriate to deployment; never hard-code real credentials or commit them. Rotate exposed real secrets and prevent secret values in CI output and exception diagnostics.
- **SEC-10-08 — Test data:** use clearly synthetic fixtures, not real personal records. Test-only credentials must be isolated from production. Ensure fixtures satisfy applicable validation constraints; replace sensitive-looking identifiers with non-sensitive values when feasible.
- **SEC-10-09 — Access, transport and retention:** enforce least privilege, TLS for network boundaries where appropriate, encrypted backups, limited data retention, secure deletion and controlled access to operational exports.
- **SEC-10-10 — Failure behaviour:** redaction failures must not leak raw data through fallback loggers or exception paths. Preserve diagnosability with sanitized codes, internal correlation IDs and bounded error metadata.

## Implementation approach
1. Inventory field-level data flows: REST, Kafka, PostgreSQL/Redis, outbox, ISO 8583, logs/traces and tests. Mark classification, business necessity, retention and current exposure.
2. Define explicit field allowlists for each persistence, event and telemetry boundary. Introduce shared redaction utilities and safe serialization/logging conventions.
3. For existing outbox `customerId` and other required event fields, document the compatibility/security trade-off before altering schema or storage. Consider opaque pseudonymous IDs where contract semantics allow.
4. Add negative tests that inject recognizable sensitive sentinel values and assert absence from logs, emitted events, error responses and stored columns **unless explicitly authorized and protected**.
5. Document access controls, encryption, key lifecycle, retention and migration requirements; verify in CI without exposing sensitive test fixtures.

## Acceptance criteria
- [ ] Data-flow and field classification register reviewed.
- [ ] Application-level logging, exception and telemetry redaction tested.
- [ ] Database storage minimizes or appropriately protects sensitive fields; required data remains functionally correct.
- [ ] Outbox/Kafka payload minimization and existing contract compatibility verified.
- [ ] ATM/ISO 8583 simulator uses only synthetic data; raw sensitive frames are not logged.
- [ ] Secret scanning and safe test fixtures validated.
- [ ] Security regression tests and evidence recorded in GitHub.
- [ ] No unverified compliance or production-readiness claims.

## Governance note
This is a portfolio security baseline inspired by payment-data protection principles; it does not itself establish PCI DSS, POPIA or any other certification/compliance status. Review applicable obligations before deployment with real data.


## 20 November synthetic demonstration — minimum security gate (incremental)

**Boundary inventory (observed source, not full-stack audit):**

| Boundary | Current synthetic handling | Remaining security gate |
| --- | --- | --- |
| ATM framed ISO 8583 subset | `AtmProfileCodec` allowlists MTI and DE3/4/7/11/12/13/37/39/41/49/90; PAN DE2, PIN DE52, track DE35 and cryptographic MAC fields are not supported. The listener returns sanitized ISO response codes without logging frame bytes. | Verify rejection of disallowed fields and malformed frames in regression; never add raw-frame diagnostic logging. |
| ATM fraud HTTP client | `AuthenticatedAtmFraudHttpClient` sends synthetic account/customer IDs over HTTPS (HTTP only for loopback), authenticates via injected SYSTEM credential, logs opaque correlation UUID, verdict and HTTP status only. | Added negative error-body/log sentinel regression; run and inspect results. Environment/secret provisioning must be checked separately. |
| Payment PostgreSQL | Payment lifecycle stores synthetic terminal/RRN/STAN, amount/fingerprint, reversal routing and signed synthetic outcome evidence; no PAN/PIN or real cardholder data fields. | Inspect grants, retention, migration/backups, and verify no real identities entered via fixture configuration. |
| ATM telemetry | `AtmScenarioTelemetry` permits fixed status enumerations and process-salted opaque correlation reference; no raw request or secret fields. | Retain existing telemetry tests; confirm operational log collection outside the Java code does not capture environment variables or raw requests. |
| Kafka/outbox and other services | Shared Spec 10 scope still includes Kafka, Avro, outbox, API gateway, fraud service, trace pipeline and CI. | **NOT VERIFIED here**; preserve contract compatibility and do not claim whole-project masking compliance. |

**Evidence classification:** New `AuthenticatedAtmFraudHttpClientTest.sec10UntrustedHttpErrorBodyDoesNotAppearInOperationalLog` uses clearly synthetic marker values in HTTP credentials, synthetic account/customer context and an untrusted HTTP 503 body, then asserts they do not appear in the Java HTTP client's operational log messages. Committed in `5c1989f`; **NOT YET RUN**. Expected payment module test count: **116** if all prior 115 and this new test execute.

**Release principle:** An allowlisted synthetic ATM protocol and negative Java logging regression support only the synthetic-demo security baseline. They do not establish PCI DSS/POPIA certification, estate-wide secret scanning, distributed telemetry redaction, or suitability for real cardholder information.


## SEC-10-03 focused HTTP error-path log regression — operator local PASS (17 Nov 2026 15:26:58 SAST)

- Operator reported Maven reactor **BUILD SUCCESS** at `2026-11-17T15:26:58+02:00`; `payment-integration-service` **116 tests, 0 failures, 0 errors, 0 skips**; all four selected reactor projects SUCCESS; 03:25 elapsed.
- The added `sec10UntrustedHttpErrorBodyDoesNotAppearInOperationalLog` is included in this payment-module regression. It checks synthetic credential, account/customer, response marker and RRN absence in the ATM HTTP client's Java operational logs on a synthetic HTTP failure, while preserving a safe UNAVAILABLE outcome.
- **Evidence classification: OPERATOR-OBSERVED LOCAL PASS.** The supplied summary does not establish exact git checkout SHA, individual Surefire report contents or an independently verified GitHub CI job.
- **Boundary:** this is a single HTTP-client negative logging test, not completed application-wide redaction, CI secret scanning, Kafka/outbox minimization, or PCI DSS/POPIA compliance. The broader Spec 10 acceptance checklist remains open.
