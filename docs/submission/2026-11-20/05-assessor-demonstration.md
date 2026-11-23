# Assessor demonstration — non-destructive, reproducible path

> **Integration update (22 November 2026):** The ATM payment-history and fraud-evidence implementation is merged in `main` (`769c89a3`), with a documented approved/blocked/historical-unavailable operator trace from earlier revisions; see [traceability record](06-atm-fraud-evaluation-traceability-acceptance.md). Sections A3/A4 below retain their earlier historical acceptance wording for provenance; **do not** treat their “PR #33 only” or “no individual fraud verdict persisted” statements as the current architecture. The UI now displays persisted fraud outcomes and generic rule explanations; a fresh final-`main` operator replay remains pending. Follow the [updated presentation and demo guide](08-role-alignment-demo-and-architecture-defense.md) and root README walkthrough.\n\n**Objective:** show Project 2 core fraud engine first, then ATM fraud rule policy/governance extension, using synthetic data. **No actual cash, card or issuer operations.** Run on a **dedicated local development host / isolated Docker context**: root Compose has fixed ports and static network addresses, and cannot safely coexist with another same-project deployment on the same Docker host. A fresh checkout and empty volumes are required for fresh seeding.

**Operator acceptance update - 23 November 2026:** The selected Project 2 core-fraud exact-ID React lookup was operator verified in a browser screenshot (23 Nov, 11:29 SAST). The live ATM feed was also operator verified as connected with historical persisted rows (11:44), then two fresh synthetic ATM records with separate payment/fraud panels were captured at 12:47. The two actual RRNs, ISO terminal results, payment and fraud UUIDs and remaining independent checks are recorded in [09 - 23 Nov approved and blocked ATM history acceptance](09-operator-acceptance-2026-11-23-atm-history.md). This does **not** close the separate direct DB/service-log verification nor new signed-identity/maker-checker acceptance. The earlier historical text and instructions below are retained where useful.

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

## A2. Core categorized fraud — correlate a newly generated evaluation to React

**This completes the original Project 2 trace:** categorized REST transaction → configurable weighted fraud rules → persisted `fraud_evaluations` record → authenticated exact-ID lookup. This is **not** an ATM ISO payment.

After section A's successful, non-destructive core smoke, copy `ASSESSOR_EVALUATION_ID=<UUID>` and `ASSESSOR_TRANSACTION_ID=SUBMISSION-...` from its terminal output. They are safe synthetic identifiers, not API keys. Start the existing authenticated frontend using the same database and environment, then sign in using an authorized local account:

```bash
# Do not replace .env or reset the existing database.
docker compose -f docker-compose.yml up -d --build --wait frontend
# Browser: http://localhost:5173/#evaluations
```

Open **Evaluations → Refresh core results** to fetch current persisted results and dashboard totals, then paste **ASSESSOR_EVALUATION_ID** into **Find a core synthetic evaluation by ID** and choose **Find evaluation**. Compare the exact evaluation UUID, `SUBMISSION-...` transaction ID, fraud decision, risk score and rule outcomes with the script's persisted retrieval (the smoke already asserts assessment-to-GET equivalence). Record an authorized, sanitized screenshot with the terminal identifiers and UI result on the same checked-out SHA. The last 20 listed evaluations may roll over, which is why **exact-ID lookup** is the authoritative direct comparison. **Do not paste an ATM RRN into this input**; it expects a core evaluation UUID.

## A3. ATM payment history — the primary Cash Devices integration demonstration

**The ATM payment history already exists on current `main`.** It is distinct from section A2: synthetic ISO `0200/0210` ATM payments persist in `payment_demo.payment_lifecycle`, with a separately associated `payment_atm_fraud_evidence` record keyed by `payment_id`, not in `fraud_evaluations`. The authenticated BFF serves a read-only projection to **ATM transactions (live)**, which polls while open. **Start the ATM view before generating a new transaction.**

Follow the [non-destructive startup and forward-only migration instructions](../../../README.md#assessor-walkthrough--see-new-atm-transactions-in-the-live-ui), preserving existing `.local/atm-secrets.env` and retained PostgreSQL volumes. Sign in as an admin, risk-manager or auditor; editor access to payment history is intentionally restricted. The URL is `http://localhost:5173/#atm-transactions`.

**Approved demonstration:** `bash scripts/local-atm.sh verify`, then `bash scripts/local-atm.sh run <UNUSED_12_CHAR_RRN> 00`. Filter that exact RRN in React. Expand **View details**, inspect payment ID, terminal, RRN/STAN, amount, persisted authorization, issuer response, dispense/reversal state and timestamps. Under **Fraud evaluation**, inspect its distinct `ATM-V1` verdict, assessment correlation ID, actual rule outcomes and safe explanation. Confirm the corresponding payment/evidence join and the fraud-service correlation log.

**Fraud-blocked demonstration:** `bash scripts/local-atm.sh verify-blocked`, then `bash scripts/local-atm.sh run-blocked <DIFFERENT_UNUSED_12_CHAR_RRN>`. Confirm the synthetic `0210/05` result, fraud `BLOCKED`, actual triggered `COUNTRY_BLOCKLIST`, corresponding persisted payment authorization state and matching React explanation. The issuer response column may be null where no issuer was invoked; **a null persisted issuer code is not an ISO response code**. The fraud decision and issuer authorization are independently meaningful. Do not fabricate results for rules skipped by early blocking.

**Evidence expectations:** Record distinct core evaluation UUID and ATM RRN, actual checked-out SHA, the two commands, timestamps, sanitized terminal output, read-only DB observations and browser captures. If the runtime cannot be demonstrated, cite [existing operator evidence](06-atm-fraud-evaluation-traceability-acceptance.md) as historical, not a fresh pass. Never run `docker compose down -v` on retained data or expose credentials.

**Historical verification provenance:** the former A3/A4 experimental instructions are preserved in repository history and in the [19 November ATM acceptance record](06-atm-fraud-evaluation-traceability-acceptance.md). They predated the merged #31/#33/#34/#35 integration. The current instructions above supersede their stale “no payment history” and “PR #33 only” assertions. Reuse the existing SQL join and migration in the [root walkthrough](../../../README.md#assessor-walkthrough--see-new-atm-transactions-in-the-live-ui).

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
