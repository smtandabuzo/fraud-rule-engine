# Assessor briefing — engineering evidence for Software Engineer: Back-End III (Cash Devices)

**Project selected:** Project 2 — Fraud Rule Engine Service. **Candidate role:** Capitec Software Engineer: Back-End III (Cash Devices / ATM). **Assessment method:** one runnable, documented backend project. **Repository:** this project. **Purpose:** demonstrate independently reviewable senior backend and payments-engineering competency; **not** to claim Postilion SDK, NCR NDC/Diebold 912 device-driver experience, physical cash dispensing or banking switch certification.

## Executive positioning (read first)

This is **one coherent fraud-detection product** with two distinct, documented execution paths. The **required core product** accepts categorized transactions, applies configurable rules, persists evaluation results and exposes authenticated retrieval. The **role-aligned synthetic ATM extension** exercises trusted-context ATM-specific rules alongside ISO 8583 `0200/0210` transaction processing, payment-lifecycle and fraud-evidence persistence, and a browser investigation view. It adds observable proof of payment correctness and failure handling without introducing a fictional Postilion or ATM hardware dependency.

The assessor should judge the **quality of implementation, tested invariants, decisions and operational discipline**, not the breadth of unsupported production certification claims.

## Brief → evidence → Cash Devices relevance

| What the assessor needs to establish | Evidence to inspect | Why it matters in an ATM/backend role |
| --- | --- | --- |
| Core categorized input and fraud rules | `POST /api/v1/evaluations/assess`, `FraudRuleEngine`, configurable rules | Correct rule contracts, validation and predictable decisions |
| Durable core fraud result and retrieval | `fraud_evaluations`, authenticated detail/list APIs, outbox | Auditability, reliable transaction records and bounded reads |
| Packaging and engineering reproducibility | `fraud-service/Dockerfile`, root README, Compose, Maven/CI | Operational ownership and maintainable delivery |
| ATM domain integration without invented MCC data | `/api/v2/atm/assessments`, trusted server-side terminal context | Channel-aware domain boundaries and security |
| ISO lifecycle and deterministic outcomes | Local synthetic `0200/0210`, approved `00`, blocked `05`, unavailable `91` scenarios | Payments correctness, dependency uncertainty and troubleshooting |
| Retry/idempotency semantics | Replayed and conflicting payment identity tests; PostgreSQL lifecycle | Avoid duplicate or conflicting authorization effects |
| Observable rule outcomes | `payment_atm_fraud_evidence` linked to payment UUID, correlation UUID, rule results and React details | An investigator can see **what actually triggered**, not infer fraud from issuer code |
| Safe failure/security boundaries | Mandatory-rule fail closed; SYSTEM authentication; BFF authorization; historical evidence `UNAVAILABLE` | High-integrity transaction handling and trustworthy evidence |
| Senior engineering judgement | Spec 05–09 records, acceptance cases, limitations, operational logs and tests | Ability to defend trade-offs, distinguish proven from assumed properties |

**Key differentiation:** a decline is not merely a response code. The assessor can correlate a real synthetic withdrawal to its payment row, separate fraud verdict, evaluated controls, and the decision that stopped it; replay, dependency loss and missing historical evidence have distinct semantics.

## Assessor demonstration — two independently traceable workflows (about 15 minutes)

**0–3 min — core Fraud Rule Engine, the selected brief.** Run `python3 scripts/submission-fraud-smoke.py` after the existing non-destructive core bootstrap. Copy its `ASSESSOR_EVALUATION_ID` and `ASSESSOR_TRANSACTION_ID`. In React **Evaluations**, choose **Refresh core results** then **Find a core synthetic evaluation by ID**. Explain the categorized MCC input, weighted fraud scoring, persisted `fraud_evaluations` row, decision and actual rule breakdown. This proves the selected project's functionality; it is **not** an ISO ATM payment.

**3–5 min — ATM/payment architecture boundary.** Explain the separate synthetic ISO 8583 `0200/0210` integration, independently trusted terminal context, mandatory ATM-V1 controls, payment lifecycle store and its uniquely associated `payment_atm_fraud_evidence`. Open the existing **ATM transactions (live)** view (`/#atm-transactions`), not core Evaluations. Show the RRN/STAN/issuer/dispense/reversal columns and distinct fraud evaluation panel.

**5–9 min — approved payment and fraud-blocked payment history.** Generate a fresh approved withdrawal and a fresh blocked-country withdrawal using the existing `scripts/local-atm.sh` procedures, each with a unique unused 12-character RRN. Verify that the authenticated React payment-history feed lists the matching persisted payment and **actual associated** rule evidence. For the blocked case explain that `COUNTRY_BLOCKLIST` triggered and the synthetic ISO response is `0210/05`; never interpret a null persisted issuer code as `05`. This is the strongest evidence of your payments-engineering experience.

