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
