# Spec 09 — local ATM credential bootstrap (synthetic only)

**Scope:** one local payment-to-fraud SYSTEM credential and the **existing** isolated payment-demo database password. Does not alter merchant Keycloak/BFF or other service identities. AWS deployment must use Secrets Manager or equivalent; this is not production secret distribution.

> **Current usage (reviewed 2 December 2026):** This is the **existing-installation credential adoption and troubleshooting guide**, linked from the main README. The incident and example RRNs below are historical (17 November 2026). For a **new, empty assessor checkout**, follow the [README Getting started](../../README.md#getting-started), including the [one-time fresh ATM credential setup](../../README.md#4-enable-the-separate-synthetic-atmpayment-history-environment) **before the initial fraud-service database seed**. Do not use the existing-key adoption steps below as a replacement for fresh setup.

## Why

`SYN000000902` and `SYN000000903` received `0210/91` after the host payment JVM submitted an authenticated ATM V2 request that returned HTTP `401`. Direct curl with a separately configured SYSTEM key returned HTTP `200`. Manually copying keys among terminals caused silent configuration drift. Importantly, `ApiKeyDataSeeder` only inserts a previously absent `payment-gateway` client: changing `API_KEY_PAYMENT_GATEWAY` **does not rotate** the key hash already registered in fraud PostgreSQL.

## First-time adoption on the existing developer environment

1. Use the current reviewed `main` branch (the old `spec/09-payment-lifecycle-recovery` branch is historical). Inspect `git status` before any source update; preserve local changes and existing credentials. **Stop the old persistent payment listener** so it cannot retain an old SYSTEM key in its JVM environment. Do not stop or erase PostgreSQL.
2. In a shell that has the **verified registered SYSTEM API key** as `SYNTHETIC_ATM_FRAUD_SYSTEM_KEY` and the *existing* payment database password as `SYNTHETIC_PAYMENT_DB_PASSWORD`, run:

   ```bash
   python3 scripts/local-secrets.py bootstrap
   ```

   If either variable is missing, the script prompts with hidden input. It makes a real authenticated `POST /api/v2/atm/assessments` to `127.0.0.1:8080` and **requires HTTP 200 before writing anything**. It does not accept the HTTP result as proof the subsequent ISO path works. The deliberately synthetic check body has no real customer/card information.
3. The script creates `.local/atm-secrets.env` (mode `0600`) under `.local/` (mode `0700`). Both are gitignored, and the script rejects symlinks and readable-by-others files.
4. Validate on any future shell, with no manual copy/paste:

   ```bash
   bash scripts/local-atm.sh verify
   ```

   This checks the key **stored on disk** against the live fraud endpoint, without printing the key.

5. Start the payment JVM from the same protected store:

   ```bash
   # If code changed, rebuild first (does not run unit tests):
   mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
   bash scripts/local-atm.sh start
   ```

   This refuses to start when the stored SYSTEM credential is not accepted, or when port 19090 is already occupied. It supplies the existing payment-demo DB password and synthetic fixture variables, and starts the JVM in the foreground.
6. In a second shell, run a **new** RRN only (e.g. `SYN000000904` if unused):

   ```bash
   bash scripts/local-atm.sh smoke SYN000000904 00
   ```

   The smoke verifier still checks ISO response and PostgreSQL. Use a different RRN for each new assessment; replay an existing RRN only for the replay acceptance scenario.

7. **One-command mode (recommended for ordinary new-RRN smoke):** with fraud-service, gateway and payment DB already running, and the old payment listener **stopped**, run from any terminal:

   ```bash
   bash scripts/local-atm.sh run SYN000000904 00
   ```

   The wrapper loads the same protected secret store, verifies a live authenticated fraud-service HTTP 200, refuses to replace any process already listening on port 19090, launches its **own** payment JVM, polls for loopback listener readiness, runs `SyntheticAtmLiveSmokeMain` with the selected RRN and expected ISO code, and terminates the JVM it started on exit or failure. The diagnostic payment JVM output is written to a restricted `.local/atm-runtime.*.log` file (0600), which is gitignored. This is a separate-process integration run, **not** a spawned test double or complete bank authorization. Startup requires previously compiled current Java classes; rebuild with `mvn -pl payment-integration-service -am install -DskipTests` after changes. Use unique RRN for each fresh test.

   The `start` + `smoke` commands remain available when deliberately testing **duplicate/restart replay**, because `run` stops its owned listener after one test.

8. After each new assessment, check payment JVM `atmFraudAssessment=REQUEST correlationId=...` and fraud-service logs `docker compose -f docker-compose.yml logs --since=10m fraud-service | grep 'atmFraudAssessment='`; exact UUID and policy decision should match. Do not copy raw environment variables, secrets or ISO frames to PR or chat.

## Existing secret store

- `bootstrap` deliberately **refuses to overwrite** a previously created store.
- To replace the SYSTEM credential with a **previously authorised and independently valid** key, use `python3 scripts/local-secrets.py adopt-system-key`; it validates HTTP 200 *before* replacing the stored key. No database mutation is performed.
- To start/recreate only an existing fraud-service container with a consistent Compose variable, use `bash scripts/local-atm.sh compose-up`. **Caution:** that command does not rotate the key hash already registered in fraud PostgreSQL, and fails verification if the old key is invalid.
- Do not regenerate keys on every startup. For an existing registered client with no recoverable valid key, an ADMIN must use the existing audited `POST /api/v1/admin/keys/payment-gateway/rotate` API. The returned plaintext secret is shown **once**; capture it to protected storage without logs and verify it. Administrative authorisation, rotation, rollout and downstream restarts are separately gated.

## Fresh environment only — generating a new key

`python3 scripts/local-secrets.py bootstrap --fresh-system-key` generates a cryptographically random key **only when you explicitly confirm an EMPTY fraud API-key database**. This does not modify a database. Start fraud-service once with the generated key loaded via `bash scripts/local-atm.sh compose-up` (the initial seed then records its hash), and verify the API before starting payment. **Never use fresh-key mode against an existing database.** The payment-demo password still must match the database actually initialized: the script adopts an existing password instead of silently changing it.

## Security and limitations

- `.local/atm-secrets.env` remains a development secret file and both Java and Compose still inherit credentials as environment variables. It is not a hardened vault; protect the developer host. Do not use `set -x`, dump `env`, run `docker compose config` into public logs or commit this file.
- Changing credentials does **not** rewrite `UNKNOWN` outcomes for already processed RRNs `SYN000000902` / `SYN000000903`. Fresh assessments need fresh RRNs.
- This workflow shares only the payment SYSTEM key *between its issuer (fraud-service registration) and its authorised client (payment JVM)*. It does not copy the same key to Kafka, Keycloak or other security principals.
- Test status: new scripts must pass shell/Python checks and the owner must run bootstrap + verify + start + new-RRN smoke; documentation and code commits alone are not runtime acceptance evidence.
