# Software Engineer III submission — fixed assessment scope and productionization

> **25 November reconciliation:** [Current acceptance matrix](submission/2026-11-20/11-current-acceptance-matrix.md) supersedes dated security and verification status statements below. Historical results remain unchanged; owner signoff and final selected SHA are pending.


**Selected assessment:** Backend Project 2 — **Fraud Rule Engine Service**.  
**Target role:** Capitec Bank, Software Engineer: Back-End III, Cash Devices (Stellenbosch).  
**Submission requirement:** Production-grade engineering, a runnable Dockerfile and a README showing build, run and test.

**Non-negotiable scope rule (18 November 2026):** The submitted product must **process categorized transaction events, evaluate fraud rules, persist evaluations and expose retrieval APIs**. The ATM/ISO 8583 engineering extension is role-relevant evidence, **not a replacement for these acceptance criteria**. Do not prioritize further ATM features ahead of core submission reproducibility.

## Assessor's route through the code

| Brief requirement | Actual implemented entry point | Evidence/limitations |
| --- | --- | --- |
| Categorized transaction input | `TransactionAssessmentRequest` validates four-digit `merchantCategory` (MCC); `TransactionEventConsumer` ingests Avro `TransactionReceived` from Kafka; `Transaction.from(event)` | Category must be provided by trusted upstream. Verify invalid MCC and Kafka mapping in tests; do not invent category enrichment. |
| Apply multiple fraud rules | `FraudRuleEngine`, `engine/rules/`, `RuleConfigService` | Enabled rules are evaluated, results and bounded risk score lead to APPROVED/FLAGGED/BLOCKED; distinct from three-rule ATM-V1 direct policy. |
| Persist results | `FraudEvaluationService.evaluate` writes `FraudEvaluationEntity` and an outbox event **in the same database transaction** | PostgreSQL uniqueness/rollback and selected Kafka/outbox recovery tests exist. This is at-least-once delivery, **not** exactly-once cross-system effects. |
| Retrieve fraud decisions | `FraudEvaluationController`: `POST /api/v1/evaluations/assess`, `GET /api/v1/evaluations/{evaluationId}`, `GET /api/v1/evaluations`, `GET /api/v1/evaluations/stats` | Role-authorized, customer-scoped retrieval on applicable endpoints, filtering and pagination. **PASS — operator-observed** live API POST→persist→GET and filtered query on local Compose, 18 November 2026; separate PostgreSQL/Testcontainers Java integration CI #800. |
| Runnable Dockerfile | [fraud-service/Dockerfile](../fraud-service/Dockerfile) multi-stage Maven build, non-root Java 25 runtime and healthcheck; [root Compose](../docker-compose.yml) provides dependencies | **PASS — operator-observed** local Compose fraud-service image build, healthy fraud-service, healthy gateway and HTTP 200 health on 18 November 2026. Existing local environment/volumes used, so **clean-machine bootstrap remains unverified**; Compose secrets/ports are dev-only. |
| Build/run/test guidance | [top-level README](../README.md), [deployment instructions](DEPLOYMENT.md), Maven `verify` and CI | README has historically focused on the ATM extension; review the **brief-first introduction** and use commands below. |

### Role alignment — accurately bounded

The optional ATM module demonstrates Java integration, a **restricted synthetic ISO 8583** profile, `0200/0210` decisions, correlated `0420/0430` unresolved reversal responses, idempotency, PostgreSQL state and recovery tests. This is relevant to Capitec Cash Devices and Postilion-adjacent switching concepts.

**Do not claim:** integration through proprietary Postilion SDK, certified Postilion Realtime/PostCard/Office compatibility, implemented NCR NDC/Diebold 912 device protocols, real issuer posting, cash dispensing, or five years' direct Postilion SDK work. These are distinct from the demonstrated code and past legacy payment-message investigation experience.

## Build, run, test — assessor entry point

**Local-only prerequisites:** Java 25, Maven, Docker or compatible Compose; registry/network access, isolated machine and synthetic data. Inspect the Compose environment before running; default passwords, local Kafka configuration and `DDL_AUTO=update` are for development only.

```bash
# From the repository root
docker compose -f docker-compose.yml build fraud-service
docker compose -f docker-compose.yml up -d fraud-service api-gateway
docker compose -f docker-compose.yml ps fraud-service api-gateway
curl -fsS http://127.0.0.1:8080/actuator/health

# JUnit + Spring + PostgreSQL/Testcontainers tests (Docker daemon required):
mvn verify -B --no-transfer-progress

# After first-time risk-management key provisioning and service startup,
# supply the already-registered secret via API_KEY_RISK_MANAGEMENT:
python3 scripts/submission-fraud-smoke.py
```

