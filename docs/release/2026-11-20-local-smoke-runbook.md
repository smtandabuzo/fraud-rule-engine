# Friday release — first local ATM payment smoke test

**Scope:** isolated, synthetic-only local demonstration, **not** live fraud integration or production deployment. Requires Java 25, Maven, Podman Desktop with a Docker-compatible context, and Docker Compose-compatible CLI. Do not start a second container engine. No real card, account, PIN, identity or funds.

## 1. Prerequisites and isolation

The separate `docker-compose.payment-demo.yml` runs only a PostgreSQL 16 fixture on loopback host port 5434 and reads the review/test schema on first database initialization. It **does not change or start** the established merchant/Keycloak Compose stack. The data volume is `payment-demo-data`. Never delete it without an explicit decision; existing data will persist and schema init runs only on first initialization.

Check your Podman Desktop context before starting services. Do not run destructive compose commands against existing environments.

## 2. Local PostgreSQL

From the repository root, in a shell using the Podman-compatible Compose context:

```bash
export SYNTHETIC_PAYMENT_DB_PASSWORD='<choose-disposable-local-password>'
docker compose -f docker-compose.payment-demo.yml up -d payment-demo-db
docker compose -f docker-compose.payment-demo.yml ps
```

If the preferred Podman setup uses `podman compose`, use that command instead, with the same Compose file. Confirm the database health check before running the Java harness.

## 3. Run the containerized smoke test (preferred)

The opt-in `payment-demo-smoke` service runs Maven and the synthetic Java CLI **inside a container**, against the isolated `payment-demo-db` service. It uses the same explicit Confluent dependency bootstrap approach as the existing project Dockerfiles. It does not publish a payment socket outside its own container.

```bash
export SYNTHETIC_DEMO_FRAUD_VERDICT='APPROVED'
export SYNTHETIC_DEMO_RRN='SYN000000001'
export SYNTHETIC_DEMO_EXPECTED_CODE='00'
docker compose -f docker-compose.payment-demo.yml --profile smoke run --build --rm payment-demo-smoke
```

Run the same command for `SYN000000002` with `BLOCKED` and `05`; then `SYN000000003` with `UNAVAILABLE` and `91`. The same database volume is reused, verifying durable state without destructive resets. Check the process exit code; an unexpected wire response or mismatched persisted issuer/authorization state fails the smoke command.

**This is a short-lived test container, not a long-running payment server, and is not proof of authenticated fraud-service integration.** Build the image and inspect actual output before claiming local PASS. Use `podman compose` if that is the configured Compose provider.

## 4. Alternative host-Java command

```bash
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
export SYNTHETIC_PAYMENT_JDBC_URL='jdbc:postgresql://127.0.0.1:5434/payment_demo'
export SYNTHETIC_PAYMENT_DB_USER='payment_demo'
export SYNTHETIC_DEMO_FRAUD_VERDICT='APPROVED'
export SYNTHETIC_DEMO_RRN='SYN000000001'
export SYNTHETIC_DEMO_EXPECTED_CODE='00'
mvn -pl payment-integration-service org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
  -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmLocalDemoMain \
  -Dexec.classpathScope=runtime -B --no-transfer-progress
```

The harness connects to real PostgreSQL, starts a **loopback-only** bounded TCP server, sends a framed synthetic ISO `0200`, verifies the returned `0210`, and reads the durable result through a fresh JDBC query. Re-run the same command to verify that the same identity is replayed without rebuilding a separate payment.

For blocked/unavailable negative scenarios, use a distinct synthetic RRN **without deleting or resetting the database**, for example:
```bash
export SYNTHETIC_DEMO_FRAUD_VERDICT='BLOCKED'
export SYNTHETIC_DEMO_RRN='SYN000000002'
export SYNTHETIC_DEMO_EXPECTED_CODE='05'
# Run the same Maven exec invocation above.
```
For missing/unavailable fraud assessment, choose a third unique RRN, set `SYNTHETIC_DEMO_FRAUD_VERDICT='UNAVAILABLE'` and `SYNTHETIC_DEMO_EXPECTED_CODE='91'`. Running BLOCKED after APPROVED against an unchanged already-persisted payment will legitimately replay the prior APPROVED result, not reevaluate fraud. This is intentional idempotency. A response mismatch now throws and fails the smoke command, rather than merely printing an unexpected result.

