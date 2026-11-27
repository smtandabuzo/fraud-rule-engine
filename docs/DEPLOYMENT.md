# Deployment and verification — synthetic ATM fraud-engine lab

**Status:** local operator-verified ATM V2 integration and GitHub isolated Compose smoke; **not an AWS/staging deployment**. This is an operational entry point for the synthetic ATM environment. Detailed procedures remain in the linked release guides. Earlier local checkpoint evidence is dated 17 November 2026; see the current acceptance summary for later verified results.

## Scope and ownership

This repository currently demonstrates a synthetic ATM `0200/0210` request and payment-lifecycle persistence through the authenticated ATM-specific fraud endpoint. The merchant-oriented fraud capability is being extracted to `smtandabuzo/fraud-rules-engine-merchants`; treat merchant UI/BFF/Keycloak acceptance as a **separate deployment workstream**, not a requirement for ATM V2 authorization. No live banking, card data, or hardware is involved.

**Two different execution modes must not be conflated:**

1. **Real local service integration:** headless ATM client → host JVM bound to `127.0.0.1:19090` → `127.0.0.1:8080` gateway → running fraud-service `POST /api/v2/atm/assessments` with SYSTEM API key → ATM-V1 rule decision → synthetic issuer/lifecycle persistence → `payment_demo` PostgreSQL `127.0.0.1:5434`. Calls the real ATM-specific three-rule policy.
2. **Isolated CI Compose fixture:** `docker-compose.payment-demo.yml` starts isolated PostgreSQL plus an opt-in one-shot smoke container. It uses explicitly injected synthetic verdicts, not live fraud-service assessment. Useful for deterministic persistence/replay/decline/unavailable checks, but **not proof of live cross-service fraud invocation**.

The live ATM-V1 policy evaluates `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST` directly; it does not call the general weighted `FraudRuleEngine.evaluate` / `FraudEvaluationService.evaluate` workflow or merchant/MCC rules.

## Prerequisites and safe startup

- Java 25, Maven, Python 3, Bash, `ss`, Docker/Podman-compatible Compose with the **same container context holding existing named volumes**.
- Obtain the correct existing registered payment-gateway SYSTEM API key and existing payment-demo PostgreSQL password. The protected credential store is `.local/atm-secrets.env` (mode 0600); see [credential bootstrap and adoption](release/2026-11-17-local-atm-credentials.md). Do not expose keys in a command transcript, GitHub issue or logs.
- Inspect `git status` and `git branch --show-current` before `git pull --ff-only`. Never erase or reset a persistent volume to repair authentication or schema drift. In particular, **do not run `docker compose down -v`**, delete `fraud-rule-engine_payment-demo-data` or reapply the already-installed reversal migration.
- From repository root, inspect running services and start only what is absent:

```bash
docker compose -f docker-compose.yml ps
docker compose -f docker-compose.payment-demo.yml ps
# For an owner-controlled local start; this starts required root dependencies:
docker compose -f docker-compose.yml up -d fraud-service api-gateway
# Only when .local/atm-secrets.env already exists and holds the correct existing DB password:
set -a
source .local/atm-secrets.env
set +a
docker compose -f docker-compose.payment-demo.yml up -d --wait payment-demo-db
unset API_KEY_PAYMENT_GATEWAY SYNTHETIC_PAYMENT_DB_PASSWORD
```

If the credential store does not exist, follow the [first-time local setup guide](release/2026-11-17-start-test-and-log-guide.md) instead of sourcing a missing file. Never generate a new SYSTEM key against an existing persisted key registration; seeder environment changes do not rotate existing hashes.

## Verify health, permissions and data preservation

```bash
docker compose -f docker-compose.yml ps fraud-service api-gateway
docker compose -f docker-compose.payment-demo.yml ps payment-demo-db
curl -fsS http://127.0.0.1:8080/actuator/health
bash scripts/local-atm.sh verify
ss -ltnp '( sport = :19090 )'
```

`verify` must report acceptance of the SYSTEM credential at the actual ATM V2 endpoint. The port should be free before one-shot runs. The payment JVM performs a read-only schema readiness check before accepting connections. The installed local database has four lifecycle/reversal tables and reviewed constraints, per [release-blocker evidence](release/2026-11-20-release-blockers.md).

**Smoke commands do not migrate or recreate the DB.** For schema inspection use only the read-only commands in the [payment smoke runbook](release/2026-11-20-local-smoke-runbook.md). Do not re-run the previously attempted non-destructive migration now that the tables exist.

## Build and real-service ATM demonstration

After pulling changes affecting Java source:

```bash
mvn -pl payment-integration-service -am install -DskipTests -B --no-transfer-progress
bash scripts/local-atm.sh verify
# Replace with a NEW unused 12-character synthetic RRN before executing:
bash scripts/local-atm.sh run <UNUSED_12_CHAR_RRN> 00
ss -ltnp '( sport = :19090 )'
```