**Verification status (18 November 2026):** The owner **executed** the local Compose fraud-service build/start and authenticated core API smoke successfully on an existing local environment. This is **not** a claim of fresh clean-host/empty-volume installation. To fully accept this submission, execute `scripts/submission-fraud-smoke.py` with an already provisioned RISK_MANAGER key. It creates a uniquely identified synthetic MCC-coded transaction, checks `POST /api/v1/evaluations/assess`, retrieves by ID and customer-filtered list, checks rule-result equality and asserts duplicate `409`, unauthenticated `401` and invalid MCC `400`. The smoke prints sanitized pass/fail outcomes and exits nonzero on failure; **it passed operator-observed on existing Docker infrastructure, not a clean-host installation**. Capture sanitized outputs and exact SHA. Do not place keys in source or issue comments. The root stack is multi-service: do not advertise the fraud-service Docker image as a standalone zero-dependency application.

### 18 November 2026 — operator-verified local Docker and live fraud assessment

**Evidence classification:** Owner-provided terminal output in the assessment conversation; **operator-observed, not CI execution**. Git `main` was pulled through `c9bacdc` in the same verification sequence; a subsequent documentation-only commit `82faf45` was also recorded. No full `git rev-parse HEAD` was pasted alongside the final smoke, so do not treat an exact local runtime SHA as independently captured.

| Gate | Recorded outcome |
| --- | --- |
| `docker compose -f docker-compose.yml build fraud-service` | **PASS** — `fraud-rule-engine-fraud-service Built` |
| Fraud-service and infrastructure | **PASS** — fraud-service, PostgreSQL, Redis, Kafka and schema registry healthy; Kafka initializer completed |
| API gateway | **PASS** — gateway healthy, `GET /actuator/health` HTTP 200 with `{"status":"UP","groups":["liveness","readiness"]}` |
| `python3 scripts/submission-fraud-smoke.py` | **PASS**, all seven expected checks; script reported `SUCCESS: core Fraud Rule Engine submission smoke passed; all data synthetic; no secret printed` |
| Assessed categorized transaction | **PASS** — MCC synthetic assessment HTTP **201** |
| Persistence and authorized retrieval | **PASS** — GET by evaluation ID HTTP **200**, filtered list HTTP **200**; script compares stored decision and rule results |
| Auth, idempotency and validation | **PASS** — missing-key GET **401**; duplicate transaction **409**; invalid MCC **400** |

**Boundaries:** Existing developer host and retained credentials/data volumes, not independently recreated from an empty machine. This smoke asserts the REST evaluation path, not a live Kafka delivery/recovery run, raw SQL inspection, production security signoff or ATM reversal completion. **Do not replay public terminal output containing API keys.** The initial gateway curl returned a connection reset during startup but recovered; subsequent healthy HTTP 200 and full smoke were observed. This resolves that startup-timing symptom without requiring a code fix.

### Already verified engineering evidence

