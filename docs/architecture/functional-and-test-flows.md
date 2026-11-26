# Functional flows and assessor test walkthroughs

This is a **diagram-first guide** to the implemented Fraud Rule Engine and its isolated synthetic ATM extension. Use the diagrams to understand component responsibilities, then follow the corresponding test steps and expected observations. Diagrams show design and test paths—not proof that a particular CI execution passed. For exact tested SHA and status, consult the [testing guide](../testing/README.md), [Spec 09 execution ledger](../specs/09-payment-lifecycle-test-evidence.md), and [current acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md).

**Legend:** rectangles are components/operations; cylinders are durable stores; decisions describe conditional outcomes; dashed arrows are asynchronous publication or error/uncertain paths. All ATM and compensation values here are **synthetic**. The independent compensation authority is a **test-only opt-in integration**, not a deployed issuer, cash dispenser or settlement service. Avoid running destructive tests against retained local data.

## 1. Core evaluation: REST decision, transactional outbox and React evidence

```mermaid
flowchart LR
    C["REST assessment client"] --> G["Spring Cloud Gateway"]
    G --> F["Spring Boot fraud-service / rules"]
    F --> T["PostgreSQL transaction"]
    T --> E[("fraud_evaluations")]
    T --> O[("outbox")]
    O -. "at-least-once publication" .-> K["Apache Kafka"]
    U["React Evaluations"] --> B["Express BFF + Keycloak session"]
    B --> G
    G --> E
```

**What this explains.** The decision and pending outbox record are persisted atomically; Kafka publication occurs later and may repeat, so downstream consumers own deduplication. React retrieves **the committed core evaluation**, not an in-memory client-side guess.

