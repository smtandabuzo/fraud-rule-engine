# Pause checkpoint — Fraud Rule Engine portfolio readiness

**Paused:** 17 November 2026. **Target milestone:** 20 November 2026 synthetic/portfolio demonstration.  
**Active branch:** `spec/09-payment-lifecycle-recovery`, PR #6 remains draft/open; do not merge without explicit owner approval.

## Intended project scope

Portfolio-grade fraud detection, configurable rules, event-driven processing, synthetic ISO 8583 ATM/payment workflows, recovery, deployment, security, observability and engineering evidence. **Real card processing, physical ATM dispense and real issuer settlement are not goals** and must not recur as release blockers.

## Verified technical achievements

- Local payment-integration-service Maven tests **117 passed, 0 failed, 0 errors, 0 skipped**, operator report finished `2026-11-17T15:43:44+02:00`; full selected reactor BUILD SUCCESS.
- GitHub Java CI **#752**, run `44094738364`, **Build, Test & Coverage SUCCESS**, code commit `1a626587525467d82a02eb63f02eefaa65c3e11e`.
- GitHub **Payment Demo Smoke (Compose) #45**, run `44094738324`, **SUCCESS** at same code SHA: isolated PostgreSQL startup, credentialed TCP access, Java smoke build, approved `0210/00`, durable replay, fraud-blocked `0210/05`, unavailable `0210/91`, container cleanup.
- Persistent operator PostgreSQL `payment_demo`: four tables verified `t|t|t|t`; reversal attempt/evidence each have seven NOT NULL columns; all **13 expected constraints** validated. A forward-only migration refused because tables already existed; **do not re-run migration or delete volume**.
- Operator live `bash scripts/local-atm.sh run SYN000000909 00`: SYSTEM key HTTP 200, loopback ISO authorization `response=00 persistedAuthorization=APPROVED persistedIssuerCode=00`, BUILD SUCCESS at `2026-11-17T15:51:18+02:00`; port `19090` released after one-shot.
- Payment and fraud-service logs matched UUID `c4749626-e183-4270-8f00-c8d819ef7498`; fraud-service logged ATM-V1 APPROVED, client `payment-gateway`, trace ID `3b93834a636985717e2527716b7bae39`.
- Focused JVM kill/restart of committed reversal intent, duplicate fencing and signed **synthetic** outcome reconciliation included in passing payment suite (TC-09-013).
- Spec 10 *narrow* HTTP failure-path synthetic-marker logging regression included in passing suite; **full cross-service Spec 10 remains open**.

Latest known **operator local checkout** `192532a7411ed7fa62249f3f75649433973b0e07` at smoke; untracked `.venv/`, `node_modules/`, root `package-lock.json`, `package.json` were reported. Leave local files untouched; classify before release. Following commits are release documentation changes; do not mislabel the current docs SHA as a new tested Java SHA.

## Audit findings and outstanding work

1. **Fraud Detection Readiness Audit (first task on resume):** reconcile existing nine documented fraud rules and configurable score thresholds; ATM V2 deliberately supports only `AMOUNT_THRESHOLD`, `TIME_OF_DAY`, `COUNTRY_BLOCKLIST`; verify genuine low-risk/high-value/country-blocked outcomes, evidence per rule and the maker/checker configuration-change workflow. Avoid treating all merchant rules as valid ATM input.
2. **Fraud service reliability:** reconcile current REST/Kafka/Redis integration tests with Spec 05 transactional outbox (atomicity, at-least-once delivery, retry/recovery, downstream-owned deduplication), Redis neutral-on-failure behavior, concurrency, bounded retries and operational failure semantics.
3. **Security:** finish scoped Spec 10 audit across fraud service, gateway, logs, secrets, Kafka/outbox, persistence, identity/roles. Do not mistake one HTTP-client negative test for broad compliance.
4. **Deployability:** consolidate one authoritative `docs/DEPLOYMENT.md` to explain local fraud + payment + PostgreSQL/Redis/Kafka/gateway startup, health, independent merchant repo, configuration, restart and rollback; defer optional cloud deployment to post-release. Confirm current repo ownership after merchant extraction.
5. **Observability:** document/verify metrics (fraud decisions, latency, per-rule timings, outbox backlog/retries, Redis failures) and an end-to-end sanitized correlation view. Dashboards/benchmarks can follow release.
6. **Testing:** retain passing 117 payment tests and latest successful Java/Compose CI; independently establish current fraud/merchant/frontend/Kafka/Redis acceptance and run targeted synthetic fraud-scenario matrix. Do not interpret skipped frontend/Terraform selective CI as passed.
7. **Portfolio evidence:** update outdated `docs/CURRENT-IMPLEMENTATION-STATUS.md` (15 Nov snapshot still says Specs 08/09 not implemented), `docs/release/2026-11-20-staging-gates.md` (historical stale statuses) and create assessor-friendly diagrams, ADRs, test/evidence register and 3 case studies: configurable fraud, transactional outbox, synthetic ATM/recovery.
8. **Release governance:** freeze unnecessary feature development for 20 Nov demonstration; explicit synthetic scope; consolidated runbook and limitations, reviewed source SHA, PR #6 human review/GO approval. No automatic merge.

## Recommended sequence on resume

**(A)** Inspect current fraud-service rules, test implementations, configuration and API paths; write requirement-to-evidence matrix with actual test names and gaps.  
**(B)** Implement only missing high-value fraud scenarios and run targeted Maven/CI.  
**(C)** Consolidate DEPLOYMENT/OPERATIONS and latest implementation status.  
**(D)** Produce security/reliability evidence matrix and portfolio showcase.  
**(E)** Capture final CI + release GO/NO-GO and request approval before merging PR.

**Resume prompt:** `Resume Fraud Rule Engine — Fraud Detection Readiness Audit`.

**Status:** Work intentionally paused. No development/deployment changes after this checkpoint.
