# Software Engineer III submission — fixed assessment scope and productionization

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
| Retrieve fraud decisions | `FraudEvaluationController`: `POST /api/v1/evaluations/assess`, `GET /api/v1/evaluations/{evaluationId}`, `GET /api/v1/evaluations`, `GET /api/v1/evaluations/stats` | Role-authorized, customer-scoped retrieval on applicable endpoints, filtering and pagination. An authenticated end-to-end POST→GET on current `main` has **not yet been freshly run for this submission check**. |
| Runnable Dockerfile | [fraud-service/Dockerfile](../fraud-service/Dockerfile) multi-stage Maven build, non-root Java 25 runtime and healthcheck; [root Compose](../docker-compose.yml) provides dependencies | Dockerfile exists; a fresh independent clean checkout image build and core POST→GET smoke are **still outstanding**. Default Compose secrets/ports are dev-only. |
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

**Verification status:** These commands are the intended assessor route, **not a claim of a fresh clean-host execution**. To fully accept this submission, execute `scripts/submission-fraud-smoke.py` with an already provisioned RISK_MANAGER key. It creates a uniquely identified synthetic MCC-coded transaction, checks `POST /api/v1/evaluations/assess`, retrieves by ID and customer-filtered list, checks rule-result equality and asserts duplicate `409`, unauthenticated `401` and invalid MCC `400`. The smoke prints sanitized pass/fail outcomes and exits nonzero on failure; **it has not yet been observed running against a clean Docker environment**. Capture sanitized outputs and exact SHA. Do not place keys in source or issue comments. The root stack is multi-service: do not advertise the fraud-service Docker image as a standalone zero-dependency application.

### Already verified engineering evidence

- **Selected fraud brief now verified in Java CI:** [CI #799](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44283173101) at code SHA `f32e2b144017f6ef114f20dc48651ff35bfb73e9` executed `FraudServiceIntegrationTest` **18/18 PASS, 0 skipped**, including `categorizedAssessmentCanBeRetrievedByAuthorizedRoleFromPostgres` (MCC input → POST assessment → PostgreSQL → GET by ID/list → 401/403 negatives). A real bug (lazy `ruleResults` access after the read-only service transaction) was fixed using a repository fetch graph without enabling OSIV. [PR #21](https://github.com/smtandabuzo/fraud-rule-engine/pull/21) merged with squash SHA `69b22129da17a91ebc2756ff3da450eab832288c`. This proves the **in-process/test-server integration** on a disposable Testcontainers DB, **not** clean Compose startup.
- **Merged-main confirmation:** [CI #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767), source SHA `69b22129da17a91ebc2756ff3da450eab832288c`, Java Build/Test/Coverage **SUCCESS**: `FraudServiceIntegrationTest` **18 tests, 0 failures/errors/skips** and payment module **117 tests, 0 failures/errors/skips**. Terraform/frontend jobs **SKIPPED**, not security-approved. Latest subsequent main commit(s) here are documentation-only; this remains application-code evidence, not independently executed Docker/Compose runtime acceptance.
- **ATM extension still regression-tested:** same [CI #799](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44283173101) ran payment module **117/117 PASS**. No new live operator ATM execution claimed.
- Historical fraud-service [Spec 05 test cases](specs/05-transactional-outbox-test-cases.md) and [evidence ledger](specs/05-transactional-outbox-test-evidence.md) cover duplicate Kafka deliveries, PostgreSQL integration, outbox failure/recovery and limits of broker acknowledgement; verify exact CI SHA before extrapolation.
- [Local synthetic ATM assessment](release/2026-11-20-milestone-acceptance.md) remains CONDITIONAL GO for that narrow local lab only; full Spec 09 is not closed.
- Full frontend audit **FAILS** under [issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11). Draft [PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19) remains unmerged. **Do not suppress audit or claim repository-wide green checks**. The backend-only assessment can be demonstrated without deploying the affected frontend, subject to owner/security review.

## Production-grade design versus production readiness

| Priority | Hardening requirement | Definition of done / what evidence is needed |
| --- | --- | --- |
| **P0 — submission** | Core fraud engine Docker reproducibility | Clean checkout Compose build, health, authenticated **categorized POST→persist→GET**, invalid input and duplicate replay, with exact SHA and sanitized evidence. |
| **P0 — submission** | Core API documentation and usable fixture | README explains how to provision noncommitted test credentials, request/response shape, roles and failure expectations; include copy/paste-safe synthetic request using a placeholder secret. |
| **P0 — submission** | Test/quality transparency | Record actual executed unit/SQL/Kafka tests and any skips, links to CI, negative paths, and explicit current security gate disposition. |
| **P0 — security** | Safe demo boundary | Isolated operator host, synthetic inputs, restricted host ports; never use Compose default passwords or Hibernate `update` for shared/staging/production. |
| **P1 — production** | Secrets, transport, database change control | Managed secret rotation, least-privilege credentials, TLS/mTLS, private networks, approved Flyway/Liquibase or equivalent versioned migrations and `ddl-auto=validate`; migration rollback drill. |
| **P1 — production** | Kafka/outbox reliability | Clearly documented at-least-once event semantics, consumer deduplication, poison/DLQ handling, bounded retries/backoff, durable crash/restart and reconciliation integration evidence. |
| **P1 — production** | Operating readiness | Versioned immutable image, SBOM/dependency scanning, vulnerability response, SLOs, p95/p99 load/soak, metrics/traces, alerts, health, resource quotas, incident and rollback exercises. |
| **P2 — extension** | ATM/postilion/device-specific work | Separate follow-up scope; unresolved wire reversal remains `0430/91`, not confirmed compensation. No proprietary SDK or real device protocol claims. |

**Release disposition:** The current code exhibits important production-quality *engineering patterns*. It is **not a certified production deployment**. The decisive remaining work before assessment submission is verifying the selected fraud engine's clean Docker startup and authenticated categorized transaction→fraud result→retrieval flow, not implementing another ATM feature.
