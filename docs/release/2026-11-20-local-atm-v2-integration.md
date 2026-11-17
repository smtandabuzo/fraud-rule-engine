# Spec 09 — opt-in ATM V2 fraud integration on localhost

**Status:** implementation committed, **CI and running end-to-end verification pending**. This is a synthetic local demonstration, not real banking, not a public ISO switch and not a replacement for merchant administration.

## Architecture boundary

- `fraud-service` now exposes an ATM-specific `POST /api/v2/atm/assessments` requiring `ROLE_SYSTEM` via the existing validated `X-API-Key` security filter.
- The endpoint runs only an initial channel-safe allowlist of `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST`. Merchant/MCC-based rules are deliberately excluded. Missing/disabled/failing controls -> `UNAVAILABLE`.
- `AuthenticatedAtmFraudHttpClient` calls ONLY the ATM V2 endpoint. HTTPS is mandatory off-loopback; local `http://127.0.0.1` / `localhost` is explicitly permitted for development. It enforces a bounded HTTP request deadline and rejects malformed, non-200 or unknown-version responses.
- `SyntheticAtmLocalServerMain` starts a process-bound server on `127.0.0.1:19090` by default; only synthetic terminal `ATM00001` can be resolved. It uses an explicit local fixture for account, customer, country and issuer funds, **not** fields supplied by the ATM ISO frame.
- Default mode is **fail-closed**: no terminal is trusted unless `SYNTHETIC_ATM_ENABLE_V2_FRAUD=true` and all required settings are supplied. Without live fraud, no approval is possible.
- This does **not** include actual cash dispense, reversal, approved staging deployment, live customer identities, real issuer, TLS termination or full Spec 06 fraud/Redis failure policy. The endpoint's synthetic terminal-context provenance is currently operator-managed, not protected by a separate provisioning service.

## One-time Docker Compose project separation (existing local database)

On 17 November the owner confirmed:
- `fraud-rule-engine-payment-demo-db-1` was UP/healthy and published `127.0.0.1:5434`.
- Its database volume is `fraud-rule-engine_payment-demo-data`.
- The same container was attached to `fraud-rule-engine_default`, the root fraud-service project's network.
- The root fraud-service container was exited and root gateway/Kafka/Redis were absent.
- Trying to start root Compose produced `network fraud-rule-engine_default has active endpoints (fraud-rule-engine-payment-demo-db-1)`.

**Fix in `docker-compose.payment-demo.yml`:** top-level `name: fraud-payment-demo` creates a dedicated network and container names; the `payment-demo-data` named volume explicitly uses `name: fraud-rule-engine_payment-demo-data`. The volume is **not external** so fresh CI runners can create it. This preserves the existing data volume on the operator machine, as long as the existing Docker context and volume are used. No payment schema data migration is required.

After pulling the updated branch, from the repo root:

```bash
test -n "$SYNTHETIC_PAYMENT_DB_PASSWORD" || { echo "Missing local DB password"; exit 1; }
docker volume inspect fraud-rule-engine_payment-demo-data --format '{{.Name}}'
docker compose -f docker-compose.payment-demo.yml config --quiet
# Controlled downtime for only the isolated payment DB container. DO NOT use down -v.
docker stop fraud-rule-engine-payment-demo-db-1
docker rm fraud-rule-engine-payment-demo-db-1
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
docker compose -f docker-compose.payment-demo.yml ps
docker network inspect fraud-payment-demo_default --format '{{range .Containers}}{{println .Name}}{{end}}'
```

The new payment container should be `fraud-payment-demo-payment-demo-db-1` and use the original `fraud-rule-engine_payment-demo-data` volume. Verify `docker inspect fraud-payment-demo-payment-demo-db-1 --format '{{range .Mounts}}{{println .Name .Destination}}{{end}}'`, then run the password-authenticated SQL check in the existing payment runbook. **Never run `docker volume rm`, `docker compose down -v`, `docker system prune --volumes` or delete the original volume.**

Start the **root fraud stack** independently once its required dependencies are present:

