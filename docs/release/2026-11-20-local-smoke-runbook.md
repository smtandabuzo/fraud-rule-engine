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

## 3. Build and execute the actual Java/payment path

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

## 4. Operational limitations and next acceptance gate

- The verdict is injected by `SYNTHETIC_DEMO_FRAUD_VERDICT`, **not** returned from a running authenticated Spec 06 ATM assessment endpoint.
- This is a one-command local demo, **not** a continuously running containerized payment service, an internet-facing listener or a safe production deployable.
- No real issuer, funds posting, clearing, dispense, reversal execution, external audit provenance or live-banking readiness.
- Database password/environment variables are development-only. Never commit credentials or real data. Use a secrets manager and dedicated least-privilege roles before staging.
- The existing merchant fraud administration UI continues to require a separate live Keycloak/Redis/gateway test and must not be silently repointed to ATM data.
- **Verification status:** code/Compose/runbook committed, **NOT YET RUN LOCALLY OR IN CI for these new source changes**. CI #666 was cancelled by subsequent changes, so its outcome cannot be counted as passing. Confirm Maven build + actual smoke output and record SHA before accepting REL-P0-06.

Next steps: (1) verify this exact harness builds, (2) execute local smoke via correct Podman context, (3) replace injected fraud verdict with authenticated ATM-specific adapter, (4) package a truly running deployable payment service and repeat tests on staging.
