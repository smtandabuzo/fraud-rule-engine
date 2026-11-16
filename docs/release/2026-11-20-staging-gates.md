# Friday release: CI to staging promotion gates

Status on 16 Nov 2026: **PROPOSED, NOT DEPLOYED**. An opt-in Compose smoke test exists and is distinct from a continuously running payment service. There is no claim of AWS staging configuration, cloud account access, secrets, signed image artifacts or a working external ATM fraud adapter.

## Gate 1 — build and isolated synthetic smoke (automatic after merge)

Workflow: `.github/workflows/payment-demo-smoke.yml`. It validates the isolated Docker Compose PostgreSQL schema, password-authenticated TCP connection, actual framed `0200/0210`, persisted approved/blocked/unavailable outcomes and repeat-identity replay. Failure must stop promotion. Record workflow run ID, source commit SHA, exit status and sanitized assertion summaries. Never publish fixture credentials or raw payloads.

**Limit:** A green Java CI or fixture smoke build does *not* establish a live payment service, a running Keycloak UI, a deployed staging container, or a real fraud evaluation call. Workflow is configured for pushes to both `spec/09-payment-lifecycle-recovery` and `main`, and for manual dispatch. The first successful Compose workflow run still needs to be inspected; configuration is not proof of execution. PR #6 stays draft/unmerged pending human decision.

## Gate 2 — continuously runnable local integration

Before any staging deployment:
- Introduce a real payment-service startup / container entrypoint and graceful shutdown, independent of short-lived Maven `exec:java` fixture.
- Connect to a separately owned payment PostgreSQL schema via least-privilege runtime identity and explicit migrations. No Hibernate auto-DDL, developer password defaults, or shared merchant ownership.
- Replace environment-selected `SYNTHETIC_DEMO_FRAUD_VERDICT` with an authenticated, ATM-specific fraud endpoint with fail-closed timeouts, safe idempotency and explicit signed/traceable response semantics. Fraud approval must remain distinct from simulated issuer approval.
- Verify synthetic `0200/0210`, duplicate replay and durable dispense-failure/reversal behaviour with running services. No `0430/00` may be labelled durable reversal confirmation without an authoritative committed record.
- Validate the actual Keycloak login, role authorization and maker/checker actions for the merchant admin UI independently. Do not repoint that UI to ATM APIs or expose local realm passwords.
- Prove restart and database persistence with a new process/container, collect sanitized diagnostic evidence and log correlation.

## Gate 3 — staging environment (operator-provisioned)

- Choose an AWS staging target (existing application platform preferred; avoid a new EKS cluster for the Friday deadline) with reachable container registry, network isolation, private PostgreSQL and secrets store.
- Require explicit environment approval, HTTPS for browsers and authenticated internal APIs; **never publish raw ISO loopback TCP**, PostgreSQL, Redis, Keycloak dev admin or Maven smoke containers to the internet.
- On a protected staging deployment job: resolve the immutable image digest built from the exact green commit, verify image provenance, deploy infrastructure-reviewed manifests, wait for health, run the same end-to-end scenarios using dedicated synthetic fixtures, and capture deploy SHA/digest, startup/health and sanitized response/persistence evidence.
- Disable automatic promotion on flaky tests, missing secrets, lost connectivity, or unresolved financial state; no fallback to synthetic fraud verdict in staging.
- Configure rollback to last verified image without deleting transaction data. Require that database migrations are compatible with rollback.

## Gate 4 — ongoing verification and release

- Once staging credentials, target deployment manifests and signed image supply chain are actually configured, enable branch-to-staging promotion on successful relevant `main` CI only; block production release pending independent authorization and operational/security review.
- Schedule a staging health + smoke check at a sensible cadence after its environment is available; no fake health check against a nonexistent endpoint.
- Keep distinct evidence ledgers for **CI Java**, **containerized fixture**, **local integration**, **staging end-to-end**, **security** and **reversal/recovery**. A green earlier gate never substitutes for later gates.

## Current blockers

**REL-P0-06 remains OPEN**: owner-local Podman smoke success is not yet observed, payment service lacks a long-running entrypoint and real fraud API integration, and AWS staging target/auth/secrets/deploy permissions are not established. These are blockers, not items silently resolved by the new CI workflow.
