# ATM and Merchant Fraud Boundary — Refactoring Plan

**Status:** In progress. This branch records the intended split without deleting functionality or changing active Spec 09 work.

## Repository ownership

- This repository (`fraud-rule-engine`) retains the reusable fraud evaluation engine, security, persistence, Redis, Kafka and outbox patterns, together with synthetic ATM authorization, ISO-inspired message handling, simulator, financial lifecycle, recovery and reversals.
- [`fraud-rules-engine-merchants`](https://github.com/smtandabuzo/fraud-rules-engine-merchants) will own merchant-specific assessment DTOs and Avro events, merchant/MCC rules, merchant-specific duplication keys, merchant workflows and associated UI/tests/docs.

## Current coupling that must be resolved

1. `MerchantRiskRule` currently participates in the general fraud-rule list; ATM policy must exclude it without inventing MCC.
2. `TransactionAssessmentRequest` requires merchant identity/MCC. Provide a typed ATM assessment boundary rather than supplying dummy merchant values.
3. Merchant-specific duplicate detection uses account + merchant + amount. Financial authorization replay must remain a separate durable identity contract.
4. `fraud-common` transaction events currently include merchant fields. Version or split contracts; do not silently break existing consumers.
5. Preserve Spec 05 outbox semantics and Spec 06–09 evidence; do not remove existing tests until equivalent standalone merchant coverage is passing.

## Sequencing

1. Characterize existing merchant and ATM behaviour with tests; inventory config, schemas, DB migrations, UI, CI and docs.
2. Establish standalone merchant application and green tests in the new repository.
3. Introduce ATM-specific request/policy boundaries in this repository, preserving shared core capabilities.
4. Verify both builds, event compatibility, schema migrations and recovery paths.
5. Remove merchant-only paths from this repository only after migration parity and review.

## Documentation

The existing root `README.md` and `docs/DESIGN.md` contain extensive core-system and ATM material. Preserve and progressively revise them to make ATM the primary use case, while moving merchant-specific instructions and examples into the new repository. Historical design/test evidence should remain attributable and clearly marked as historical where necessary.

**Verification status:** Planning documentation only; no code has been moved or tested by this change.