- **Selected fraud brief now verified in Java CI:** [CI #799](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44283173101) at code SHA `f32e2b144017f6ef114f20dc48651ff35bfb73e9` executed `FraudServiceIntegrationTest` **18/18 PASS, 0 skipped**, including `categorizedAssessmentCanBeRetrievedByAuthorizedRoleFromPostgres` (MCC input → POST assessment → PostgreSQL → GET by ID/list → 401/403 negatives). A real bug (lazy `ruleResults` access after the read-only service transaction) was fixed using a repository fetch graph without enabling OSIV. [PR #21](https://github.com/smtandabuzo/fraud-rule-engine/pull/21) merged with squash SHA `69b22129da17a91ebc2756ff3da450eab832288c`. This proves the **in-process/test-server integration** on a disposable Testcontainers DB, **not** clean Compose startup.
- **Merged-main confirmation:** [CI #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767), source SHA `69b22129da17a91ebc2756ff3da450eab832288c`, Java Build/Test/Coverage **SUCCESS**: `FraudServiceIntegrationTest` **18 tests, 0 failures/errors/skips** and payment module **117 tests, 0 failures/errors/skips**. Terraform/frontend jobs **SKIPPED**, not security-approved. Latest subsequent main commit(s) here are documentation-only; this remains application-code evidence, not independently executed Docker/Compose runtime acceptance.
- **ATM extension still regression-tested:** same [CI #799](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44283173101) ran payment module **117/117 PASS**. No new live operator ATM execution claimed.
- Historical fraud-service [Spec 05 test cases](specs/05-transactional-outbox-test-cases.md) and [evidence ledger](specs/05-transactional-outbox-test-evidence.md) cover duplicate Kafka deliveries, PostgreSQL integration, outbox failure/recovery and limits of broker acknowledgement; verify exact CI SHA before extrapolation.
- [Local synthetic ATM assessment](release/2026-11-20-milestone-acceptance.md) remains CONDITIONAL GO for that narrow local lab only; full Spec 09 is not closed.
- Full frontend audit **FAILS** under [issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11). Draft [PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19) remains unmerged. **Do not suppress audit or claim repository-wide green checks**. The backend-only assessment can be demonstrated without deploying the affected frontend, subject to owner/security review.

## Assessor reproducibility — independent first-run bootstrap

**Goal:** Prove the selected Fraud Rule Engine brief from an **empty database on a new Docker project**, with newly generated credentials, not a copy of the owner's existing ATM demo volume. The [top-level README](../README.md#fresh-assessor-setup--no-existing-database-or-credentials-required) provides clone, bootstrap, Compose and smoke commands.

**Implementation:** `scripts/assessor-bootstrap.py` generates fresh local-only `.env` values with mode `0600`, refuses overwrites, and never prints keys. `ApiKeyDataSeeder` registers the RISK_MANAGER client with a hashed credential on first startup; `RuleConfigSeeder` seeds default fraud rules. `scripts/submission-fraud-smoke.py` validates MCC-coded POST, persisted GET by ID and filtered listing, duplicate 409, missing-key 401 and invalid MCC 400. The [fresh-bootstrap CI workflow](../.github/workflows/assessor-fresh-bootstrap.yml) uses a unique Compose project on an **ephemeral GitHub runner**, confirms no existing labelled volumes, builds from source, waits for gateway and fraud-service health, runs the same smoke and then removes only those new CI volumes.

**Fresh-runner evidence — verified on 18 November 2026:** [Assessor bootstrap run #2](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296944796) **SUCCESS** at branch SHA `82180775fde1fcdb240f26e2f2b88edf5ca53af3` and [run #3](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296969809) **SUCCESS** at head SHA `f70253c4385f2d57cfea6a65035631ac49852cca`. Both used disposable GitHub runners, generated new credentials, started real Compose services with an empty database, completed the synthetic authenticated fraud POST→persist→GET smoke and removed their own volumes. PR #23 merged as `91cd16f8dbe46d89540767c13ac3a53b4e0b4db2`. **[Initial run #1](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44295978864) FAILED**: build, private credential seeding and healthy container checks passed, but the first fraud POST returned HTTP **503** instead of 201. The root cause of this intermittent first-run failure has not been conclusively established; the two later successes should not hide it. The initial repo root Compose stack is for **isolated local development only**, not hardened deployment: it has static addresses, published ports, development Kafka certificates and defaults, and local `DDL_AUTO=update`; it must **not** run concurrently with the owner's existing Compose project on overlapping networks/ports. No automated volume reset or API-key rotation is performed on the owner's host. A developer with an already initialized project must reuse its registered secrets or use a separate isolated Docker context.

## Production-grade design versus production readiness

| Priority | Hardening requirement | Definition of done / what evidence is needed |
| --- | --- | --- |
| **P0 — submission** | Core fraud engine Docker reproducibility | **PASS** both existing local environment and **two independent fresh GitHub-hosted runs** (#2 and #3): new keys, empty PostgreSQL, image build, healthy services, 7-check authenticated fraud smoke and isolated cleanup. **Qualification:** initial fresh-run #1 gave a 503 on first POST; startup transient/root cause still requires follow-up reliability study; not production certification. |
| **P0 — submission** | Core API documentation and usable fixture | README explains how to provision noncommitted test credentials, request/response shape, roles and failure expectations; include copy/paste-safe synthetic request using a placeholder secret. |
| **P0 — submission** | Test/quality transparency | Record actual executed unit/SQL/Kafka tests and any skips, links to CI, negative paths, and explicit current security gate disposition. |
| **P0 — security** | Safe demo boundary | Isolated operator host, synthetic inputs, restricted host ports; never use Compose default passwords or Hibernate `update` for shared/staging/production. |
| **P1 — production** | Secrets, transport, database change control | Managed secret rotation, least-privilege credentials, TLS/mTLS, private networks, approved Flyway/Liquibase or equivalent versioned migrations and `ddl-auto=validate`; migration rollback drill. |
| **P1 — production** | Kafka/outbox reliability | Clearly documented at-least-once event semantics, consumer deduplication, poison/DLQ handling, bounded retries/backoff, durable crash/restart and reconciliation integration evidence. |
| **P1 — production** | Operating readiness | Versioned immutable image, SBOM/dependency scanning, vulnerability response, SLOs, p95/p99 load/soak, metrics/traces, alerts, health, resource quotas, incident and rollback exercises. |
| **P2 — extension** | ATM/postilion/device-specific work | Separate follow-up scope; unresolved wire reversal remains `0430/91`, not confirmed compensation. No proprietary SDK or real device protocol claims. |

**Release disposition:** The current code exhibits important production-quality *engineering patterns*. It is **not a certified production deployment**. The selected fraud engine's **existing-local-environment** Docker startup and authenticated categorized transaction→fraud result→retrieval flow have now passed operator acceptance. New-host onboarding **has now been verified on two disposable GitHub runners**, with one earlier first-attempt 503 recorded. Remaining preparation concerns include startup robustness, assessor-facing evidence clarity, open security findings and ATM fraud-detection extension limitations; do not imply production certification.