Expected one-shot result: ISO `0210/00`, `persistedAuthorization=APPROVED`, `persistedIssuerCode=00`, and no remaining listener on TCP 19090. A printed `sourceFraudVerification=REQUIRES_SERVICE_TRACE` is intentional: separately inspect the fraud-service log for the **matching** `atmFraudAssessment=APPROVED correlationId=<UUID> policyVersion=ATM-V1` and validated `payment-gateway` client. A correct status alone does not establish source authenticity.

**Real blocked-country scenario:** `bash scripts/local-atm.sh verify-blocked` followed by `bash scripts/local-atm.sh run-blocked <UNUSED_RRN>`; this exercises actual ATM-V1 `COUNTRY_BLOCKLIST`, not an injected verdict. Expected ISO `0210/05`, persisted decline and matching fraud-service BLOCKED correlation. See the [live acceptance and log guide](release/2026-11-17-start-test-and-log-guide.md).

**Failure/recovery:** `run-unavailable` intentionally stops the root fraud-service temporarily and should only be used on an isolated operator-approved development environment with explicit opt-in. `run-conflict` tests same-identity different-amount fencing; `run-dispense-recovery` stages *simulated* dispense failure/recovery evidence. See [script](../scripts/local-atm.sh) and [release test catalogue](specs/09-payment-lifecycle-test-cases.md). Never re-use a persisted RRN expecting a fresh fraud decision; durable replay is intentional.

## Isolated containerized fixture

The independent [Compose workflow](../.github/workflows/payment-demo-smoke.yml) and `docker-compose.payment-demo.yml` validate PostgreSQL credentials, fixture approval, durable identity replay, blocked and unavailable states. CI run [#45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324) passed on payment code SHA `1a626587525467d82a02eb63f02eefaa65c3e11e`. This is **not** the live ATM V2 service integration. Container cleanup preserves its test database volume.

## Operating, troubleshooting and rollback

- **Service health:** root Compose `ps`, gateway health, isolated payment DB `ps`, SYSTEM `verify`, and owned ATM listener status. Do not infer service health from `docker ps` alone.
- **Correlation:** match the same opaque UUID across `.local/atm-runtime.*.log` and `docker compose -f docker-compose.yml logs --since=15m fraud-service | grep 'atmFraudAssessment='`. Do not paste unfiltered logs or credentials.
- **Credential failures:** HTTP 401 may mean an older persisted API-key hash; verify/adopt authorized existing key or use the audited rotation path. Do not delete authentication rows or DB volumes.
- **Database failures:** if schema readiness rejects the payment listener, inspect installed schema read-only; preserve data, compare committed SQL and apply only an explicitly approved migration procedure if genuine drift is found.
- **Rollback:** stop only the locally owned one-shot JVM (script automatically terminates it), preserve both Compose volumes and existing approved transaction records, revert to a previously reviewed application source revision/rebuilt artifact. Never roll back by deleting or editing payment records. For any future schema change require backward-compatibility and separate migration/rollback review. No cloud rollback procedure is claimed yet.
- **Dependency outage:** normal local approval requires a running fraud-service and reachable gateway. Do not turn `UNAVAILABLE` into approval or silently inject a fixture verdict in the live mode.

## Verification evidence and scope boundaries

| Boundary | Evidence | Interpretation |
| --- | --- | --- |
| Payment Java unit/integration | 117/117 operator Maven PASS (17 Nov) | Payment module, not entire full-stack security |
| Java CI | [#752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364) code `1a62658` | Verified application code at that revision |
| ATM fraud policy | [#753](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44134945816) and [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) | Real threshold rule boundary and fail-closed exception regression |
| ATM controller security | [#755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583) | **CI #755 SUCCESS** — controller auth/role/validation/correlation regression, Java job passed |
| Compose payment fixture | [#45](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324) | Isolated deterministic payment smoke, not live fraud |
| Real local ATM ↔ fraud | Operator `SYN000000909` 17 Nov with matching UUID | Actual authenticated ATM V2 flow and PostgreSQL outcome |
| Live country BLOCKED | Operator `SYN000000905` documented in README | Real fraud policy `BLOCKED` → `0210/05` |
| Broader platform | Merchant repository, Keycloak BFF/UI, Redis-backed fraud scoring, Kafka outbox, optional AWS | Independently verify; not claimed by ATM-only evidence |

**Release rule:** record the reviewed commit SHA, completed checks, reproducibility and evidence provenance before requesting explicit owner approval. Historical PR #6 release notes do not govern the current branch. Optional AWS staging and wider merchant capabilities are independent workstreams; do not infer deployment or acceptance from synthetic ATM evidence.

For detailed local run commands use [startup/test/log guide](release/2026-11-17-start-test-and-log-guide.md); for scoped assurance use [fraud readiness audit](release/2026-11-17-fraud-detection-readiness-audit.md) and [release blockers/evidence](release/2026-11-20-release-blockers.md).


## Operational evidence boundary (27 November 2026)

Use the [operational runbook](testing/operational-runbook.md) and [current engineering acceptance summary](testing/current-acceptance.md). The local payment listener uses process-local Micrometer instrumentation; the existing Prometheus target is fraud-service, not the host payment JVM. Independent signed authority recovery is verified in disposable fixtures, not configured by ordinary local startup. No retained volume reset or schema migration is required for documentation verification.