Expected report labels: `mode=SYNTHETIC_LOCAL_FIXTURE`, `response=00`, `clientStatus=RESPONSE_APPROVED_UNVERIFIED`, `persistedAuthorization=APPROVED`, `persistedIssuerCode=00`. These are assertions/expectations, not executed evidence.

## 5. Operational limitations and next acceptance gate

- The verdict is injected by `SYNTHETIC_DEMO_FRAUD_VERDICT`, **not** returned from a running authenticated Spec 06 ATM assessment endpoint.
- This is a one-command local demo, **not** a continuously running containerized payment service, an internet-facing listener or a safe production deployable.
- No real issuer, funds posting, clearing, dispense, reversal execution, external audit provenance or live-banking readiness.
- Database password/environment variables are development-only. Never commit credentials or real data. Use a secrets manager and dedicated least-privilege roles before staging.
- The existing merchant fraud administration UI continues to require a separate live Keycloak/Redis/gateway test and must not be silently repointed to ATM data.
- **Verification status:** code/Compose/runbook committed. Containerized smoke and this final source SHA remain **UNVERIFIED** until matching CI and a real local Podman smoke run. A successful Java CI does not prove the Compose container starts. Confirm Maven build + actual smoke output and record SHA before accepting REL-P0-06.

Next steps: (1) verify this exact harness builds, (2) execute local smoke via correct Podman context, (3) replace injected fraud verdict with authenticated ATM-specific adapter, (4) package a truly running deployable payment service and repeat tests on staging.


## 6. Repeatable CI gate and promotion boundary

The opt-in `.github/workflows/payment-demo-smoke.yml` workflow runs the same Compose fixture in GitHub Actions (automatic on `spec/09-payment-lifecycle-recovery` and, after merge, on `main` when relevant source paths change; manual `workflow_dispatch` also configured). It generates a fresh CI-only database password, validates password-authenticated TCP access, builds the smoke image once, and verifies:
1. Original approved `SYN000000001` -> `00` and persisted approval.
2. Exact RRN replay with configured `BLOCKED` -> previously recorded `00`, no new decision.
3. Distinct blocked `SYN000000002` -> `05`, no issuer response.
4. Distinct unavailable `SYN000000003` -> `91`, unresolved.

**Do not assume this workflow passed merely because it was committed.** A workflow run with the job marked SUCCESS, the above commands all exiting zero, and its tested commit SHA is required. A green run from this workflow has not yet been verified in this checkpoint. It does not deploy to staging.

### Immediate local verification without resetting payment data

When `SYNTHETIC_PAYMENT_DB_PASSWORD` matches the *existing initialized* `payment_demo` role, from the updated checkout and configured Podman-compatible Compose context run:

```bash
docker compose -f docker-compose.payment-demo.yml --profile smoke config --services
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
docker compose -f docker-compose.payment-demo.yml \
  exec -T -e PGPASSWORD="$SYNTHETIC_PAYMENT_DB_PASSWORD" payment-demo-db \
  psql -h 127.0.0.1 -U payment_demo -d payment_demo -X -v ON_ERROR_STOP=1 -tAc 'SELECT 1'
```

The TCP password-authenticated SQL query must print `1`. This distinguishes a working login from the container's default Unix socket peer/trust configuration. Never publish the password or include it in run logs.

Then run the approved, blocked and unavailable Compose smoke cases from section 3. Record **both** the smoke-command exit status and the sanitized `mode=SYNTHETIC_LOCAL_FIXTURE ...` summary. On success, the output must contain a matching wire code, client status, persisted authorization and issuer code. Do not use `docker compose down -v`; the persistent fixture records let us check durable replay.

This proves a local **synthetic fixture** path only; it must not be represented as integration with the live ATM fraud service, Keycloak, external issuer, or dispensing device.

See `docs/release/2026-11-20-staging-gates.md` for the separate staging readiness checks.


## 17 Nov 2026 — existing database reversal migration (non-destructive)

An existing persistent `payment_demo` volume has been operator-confirmed to contain `payment_lifecycle` and `payment_original_routing` but **not** `payment_reversal_attempt` or `payment_reversal_outcome_evidence` (`t|f|f|t`). The bootstrap SQL file only runs on initial empty-volume initialization. **Do not reset, remove, or replace the volume.**

From the repository root after pulling the latest branch and confirming the intended local Docker/Podman Compose context, inspect `docs/sql/migrations/2026-11-17-synthetic-reversal-tables.sql`. Then, for your existing local *synthetic* payment DB only, run:

```bash
docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db \\
  psql -U payment_demo -d payment_demo -X -v ON_ERROR_STOP=1 \\
  < docs/sql/migrations/2026-11-17-synthetic-reversal-tables.sql
```

The migration creates exactly two missing tables, inside `BEGIN/COMMIT`, checks preconditions and reports a read-only four-table result. Expected final line is `t|t|t|t` (psql output may also include DDL/transaction messages). It intentionally refuses a second run or a partially present schema rather than silently glossing over drift. Existing transaction rows must remain untouched. **This runbook is not evidence it has been executed; require operator-observed exit status and post-check result.** For a production environment, require backups, grants, schema migration/versioning and separate change approval.


## Fail-closed startup gate (new; unverified source)

The long-running `SyntheticAtmLocalServerMain` now performs a read-only `SyntheticPaymentSchemaReadiness.verify` check on the configured PostgreSQL connection before binding its loopback ATM listener. If required lifecycle, recovery, original-routing, reversal-attempt or reversal-evidence tables/columns are missing, it aborts with a sanitized schema-incomplete message. This does not run migrations or change database records.

A Testcontainers regression tests success on the complete review schema and fail-closed behavior when the two reversal tables are absent. Expected payment module count is **117**; **new code has not yet passed Maven or live runtime verification**. The local non-destructive migration from the prior section must be operator-confirmed independently before this runtime can start with reversal support.


## Startup schema test locally PASSED — runtime migration still pending

The operator's 17 November 2026 15:43:44 SAST Maven summary reported **117/117 payment tests passing** and reactor BUILD SUCCESS. The regression exercising a complete PostgreSQL schema and a missing-reversal-table startup refusal is included. This is a **local unit/integration regression**, not evidence that the existing persistent `payment_demo` volume has been migrated. Its last confirmed schema presence result was `t|f|f|t`; apply and verify the previously committed forward-only two-table migration before attempting runtime smoke.


## Release acceptance: reversal constraints and non-destructive runtime smoke

**Observed local DB baseline (17 Nov):** all four core tables exist (`t|t|t|t`); `payment_reversal_attempt` and `payment_reversal_outcome_evidence` each have seven expected NOT NULL columns. The two-table migration correctly refused to run once at least one reversal table already existed. **Do not reapply it**.

**1. Inspect actual installed constraints (READ ONLY):**

```bash
docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db \
  psql -U payment_demo -d payment_demo -X -P pager=off -c "
SELECT c.conrelid::regclass AS table_name, c.contype AS kind,
       c.conname AS constraint_name, pg_get_constraintdef(c.oid) AS definition
  FROM pg_constraint c
 WHERE c.conrelid IN ('public.payment_reversal_attempt'::regclass,
                      'public.payment_reversal_outcome_evidence'::regclass)
 ORDER BY c.conrelid::regclass::text, c.contype, c.conname;"
```

Expected per installed review schema (inspect full definitions, not just counts):
- `payment_reversal_attempt`: one primary key on `payment_id`, one unique `attempt_token`, one foreign key to `payment_lifecycle(payment_id)`, and checks on fingerprint, original DE90 and status.
- `payment_reversal_outcome_evidence`: one primary key on `payment_id`, one unique `source_reference`, two foreign keys (payment ID and attempt token) to reversal attempt, and checks on source reference, outcome and MAC.
- Any difference is a **schema drift blocker**. Do not run a blanket bootstrap migration, reinitialize the volume or manually drop objects. Compare with the authoritative `docs/sql/09-payment-lifecycle-postgresql.sql`.

**2. Verify actual persisted operating path once constraints are accepted:**

Use the already validated protected credential store, keep fraud-service running, and choose an unused 12-character synthetic RRN.

```bash
bash scripts/local-atm.sh verify
bash scripts/local-atm.sh run SYN000000910 00
ss -ltnp '( sport = :19090 )'
```

Expected: SYSTEM credential accepted, `0210/00` synthetic authorization with matching durable PostgreSQL state; after the one-shot script returns there should be no LISTEN line for port 19090. If `SYN000000910` was used before, choose another unused RRN. **Neither this runbook nor the passing Testcontainers suite proves this local runtime command has executed.**

**3. Final evidence:** record operator command output, tested `git rev-parse HEAD`, relevant GitHub Actions workflow/job SHA and status, and any database drift. A successful `Local credential bootstrap checks` job on a commit is not equivalent to the payment Java CI job.