**9–12 min — resilience, correctness and governance.** Explain replay/idempotency, why unavailable fraud assessment produces `0210/91` fail-closed semantics, why an earlier payment without evidence must display `UNAVAILABLE`, and how independent rule-change approval and audit are enforced. Distinguish verified demonstrations from other outstanding live acceptance tests.

**12–15 min — senior architecture defence.** Compare both data models, explain why ATM ISO processing does **not** fabricate merchant/MCC evaluations, and discuss certification/device/issuer/operational hardening limitations. Finish by showing meaningful CI/test evidence and explicit release boundaries.

**Do not confuse the two:** core lookup key = `ASSESSOR_EVALUATION_ID` (UUID) → `fraud_evaluations`; ATM lookup key = synthetic **RRN** → `payment_lifecycle` + `payment_atm_fraud_evidence` joined by payment UUID. Neither UI should fabricate records from the other store. [Complete operator steps and evidence checklist](05-assessor-demonstration.md).

### Non-destructive operator checklist

Use the [existing walkthrough](../../../README.md#assessor-walkthrough--see-new-atm-transactions-in-the-live-ui) and [detailed commands](05-assessor-demonstration.md). Preserve registered credentials, DB volume and existing operator evidence. For an existing payment-demo database, apply the **forward-only** evidence migration before launching the current listener if not already applied; do not `down -v`. Never display secrets, raw account identifiers or card/ISO data. Record the checked-out SHA, unique RRN, test time, source code revision and sanitized output. A code or CI build is **not** proof the operator successfully saw a fresh transaction in the browser.

## Five architecture-defence questions

**1. Why are ATM rules separate from the generic fraud score engine?** The assessment's categorized/MCC path remains intact. ATM-V1 evaluates three mandatory terminal-context controls with **any-trigger-blocks**, not weighted merchant scoring. Inventing merchant fields would corrupt the domain model.

**2. Why do `00`, `05` and `91` matter?** They demonstrate independent issuer/authorization success, fraud-blocked synthetic response and uncertainty/fail-closed respectively. A stored null issuer code is **not** a persisted wire response and must not be presented as one.

**3. How do you prevent duplicate or contradictory payments?** Keyed lifecycle identity and idempotent replay preserve original committed outcomes; conflicting amounts must not silently reuse approval. Explain what the tests prove and that outbox delivery is not exactly-once downstream processing.

**4. How does an investigator know which rule caused a decline?** A payment UUID FK joins payment lifecycle to its separately persisted, uniquely correlated ATM assessment. The authenticated BFF allowlists fields; React shows actually evaluated controls and generic safe explanations. The UI explanation does **not** reconstruct the exact historical policy parameters, and records can be missing on older payments.

**5. What would you do before a real Cash Devices deployment?** Integrate and certify vendor/device protocols and issuer/ledger authority; strengthen DB read/write identities, TLS/secret rotation and policy revision pinning; prove reversal/dispense reconciliation and concurrency/restart resilience; finish real identity/authorization negative-path acceptance and operational load/SLO evidence. Do not assert that these have been implemented.

## Interview closing statement

> The value of this submission is not that it claims to replace Postilion or a physical ATM. It demonstrates that I can build and defend a working fraud engine, extend it into a realistic payments integration boundary, preserve transaction and evidence integrity, handle uncertain outcomes safely and make fraud decisions independently inspectable. Those are the engineering behaviors I would bring to the Cash Devices team while learning its proprietary protocols and SDKs.

## Evidence provenance and honest release status (22 November 2026)

- **Integrated main as reviewed:** `769c89a3ccdc7a973cbfb3e7e3dfbb867df3c78d` (PRs #31, #33, #34 and #35 merged). The actual checked-out HEAD must still be recorded at demonstration time.
- **Frontend:** [CI #45012257077](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45012257077) — **50 tests passed**, TypeScript/Vite build passed; audit **zero vulnerabilities** at the tested code commit `0f074290`. [Post-merge frontend CI #45013078955](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45013078955) passed on code merge `8c16d5b`.
- **Payment smoke:** [#45013048970](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45013048970) passed on merge `97ef6a3`: isolated PostgreSQL; approved, replay, blocked and unavailable synthetic ISO cases.
- **Operator proof recorded on earlier feature revisions:** [traceability acceptance](06-atm-fraud-evaluation-traceability-acceptance.md) records approved, blocked, historical-unavailable and scoped cross-payment integrity cases. This is **historical evidence**; it is not a fresh operator run of final `main`.
- **Open acceptance boundary:** fresh terminal → PostgreSQL → authenticated React walkthrough on the integrated `main`; full exact-final-head Java/frontend checks if required by assessor; [security limitations](04-security-and-known-limitations.md) remain valid. Selective CI jobs marked SKIPPED do not count as passed.
- **Scope:** controlled, local synthetic payment/ATM engineering demonstration; not production Postilion/NDC/912 integration, funds movement, dispense certification, bank-switch certification or a production deployment authorization.
