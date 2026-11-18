# Assessor demonstration — non-destructive, reproducible path

**Objective:** show Project 2 core fraud engine first, then ATM fraud rule policy/governance extension, using synthetic data. **No actual cash, card or issuer operations.** Run on a **dedicated local development host / isolated Docker context**: root Compose has fixed ports and static network addresses, and cannot safely coexist with another same-project deployment on the same Docker host. A fresh checkout and empty volumes are required for fresh seeding.

## A. Fresh developer setup: core requirements

Prerequisites: Git, Docker Compose v2, Python 3, container registries and sufficient Docker resources. Start at the repository root.

```bash
git clone https://github.com/smtandabuzo/fraud-rule-engine.git
cd fraud-rule-engine
# After approval, check out the exact accepted submission SHA/tag.
test ! -e .env
python3 scripts/assessor-bootstrap.py
docker compose -f docker-compose.yml config --quiet
docker compose -f docker-compose.yml up -d --build --wait fraud-service api-gateway
curl -fsS http://127.0.0.1:8080/actuator/health
set -a; . ./.env; set +a
python3 scripts/submission-fraud-smoke.py
```

Expected **script assertions**, not invented console evidence: gateway `200`, categorized assessment `201`, persisted item and filtered list `200`, missing API key `401`, duplicate transaction `409`, invalid MCC `400`. [Two actual previous fresh CI successes](02-test-execution-summary.md). **Do not use this bootstrap against an already persisted developer database**: changing the `.env` key does not rotate an already seeded hash. Do not run `docker compose down -v` against existing operator volumes.

## A2. Prove that a generated core fraud evaluation appears in the UI

After the smoke script in section A completes, record its **synthetic** `ASSESSOR_EVALUATION_ID` and `ASSESSOR_TRANSACTION_ID` lines (no API keys printed). Start `frontend` on the **same Compose project/database**, authenticate via the local Keycloak realm, open **Evaluations**, and click **Refresh results**. The latest persisted records should appear. Paste `ASSESSOR_EVALUATION_ID` in **Find a synthetic evaluation by ID** and click **Find evaluation**. Compare the rendered transaction ID, decision, risk score and per-rule breakdown against `GET /api/v1/evaluations/{id}` from the core smoke (already checked for persistence parity). Record screenshot with the matching synthetic identifiers.

**Important:** This is **core categorized fraud**, not a simulated ATM ISO payment. ATM `local-atm.sh` transactions live in a separate `payment_lifecycle` database and **do not** populate the UI's `fraud_evaluations` audit. The ATM UI currently manages mandatory fraud rules and approvals; it has no payment-ledger query yet. This separation must be disclosed to the assessor.

## B. ATM policy and maker/checker UI (read-only)

On the same isolated fresh host after setting up the frontend’s required server-side auth values, start:

```bash
docker compose -f docker-compose.yml up -d --build --wait fraud-service frontend
docker compose -f docker-compose.yml ps frontend keycloak fraud-service api-gateway postgres redis
curl -fsS http://127.0.0.1:5173/healthz
curl -fsS http://127.0.0.1:8080/actuator/health
```

Open `http://localhost:5173` and authenticate against the imported local Keycloak `fraud-local` realm. With the **demo-only** `local-admin` session, view **ATM fraud controls — effective policy**: current database state for `AMOUNT_THRESHOLD`, `TIME_OF_DAY` and `COUNTRY_BLOCKLIST`, enabled flags, last updated timestamps. The ATM-V1 policy blocks on any triggered rule and fails unavailable if a required configuration is missing/disabled. Navigate to **Rule approvals**: default **ATM controls** scope, separate **General fraud rules** scope. Uncheck **Enabled** only to see fail-closed warning, then restore it **without clicking Submit proposal**.

In a separate incognito browser, demo-only `local-editor` signs in. Expected editor display: no effective ATM configuration values, no proposal/approval controls and no system audit menu. Browser screenshots from 18 Nov already demonstrate this on the precursor branch; see [evidence register](03-atm-ui-maker-checker-evidence.md). **The permission check must also be enforced by BFF; hiding UI controls alone is not security proof.**

## C. Actual maker/checker and ATM ISO (optional controlled acceptance)

The original 12 Nov two-browser general fraud maker/checker proof is already documented; do not repeat by default. The **new** signed actor verification and the approval→fresh ATM `0200` behavior are **separate tests** and should be conducted **only** in an entirely disposable synthetic policy database, with two independently authenticated sessions and a verified signature-bound actor, as [ATM-UI acceptance guide](../../ATM-UI-MAKER-CHECKER-ACCEPTANCE.md) describes. No mutation of the operator’s retained `R599000` demonstration policy.

## D. Evidence capture / assessor reporting

Record `git rev-parse HEAD`, CI URLs, test timestamps, sanitized HTTP status and relevant non-sensitive rule parameters. Never capture Keycloak authorization code/state, session cookies, `X-API-Key`, HMAC secret/signature, real account identifiers or card/ISO payloads in public screenshots. Reference the [test ledger](02-test-execution-summary.md) and [security limits](04-security-and-known-limitations.md). Do not call skipped CI jobs passes, and do not claim an unverified production-ready ATM platform.
