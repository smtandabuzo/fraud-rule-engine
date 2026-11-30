# I1 — Flyway foundation and legacy compatibility
DFR-B02 accepted at 2322e5ca53b9487c9328b37f80e1e139046beb84, merged 22e277470c345f281e8ff72701513b048017d801. I1A tests only: Java 25, Boot BOM 3.5.3 manages Flyway core/PostgreSQL module and JDBC driver; exact resolved versions and execution pending CI. Test-scoped dependencies, startup Flyway explicitly disabled, isolated probe SQL only. No application schema migration.

## Explicit baseline classifier contract (I1B)
Read-only inspection before any seed, Hibernate update, baseline or migrate. Verify target fraud database identity, PG16, expected schema namespace, full normalized catalog including columns/defaults/constraints/indexes/functions/triggers and separate owner/ACL inventory. Unknown objects or missing required objects stop; no counts-only classification. Ignore only explicitly documented environment differences. Existing Flyway history takes precedence: verify checksums, versions, expected structural state and privileges; invalid history stops. No automatic baseline, repair or clean.
| Class | Required evidence | Future action |
|---|---|---|
| EMPTY | No application objects or history; approved provisioning objects only | Migrate from V1 |
| HISTORICAL | Exact approved historical structural manifest, no history | Explicit baseline 1 then V2 |
| CURRENT | Exact approved current structural manifest, no history | Explicit baseline 2 |
| MANAGED | Valid history and matching expected catalogue | Validate then migrate |
| UNKNOWN | Any mismatch, mixed state, unverified identity or history | Stop without mutation |
Version numbers illustrative until actual migration scripts accepted. PR151 historical source-derived fixture is not deployed provenance. Classification does not authorize baseline: serialize inspection and mutation with deployment exclusion, recheck fingerprint immediately before explicit operation. Preserve all data; no credentials or row data in catalogue evidence.

## Focused sequence
I1A dependency and disposable probe: one migration, repeat no-op, validate, actual server/driver/Flyway version; zero skips; normal CI regression. I1B read-only classifier and exact catalogue fixtures, negative drift/history tests. I1C actual V1/V2 SQL and populated fresh/historical/current upgrade and failure tests. I1D managed startup, audit DDL ownership transfer, controlled seed and restricted identity verification. All production MIG01–09,14–16,18–19 and TC-18-B-018 remain NOT RUN. No authority change or retained assessor DB access. 

## I1B-01 bounded classifier acceptance
Functional head a0e70680b7b87b7f0cc99e7db3051c96a576663e; CI 46416209207 SUCCESS. Surefire artifact 15378056768 independently verified SHA256 b050d93e691644b31d17ddb6cc36a038af9f9c26ebc6abf169f27d00fa908977. Individual XML: exactMatchesAndOrderIndependence, rejectsDriftAndUnverifiedInputs, rejectsAmbiguousManifests all passed (3 tests, 0 failures/errors/skips, suite 0.014s). Backend XML totals: fraud 375, payment 148, transaction 80, gateway 25; 628 total, 625 passed, 3 skipped, zero failures/errors. Synthetic comparison only: exact sorted definitions, unique match, preliminary name/PG16/completeness checks, history rejected. No genuine BASE-01–16 acceptance; no approved manifests, fingerprint, full identity, catalogue reader, managed history validation or startup wiring. I1B-01 bounded acceptance pending documentation CI and merge. I1B-02 next: read-only repeatable-read catalogue and explicit identity verification, no mutation or migration SQL.