```bash
docker compose -f docker-compose.yml up -d fraud-service api-gateway
docker compose -f docker-compose.yml ps
curl -fsS http://127.0.0.1:8080/actuator/health
```

The root Compose automatically creates its Kafka/Redis/PostgreSQL dependencies; it may take time because Kafka and Schema Registry require healthy services. Root Compose has fixed `10.89.0.0/24` addresses; this is deliberately separate from the new demo network. **Root stack startup has not been executed here.** Do not assume a green gateway until the local operator verifies health.

**Important**: the user must explicitly check `git status` before pulling if there are uncommitted local changes, and use the existing Docker context; switching between Docker engines will hide volumes. If root `up` still fails, share redacted `docker compose ps -a` and `docker compose logs --tail=60 kafka kafka-init fraud-service api-gateway`, not credentials.

## Prerequisites

1. Start PostgreSQL and initialize `docs/sql/09-payment-lifecycle-postgresql.sql` through the isolated payment-demo Compose fixture. Run the **password-authenticated TCP** database check in `2026-11-20-local-smoke-runbook.md`.
2. Start the **actual fraud-service** with its own PostgreSQL/Redis/Kafka dependencies, using the repo's established local Compose instructions. Inspect its health, not merely the container status.
3. Provision a dedicated `SYSTEM` API key through the existing fraud-service API-key administration workflow. Do **not** reuse the merchant UI BFF's risk-management key, commit the key, or use example/local admin passwords outside development.
4. The current `fraud-service` container has no published host port, while the payment diagnostic process binds to localhost. For a first cross-process test use a **local IDE/host-launched fraud-service** bound to `127.0.0.1` on its configured port, or a temporary operator-controlled loopback-only port mapping. Do not expose it publicly. There is **no turnkey Compose live integration service yet**.

## SYSTEM credential provisioning — existing Compose stack

The root `docker-compose.yml` now passes `API_KEY_PAYMENT_GATEWAY` to the existing `fraud-service`, where `ApiKeyDataSeeder` creates the `payment-gateway` client with role `SYSTEM` **only if that client name does not already exist**.

With the owner's existing local Compose environment (no volume deletion or Keycloak changes), set a fresh, disposable, non-production `API_KEY_PAYMENT_GATEWAY` using a secure local `.env`/secret mechanism, then recreate **only fraud-service** after checking its dependencies are healthy:

```bash
docker compose -f docker-compose.yml up -d --no-deps --build fraud-service
docker compose -f docker-compose.yml ps fraud-service api-gateway
```

**Existing credential caveat:** If `payment-gateway` was already seeded with a different key, the seeder deliberately skips it; changing the environment variable will *not* rotate or overwrite the hash. Use the existing authorized key or follow the application's audited API-key rotation process. Do **not** delete the database, erase API-key rows manually or print the key in logs. A 401 for the new key may indicate a stale persisted key.

From the host, `http://127.0.0.1:8080/api/v2/atm/assessments` is ordinarily reached via the existing gateway (the fraud-service itself is *not* host-published); its own role/security enforcement still applies. Check `docker compose ps api-gateway` and `curl -fsS http://127.0.0.1:8080/actuator/health` first. **Do not start a second Compose engine, remove Keycloak volumes or change the existing merchant frontend.**

A local `SYSTEM` key should reach the V2 controller; an absent key must return 401, and a valid RISK_MANAGER key must return 403. Use sanitized status-only checks and never paste credentials into chat or a committed test file. The CI integration test verifies these cases with isolated disposable credentials.

## Start the local diagnostic payment server (host JVM)

From a separate terminal, with the proper non-default password matching your initialized payment database:

```bash
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
export SYNTHETIC_PAYMENT_JDBC_URL='jdbc:postgresql://127.0.0.1:5434/payment_demo'
export SYNTHETIC_PAYMENT_DB_USER='payment_demo'
# Set SYNTHETIC_PAYMENT_DB_PASSWORD via a secure local mechanism without displaying its value.
export SYNTHETIC_ATM_ENABLE_V2_FRAUD='true'
export SYNTHETIC_ATM_FRAUD_URL='http://127.0.0.1:8080/api/v2/atm/assessments'
# Set SYNTHETIC_ATM_FRAUD_SYSTEM_KEY from your provisioned SYSTEM key via a secure mechanism.
export SYNTHETIC_ATM_ACCOUNT_ID='fixture-account-1'
export SYNTHETIC_ATM_CUSTOMER_ID='fixture-customer-1'
export SYNTHETIC_ATM_COUNTRY='ZA'
export SYNTHETIC_ATM_CONTEXT_VERSION='ATM-V1'
export SYNTHETIC_ATM_LOCAL_PORT='19090'

mvn -pl payment-integration-service org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
  -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmLocalServerMain \
  -Dexec.classpathScope=runtime -B --no-transfer-progress
```

**Expected startup text (not execution evidence):** `syntheticPaymentMode=AUTHENTICATED_ATM_V2_LOCAL startup=LOOPBACK_ONLY port=19090 paymentReadiness=NOT_PRODUCTION`.

Use the existing `HeadlessAtmTcpClient` or a test harness to send a synthetic `0200` to port 19090. The one-shot `SyntheticAtmLocalDemoMain` runs its own fixture server and **cannot** verify this authenticated mode. A verified end-to-end test must confirm a POST was received by the actual fraud-service V2 controller and the payment database recorded the matching outcome.

Never treat a `0210/00` response as evidence of cash dispensing or funds settlement. Preserve original transaction correlation and avoid logging raw ISO, account or credential data.

## Verify the real separately running process (no injected verdict)

After starting the real fraud-service instance and the opt-in `SyntheticAtmLocalServerMain` as described above, run this verifier **from a second host terminal**, against the same isolated payment database. It does not start a new listener or inject a verdict:

```bash
export SYNTHETIC_ATM_LOCAL_PORT='19090'
export SYNTHETIC_ATM_LIVE_RRN='SYN000000901'
export SYNTHETIC_ATM_EXPECTED_CODE='00'
# SYNTHETIC_PAYMENT_JDBC_URL / DB_USER / DB_PASSWORD must already be set.
mvn -pl payment-integration-service org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
  -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmLiveSmokeMain \
  -Dexec.classpathScope=runtime -B --no-transfer-progress
```

Expected printed summary includes `mode=SEPARATE_ATM_RUNTIME`, `response=00`, `persistedAuthorization=APPROVED`, `persistedIssuerCode=00`, and `sourceFraudVerification=REQUIRES_SERVICE_TRACE`. The command exits unsuccessfully if wire outcome, DB outcome or issuer code disagrees; it never declares genuine fraud backend provenance just because the response matches.

**Mandatory independent proof:** Inspect fraud-service logs/metrics/traces for a matching V2 assessment from the SYSTEM principal (without exposing account/customer identifiers or API key) and confirm the actual ATM rule policy was invoked. Repeat with distinct RRNs for a rule-triggered BLOCKED `05` case and a stopped/unavailable fraud-service `91` case. Reuse the same RRN only to test durable replay. Do not invent outcomes by altering the already persisted identity.

**Known limitation:** The policy currently checks three ATM-safe rules, not the complete signed/fenced distributed fraud evaluation contract; this must not be represented as complete production authorisation or financial posting.

## Pre-staging gates still open

- CI success for new V2 server/client tests and code, with explicit tested commit SHA.
- Proven live HTTP endpoint with `SYSTEM` API key and authorization-negative test (401/403).
- Actual local socket `0200/0210` request to the **persistent** payment process, fresh PostgreSQL read, restart/replay, timeout/unavailable/blocked cases.
- Hardened time budget across the ATM policy and its parallel fraud/Redis operations, auditable provenance and real Keycloak merchant admin verification.
- Private network/staging deployment with HTTPS or mTLS, immutable image digest, operator-approved secrets and rollback. Current listener cannot be public and has no production health endpoint.