**How to test.** After following [README setup](../../README.md#getting-started), run `python3 scripts/submission-fraud-smoke.py` with the documented provisioned API credentials. Copy the printed `ASSESSOR_EVALUATION_ID`, sign in to **Evaluations**, and search that UUID. Verify matching decision and rule details. For outbox failure/recovery, consult the [Spec 05](../specs/05-transactional-outbox.md) automated tests; don't infer Kafka exactly-once delivery.

## 2. Synthetic ATM: framed ISO request to policy decision and live payment history

```mermaid
sequenceDiagram
    autonumber
    participant A as Synthetic ATM client
    participant P as Java loopback listener
    participant G as Spring Cloud Gateway
    participant F as ATM-V1 fraud rules
    participant D as Payment PostgreSQL
    participant B as Express BFF
    participant U as React ATM Transactions
    A->>P: Framed ISO 0200 (synthetic)
    P->>G: Authenticated ATM preflight
    G->>F: /api/v2/atm/assessments
    F-->>P: APPROVED / BLOCKED / UNAVAILABLE
    P->>D: Persist payment + correlated fraud evidence
    alt approved and simulated issuer approved
        P-->>A: ISO 0210 / 00
    else fraud blocked
        P-->>A: ISO 0210 / 05
    else unavailable/uncertain
        P-->>A: ISO 0210 / 91
    end
    U->>B: Filter payment by RRN
    B->>D: Authenticated, read-only payment history
    D-->>U: Payment lifecycle + fraud evidence
```

**How to test safely.** With the [live UI overlay](../../README.md#getting-started) running and a **new unused 12-character RRN** for each fresh transaction:

```bash
bash scripts/local-atm.sh verify
bash scripts/local-atm.sh verify-blocked
bash scripts/local-atm.sh run DEMO00000001 00
bash scripts/local-atm.sh run-blocked DEMO00000002
```

Use **different unused** RRNs if the examples exist already. In React, open **ATM Transactions (live)**, filter by each RRN and choose **View details**. Expect `0210/00` and `APPROVED` for approved policy, versus `0210/05` and `BLOCKED` fraud evidence for the configured country-blocked fixture. Verify matching RRN/payment UUID/correlation ID; **fraud verdict, ISO DE39 and persisted simulated issuer code are separate fields**. The browser view does not itself prove issuer settlement. [Full operator procedure](../submission/2026-11-20/09-operator-acceptance-2026-11-23-atm-history.md).

## 3. Maker–checker: rule changes and fresh transaction impact

```mermaid
sequenceDiagram
    autonumber
    participant M as Maker / Keycloak identity A
    participant UI as React + Express BFF
    participant S as Policy service
    participant C as Checker / Keycloak identity B
    participant P as ATM-V1 assessment
    M->>UI: Propose rule change
    UI->>S: Authenticated signed actor assertion
    S-->>UI: PENDING (effective rule unchanged)
    C->>UI: Approve with distinct identity
    UI->>S: Authorized independent approval
    S-->>UI: APPROVED + policy audit event
    P->>S: Read current effective policy
    S-->>P: Updated rule
    Note over P: Submit a fresh synthetic ISO transaction
    P-->>UI: New blocked/approved evidence
```

**How to test.** Use the [isolated real-services Playwright workflow](../../.github/workflows/playwright-real-integration.yml) and [Spec 12 acceptance instructions](../specs/12-maker-checker-iso-policy-acceptance.md). Verify two **different Keycloak subjects**, maker self-approval `403`, authorized checker approval, audit records, and the changed decision on a **fresh RRN**. Rejected or stale proposals must not change effective policy. Do **not** perform mutation tests on the retained assessor database.

## 4. Bounded synthetic reversal: authority receipt and atomic reconciliation

```mermaid
sequenceDiagram
    autonumber
    participant A as Synthetic ATM client
    participant P as Payment JVM
    participant D as Payment PostgreSQL
    participant X as Independent synthetic authority JVM
    participant AD as Authority PostgreSQL
    A->>P: Framed 0420 with DE90/RRN/STAN
    P->>D: Validate original route, record durable attempt ID
    P->>X: Authenticated submit (new attempt only) / inquire (replay)
    X->>AD: Commit immutable synthetic outcome
    AD-->>X: Committed record
    X-->>P: Signed Ed25519 receipt
    P->>P: Verify pinned key + command binding
    P->>D: BEGIN; lock payment; lock attempt
    P->>D: Persist digest + complete receipt; update both states; COMMIT
    alt durable CONFIRMED
        P-->>A: Correlated 0430 / 00
    else FAILED / unverifiable / unavailable
        P-->>A: Correlated 0430 / 91
    end
```

```mermaid
flowchart TD
    V["Verify Ed25519 receipt + command identity outside DB transaction"] --> B["BEGIN TRANSACTION"]
    subgraph TX["Single payment PostgreSQL transaction"]
        B --> L1["Lock original payment FOR UPDATE"]
        L1 --> L2["Lock reversal attempt FOR UPDATE"]
        L2 --> G{"Attempt token, original DE90, fingerprint and state valid?"}
        G -->|New terminal outcome| E1["Persist verified evidence digest"]
        E1 --> E2["Persist complete signed authority receipt"]
        E2 --> U1["Update payment lifecycle"]
        U1 --> U2["Update reversal attempt"]
        U2 --> C["COMMIT"]
        G -->|Exact terminal replay| EQ["Compare stored digest and full receipt"]
        EQ -->|Exact match, no new writes| C
        G -->|Conflict| R["ROLLBACK"]
        EQ -->|Different receipt| R
        E1 -. "SQL failure" .-> R
        E2 -. "SQL failure" .-> R
        U1 -. "SQL failure" .-> R
        U2 -. "SQL failure" .-> R
    end
    C --> O{"Terminal outcome"}
    O -->|CONFIRMED| OK["0430 / 00"]
    O -->|FAILED| NO["0430 / 91"]
    R --> NO
```

**How to test.** This is an **isolated automated fixture**, not the default `local-atm.sh run-dispense-recovery` path (which demonstrates durable failed dispense and reversal intent only). Run the Java/Testcontainers suite in an environment with Java 25, Maven and Docker:

```bash
mvn -pl payment-integration-service -am -Dtest=SyntheticAtmPaymentLoopbackListenerIntegrationTest,AuthorityProcessIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test -B --no-transfer-progress
```

Or inspect the [CI workflow](../../.github/workflows/ci.yml) and [Spec 09 evidence ledger](../specs/09-payment-lifecycle-test-evidence.md). For **CONFIRMED**, expect one authority effect, one local outcome evidence row and one complete signed receipt; wrong key/timeout/unavailable/NOT_FOUND must not invent approval. Fault-injection rollback must leave no partial terminal state. The synthetic `FAILED` authority outcome does **not** mean successful compensation.

## 5. Crash recovery: post-authority commit and lost ISO acknowledgement

```mermaid
sequenceDiagram
    autonumber
    participant A as Synthetic ATM client
    participant P1 as Original payment JVM
    participant D as Durable payment PostgreSQL
    participant X as Separate authority JVM/store
    participant P2 as Fresh payment JVM
    A->>P1: 0420 reversal advice
    P1->>X: Submit/inquire using persistent attempt UUID
    X-->>P1: Independently signed CONFIRMED receipt
    P1->>D: Verify receipt; COMMIT terminal state + evidence
    Note over P1: Fault-injection checkpoint before 0430 write
    Note over P1: FORCE-KILL JVM after commit
    A-xP1: 0430 never delivered
    A->>P2: Retry identical 0420
    P2->>D: Load original attempt + terminal state
    P2->>X: Read-only inquiry of same operation UUID
    X-->>P2: Same signed receipt
    P2-->>A: Correlated 0430 / 00
    A->>P2: Retry identical 0420 again
    P2-->>A: Correlated 0430 / 00
    Note over D,X: One authority effect and one local evidence pair
```

**How to test and what to inspect.** The combined JVM-death-before-`0430` case is in **[PR #124](https://github.com/smtandabuzo/fraud-rule-engine/pull/124)**, test `AuthorityProcessIntegrationTest.tc09013CombinedPostCommitPaymentJvmDeathBefore0430AndFreshIsoReplay`. The test requires **disposable payment PostgreSQL** and the independent authority fixture, and uses a default-no-op checkpoint on the listener. Inspect the parent-confirmed `CONFIRMED` and marker **before** the forced kill, the absence of a delivered original acknowledgement, two correlated `0430/00` replies (DE90/RRN/STAN), unchanged lifecycle version and attempt token, and authority/evidence counts of exactly one.

**Acceptance status:** REV-05/06/07 have passed in their separately tested boundaries in [CI evidence](../specs/09-payment-lifecycle-test-evidence.md); **this combined post-commit crash/replay test is pending its own CI**. Keep **TC-09-013 PARTIAL** until the exact PR #124 test passes and accepted evidence is recorded. No image or diagram on this page upgrades the test status.

## 6. Quick evidence map

| Flow | Entry point | Observable outcome | Test source / evidence |
| --- | --- | --- | --- |
| Core fraud evaluation | REST smoke + React Evaluations | Same evaluation UUID, persisted decision and rule outcomes | [README walkthrough](../../README.md#end-to-end-testing) |
| Live synthetic ATM | `local-atm.sh run` / `run-blocked` | ISO 0210; payment history and fraud evidence by RRN | [README walkthrough](../../README.md#end-to-end-testing) |
| Maker–checker | Isolated Playwright real-services | Different maker/checker IDs, authorized policy change, fresh RRN impact, audit | [Spec 12](../specs/12-maker-checker-iso-policy-acceptance.md) |
| Authority receipt and rollback | Payment module Testcontainers | Signed receipt, UNKNOWN fail-closed, single atomic terminal evidence | [Spec 09 catalogue](../specs/09-payment-lifecycle-test-cases.md) |
| JVM crash and replay | PR #121 / #122 / #124 | Durable state after forced kill; correlated replay and one effect | [Spec 09 evidence](../specs/09-payment-lifecycle-test-evidence.md) |

See the [existing technology-icon architecture](fraud-rule-engine-technology-architecture.svg), [core evaluation SVG](core-fraud-evaluation-flow.svg), and [ATM transaction SVG](synthetic-atm-transaction-flow.svg) for component-level visuals. These Mermaid flows complement rather than replace the technology-icon illustrations.
