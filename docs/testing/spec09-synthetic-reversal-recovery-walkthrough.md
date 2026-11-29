# Spec 09 — Synthetic ATM reversal: architecture and reproducible recovery tests

> **Scope:** This is a controlled **synthetic** payment-life-cycle and compensation demonstration, not real ATM cash dispensing, issuer posting, settlement or Postilion integration. The compensation authority and payment PostgreSQL stores are independent **disposable test fixtures**. Do not run database reset/schema scripts against retained assessor data.

This guide explains **what executes**, **where the durable boundary lies**, **what the CI tests prove**, and **how to reproduce the cases**. See the [Spec 09 contract](../specs/09-synthetic-compensation-authority-contract.md), [test-case catalogue](../specs/09-payment-lifecycle-test-cases.md), [execution ledger](../specs/09-payment-lifecycle-test-evidence.md), and [assessor acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md).

## 1. System responsibilities and trust boundaries

### Technology and trust-boundary overview

![Technology-aware synthetic payment reversal and independent authority architecture](../architecture/spec09-reversal-technology-map.svg)

The illustration uses embedded vector technology symbols for Java, Spring Boot, PostgreSQL and React; the six Mermaid diagrams below remain authoritative for detailed ISO and crash/replay ordering. All authority and persistence boundaries shown are **synthetic disposable fixtures**.


```mermaid
%%{init: {"theme":"base","themeVariables":{"fontFamily":"Arial, sans-serif","primaryColor":"#eaf2ff","primaryTextColor":"#172554","primaryBorderColor":"#2563eb","lineColor":"#64748b","actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#fff7e9","noteTextColor":"#78350f","noteBorderColor":"#b45309","activationBkgColor":"#dbeafe","activationBorderColor":"#2563eb"}}}%%
flowchart LR
  %% Independent synthetic compensation boundary; no real funds.
  classDef actor fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef service fill:#eefbf5,stroke:#15803d,color:#14532d,stroke-width:1.5px
  classDef store fill:#fff7e9,stroke:#b45309,color:#78350f,stroke-width:1.5px
  classDef key fill:#f5f3ff,stroke:#7c3aed,color:#4c1d95,stroke-dasharray:4 3

  ATM["Synthetic ATM client<br/>ISO 0200 / 0420"]:::actor
  subgraph PAYMENT["PAYMENT TRUST BOUNDARY · disposable JVM"]
    direction TB
    P["Java ISO listener<br/>terminal checks + original DE90"]:::service
    L[("Payment PostgreSQL<br/>attempt · lifecycle · signed evidence")]:::store
    K["Pinned Ed25519 verification key<br/>public only"]:::key
    P -->|"Durable state"| L
    K -.->|"Verify receipt"| P
  end
  subgraph AUTH["INDEPENDENT AUTHORITY · separate JVM / DB role"]
    direction TB
    A["Authenticated authority endpoint<br/>submit once / inquire by attempt ID"]:::service
    D[("Authority PostgreSQL<br/>one immutable synthetic outcome")]:::store
    S["Separate signing identity<br/>private key excluded from payment JVM"]:::key
    A -->|"Commit outcome"| D
    D -->|"Read committed result"| A
    S -.->|"Sign receipt"| A
  end
  ATM <-->|"0420 ↔ 0430 / 0200 ↔ 0210"| P
  P -->|"Bearer authenticated · loopback submit/inquire"| A
  A -->|"Ed25519 signed committed receipt"| P
```

The payment application receives no authority-store write credentials or private signing key; the fixture uses separate processes and database roles, not production OS-level key isolation. The **persisted reversal attempt UUID** is the authority operation identity; repeated requests must inquire using that same identifier, not submit a new compensation. A CONFIRMED result means one committed *synthetic fixture* effect, never a real transfer of funds.

## 2. Normal reversal and atomic confirmation

```mermaid
%%{init: {"theme":"base","themeVariables":{"fontFamily":"Arial, sans-serif","primaryColor":"#eaf2ff","primaryTextColor":"#172554","primaryBorderColor":"#2563eb","lineColor":"#64748b","actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#fff7e9","noteTextColor":"#78350f","noteBorderColor":"#b45309","activationBkgColor":"#dbeafe","activationBorderColor":"#2563eb"}}}%%
sequenceDiagram
    autonumber
    actor ATM as Synthetic ATM
    box rgb(235,245,255) Payment boundary
        participant P as Payment JVM
        participant DB as Payment PostgreSQL
    end
    box rgb(241,250,243) Independent authority
        participant A as Authority JVM
        participant AD as Authority PostgreSQL
    end
    ATM->>P: Correlated ISO 0420 (DE90 / RRN / STAN)
    P->>DB: Validate original and durable attempt
    DB-->>P: Stable attempt ID and original identity
    alt First registered attempt
        P->>A: Authenticated submit(attempt ID)
        A->>AD: Commit one immutable synthetic outcome
        AD-->>A: Committed outcome
    else Existing attempt / retry
        P->>A: Read-only inquiry(same attempt ID)
    end
    A-->>P: Ed25519 signed committed receipt
    Note over P: Verify key, signature, operation and digest<br/>before acquiring payment reconciliation locks
    P->>DB: Atomic write: receipt + digest + lifecycle statuses
    DB-->>P: Durable commit
    alt Verified CONFIRMED
        P-->>ATM: Correlated ISO 0430 / DE39=00
    else FAILED / unresolved / invalid evidence
        P-->>ATM: Correlated ISO 0430 / DE39=91
    end
```

**Transaction detail:** The existing [Mermaid atomic-reconciliation diagram](../specs/09-synthetic-compensation-authority-contract.md#b1--atomic-payment-side-reconciliation-pr-119-acceptance-pending-ci) shows the ordered locks, verification, evidence writes, status updates, commit, and rollback. **No remote HTTP call occurs while the payment DB row locks are held.** Failed verification must never produce an approved `0430`.

## 3. Crash windows and what the tests distinguish

**Implemented and verified — PASS (bounded synthetic scope).** REV-05–07 and TC-09-013 demonstrate deliberately induced interruptions and successful recovery. PENDING below is a temporary reversal state at the interruption checkpoint, not an outstanding implementation gap.

```mermaid
%%{init: {"theme":"base","themeVariables":{"fontFamily":"Arial, sans-serif","primaryColor":"#eaf2ff","primaryTextColor":"#172554","primaryBorderColor":"#2563eb","lineColor":"#64748b","actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#fff7e9","noteTextColor":"#78350f","noteBorderColor":"#b45309","activationBkgColor":"#dbeafe","activationBorderColor":"#2563eb"}}}%%
flowchart TB
  classDef state fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef safe fill:#edf9ef,stroke:#15803d,color:#14532d,stroke-width:2px
  classDef hazard fill:#fff3e6,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  subgraph A["A · Pre-reconciliation recovery — REV-05/06 PASS"]
    direction LR
    A1["Authority commits<br/>signed outcome"]:::state --> A2["Test: terminate payment JVM<br/>temporary PENDING checkpoint"]:::hazard --> A3["Fresh JVM inquiry<br/>atomic reconciliation"]:::state --> A4["CONFIRMED<br/>one receipt + evidence pair"]:::safe
  end
  subgraph B["B · Lost acknowledgement recovery — REV-07 PASS"]
    direction LR
    B1["Local commit<br/>CONFIRMED"]:::state --> B2["Test: drop acknowledgement<br/>payment JVM remains running"]:::hazard --> B3["Replay identical 0420"]:::state --> B4["Correlated 0430/00<br/>no duplicate effect"]:::safe
  end
  subgraph C["C · Combined crash and replay — TC-09-013 PASS"]
    direction LR
    C1["Recovered local commit<br/>CONFIRMED"]:::state --> C2["Test: force-kill JVM<br/>after commit, before 0430"]:::hazard --> C3["Fresh JVM<br/>replay identical 0420"]:::state --> C4["Correlated 0430/00<br/>stable version and evidence"]:::safe
  end
  A ~~~ B
  B ~~~ C
```

Do not conflate (a) killing a payment JVM **before** local reconciliation, (b) dropping a client response while the payment JVM remains running, and (c) **force-killing** the response-owning JVM **after local commit and before the response write**. Separate tests establish (a) and (b). The focused PR #124 tests (c), verified by CI #1212 and merged. The crash marker is test-only, placed at a default-no-op hook immediately before `0430` serialization. It cannot be interpreted as a production kill switch.

### Window A — Recovery after authority commit and before local reconciliation (REV-05/06)

```mermaid
%%{init: {"theme":"base","themeVariables":{"fontFamily":"Arial, sans-serif","primaryColor":"#eaf2ff","primaryTextColor":"#172554","primaryBorderColor":"#2563eb","lineColor":"#64748b","actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#fff7e9","noteTextColor":"#78350f","noteBorderColor":"#b45309","activationBkgColor":"#dbeafe","activationBorderColor":"#2563eb"}}}%%
sequenceDiagram
    autonumber
    actor T as JUnit parent
    box rgb(235,245,255) Payment process
        participant P as Payment child JVM
        participant DB as Payment PostgreSQL
    end
    box rgb(241,250,243) Separate authority
        participant A as Authority JVM
        participant AD as Authority PostgreSQL
    end
    P->>DB: Persist stable reversal attempt
    P->>A: Authenticated submit (same operation ID)
    A->>AD: Commit one synthetic authority effect
    A-->>P: Signed receipt
    P-->>T: AUTHORITY_COMMITTED_LOCAL_PENDING
    T->>DB: Assert temporary reversal PENDING / zero local evidence at checkpoint
    T->>AD: Assert exactly one authority record
    Note over T,P: REV-05: terminate child before local reconcile
    T-xP: Force terminate child JVM
    participant N as Fresh payment JVM
    N->>DB: Load persisted attempt token
    N->>A: REV-06: read-only inquiry
    A-->>N: Same signed committed receipt
    N->>DB: Verify and atomically reconcile
    N-->>T: READ_ONLY_INQUIRY_RECONCILED
    T->>DB: Assert recovered CONFIRMED / one evidence pair
    Note over T,N: Additional recovery JVM must not change state
```

The parent also launches another recovery JVM and checks the attempt remains unchanged. No second compensation is required.

### Window B — payment committed, ISO acknowledgement not written (TC-09-013)

```mermaid
%%{init: {"theme":"base","themeVariables":{"fontFamily":"Arial, sans-serif","primaryColor":"#eaf2ff","primaryTextColor":"#172554","primaryBorderColor":"#2563eb","lineColor":"#64748b","actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#fff7e9","noteTextColor":"#78350f","noteBorderColor":"#b45309","activationBkgColor":"#dbeafe","activationBorderColor":"#2563eb"}}}%%
sequenceDiagram
    autonumber
    actor T as JUnit parent / ATM client
    box rgb(241,250,243) Separate authority
        participant A as Authority JVM
        participant AD as Authority PostgreSQL
    end
    box rgb(235,245,255) Payment process
        participant P as Original payment listener JVM
        participant DB as Payment PostgreSQL
    end
    T->>DB: Seed original failed-dispense payment and attempt
    T->>A: Submit / verify signed committed outcome
    T->>P: Framed ISO 0420
    P->>A: Read-only inquiry by durable attempt ID
    A-->>P: Signed committed receipt
    P->>DB: Atomic terminal reconciliation COMMIT
    P-->>T: PAYMENT_COMMITTED_0430_NOT_SENT (test marker)
    T->>DB: Assert CONFIRMED / one evidence pair
    Note over T,P: TC-09-013: force-kill after commit before response
    T-xP: Kill listener JVM
    Note over T,P: Client observes EOF/reset, no 0430
    participant N as Fresh listener JVM
    loop Twice: identical advice, no new effect
        T->>N: Same framed ISO 0420
        N->>DB: Read stable confirmed result
        N-->>T: Correlated ISO 0430 / DE39=00
        T->>DB: Assert version, token and evidence stable
    end
    T->>AD: Assert one authority effect
```

The last diagram arrow represents the parent's direct fixture database assertion, not a production API call. DE90, DE37 and DE11 must match the original advice. The parent checks authority count after each replay.

## 4. Acceptance cases and executable evidence

| Case | Executable entry | What to inspect |
| --- | --- | --- |
| REV-04 / B1 | `SyntheticAtmPaymentLoopbackListenerIntegrationTest` | Signed CONFIRMED/FAILED, corrupt/wrong-key or unavailable receipts, UNKNOWN and `0430/91`, local rollback, evidence uniqueness |
| REV-05–06 | `AuthorityProcessIntegrationTest.b2PaymentJvmDiesAfterAuthorityCommitThenFreshJvmInquiresWithoutResubmit` | Authority row=1, local evidence=0 before kill; new JVM inquiry, preserved token, one evidence pair |
| REV-07 | `SyntheticAtmPaymentLoopbackListenerIntegrationTest.rev07Lost0430AcknowledgementReplaysCorrelatedTerminalOutcomeWithoutResubmission` | Connection dropped after COMMIT; repeated `0420` yields correlated `0430/00`; stable lifecycle version |
| TC-09-013 combined crash gate | `AuthorityProcessIntegrationTest.tc09013CombinedPostCommitPaymentJvmDeathBefore0430AndFreshIsoReplay` (**PR #124; PASS**) | Marker after confirmed commit, force-killed child, no `0430` delivered; fresh listener JVM accepts two identical `0420` and returns `0430/00` with DE90/37/11; DB row count and version unchanged |

**Executed evidence to date:** [PR #121, CI #45793692320](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45793692320) passed 136/136 payment tests for REV-05/06; [PR #122, CI #45796593992](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45796593992) passed 137/137 payment tests for REV-07. [PR #124, CI #1212](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069) passed 138/138 payment tests and 7/7 authority process tests at `6553b56798afa489668941d0ba64edda793cd242`. [Surefire evidence](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45808692069/artifacts/15111018304). Increment B2 and TC-09-013 are CLOSED/PASS for bounded synthetic scope. The formal ledger, not this prose, is the authoritative acceptance status.

## 5. Reproduce using disposable Docker and Maven

From the **repository root**, with the repository Java/Maven toolchain and running Docker/Testcontainers available:

```bash
# Run the focused Spec 09 process-crash and replay integration tests.
# -am builds required Maven reactor dependencies; other modules are not counted as
# executing the named test. Docker launches disposable PostgreSQL containers.
mvn -B --no-transfer-progress -pl payment-integration-service -am \
  -Dtest=AuthorityProcessIntegrationTest,SyntheticAtmPaymentLoopbackListenerIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

For the complete quality gate, run the project's CI workflow rather than assuming a focused test is equivalent to full Maven verification:

```bash
mvn verify -B --no-transfer-progress
```

On GitHub, open the PR's **Build, Test & Coverage** job and inspect the Surefire summary lines for the named classes, the payment module total, coverage checks, and the tested commit SHA. Conditional or skipped jobs do not establish an executed test.

### Expected diagnostic checkpoints

The test-only child writes `PAYMENT_COMMITTED_0430_NOT_SENT` **after** checking that the payment attempt has terminal status CONFIRMED and **before** emitting the `0430`. The parent must forcibly terminate that payment JVM, verify the client received no acknowledgement, then start a separate new payment JVM. That process must return two correlated framed `0430/00` responses for the same `0420`. Assert payment lifecycle version and stable reversal token, plus **one** authority operation/effect and **one** payment evidence digest and complete signed receipt. A missing marker, JVM that exits normally, wrong ISO field, duplicate effect, version change or unverifiable receipt is a failure.

**Do not run the crash probe directly against the existing local assessor database.** The automated JUnit tests create their own disposable PostgreSQL containers. The normal local ATM demo remains unchanged and does not enable this B2 authority path by default.

### Assessor quick path: run each crash window separately

Use Java 25, Maven and running Docker. No BrowserStack account, Keycloak session, existing Compose stack or retained assessor database is needed for these JUnit fixtures. From the repository root:

```bash
java -version
mvn -version
docker info
mvn -pl payment-integration-service -am \
  '-Dtest=AuthorityProcessIntegrationTest#b2PaymentJvmDiesAfterAuthorityCommitThenFreshJvmInquiresWithoutResubmit' \
  -Dsurefire.failIfNoSpecifiedTests=false test
mvn -pl payment-integration-service -am \
  '-Dtest=AuthorityProcessIntegrationTest#tc09013CombinedPostCommitPaymentJvmDeathBefore0430AndFreshIsoReplay' \
  -Dsurefire.failIfNoSpecifiedTests=false test
mvn -pl payment-integration-service -am \
  -Dtest=AuthorityProcessIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected results: 1/1, 1/1 and 7/7 respectively, zero failures/errors/skips. These are expected on rerun, not a claim of a new execution. Inspect `payment-integration-service/target/surefire-reports/TEST-com.fraudengine.payment.authority.AuthorityProcessIntegrationTest.xml` after each command (later runs overwrite reports). The test parent checks the markers, actual child termination, database counts and ISO fields; successful runs need not print every assertion. [Executable source](../../payment-integration-service/src/test/java/com/fraudengine/payment/authority/AuthorityProcessIntegrationTest.java).

| Checkpoint | Authority records | Local evidence digest / receipt | Attempt |
| --- | ---: | --- | --- |
| Window A before kill | 1 | 0 / 0 | PENDING |
| Window A after fresh inquiry | 1 | 1 / 1 | CONFIRMED |
| Window B before kill | 1 | 1 / 1 | CONFIRMED |
| Window B after each replay | 1 | 1 / 1 | CONFIRMED, same terminal version |

Counts are per tested payment/operation, not totals across the shared fixture. The two crash scenarios use distinct RRNs (SYN000000001 and SYN000000002) to avoid deterministic payment identity collisions. See the [execution ledger](../specs/09-payment-lifecycle-test-evidence.md) for the reproduced failure and correction.

## 6. What closure does *not* mean

The verified PASS in the combined test supports **TC-09-013 only within its bounded synthetic recovery contract**. TC-09-014 (payment operations, telemetry/outbox/load) remains open/deferred. No claim is made about real issuer compensation, cash dispense, production key rotation, real ATM device protocols, payment-switch certification or production database migrations.


## 7. Confirmed reversal and React verification

Run from the repository root with Java 25, Maven and Docker:

```sh
mvn -pl payment-integration-service -am -B --no-transfer-progress \
  '-Dtest=SyntheticAtmPaymentLoopbackListenerIntegrationTest#b1IndependentAuthorityJvmReconcilesOneEffectAndConcurrentReadOnlyInquiries' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

The disposable fixture establishes a routed original payment, independent authority and signed receipt, then exercises correlated 0420/0430 and concurrent inquiries. Expect one passing test, 0430/00 assertions, CONFIRMED reversal, one authority effect and one local evidence pair. For lost acknowledgement and forced process death use section 5. [CI #1231](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45837806276) passed all 15 listener and seven authority tests.

The ordinary local `run-dispense-recovery` command stages failed dispense and pending intent only. It does not produce a confirmed reversal. Testcontainers databases are disposable and not the database read by the running React application.

### UI verification procedure — hosted isolated acceptance verified

The [history API](../../payment-integration-service/src/main/java/com/fraudengine/payment/lifecycle/SyntheticAtmPaymentHistoryApi.java) projects lifecycle reversal status; [React](../../frontend/src/App.tsx) renders it in the table and selected details. To verify a real confirmed reversal, an isolated environment must run the authority, payment listener and authenticated history API/BFF/React against the same payment database. The hosted [Real Playwright E2E run #45975479332](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332) verified the shared-database demonstration on 27 November 2026.

To reproduce in a new isolated hosted workflow:

1. Record the fresh synthetic RRN and original authorization; execute the signed authority reversal and retain correlated 0430/00 evidence.
2. Open the authenticated ATM Transactions view at localhost:5173/#atm-transactions with a permitted identity. Filter by the same RRN and select View details.
3. Compare the table and details against the persisted payment: authorization APPROVED, original issuer code 00, dispense FAILED, reversal CONFIRMED. Original fraud evidence must remain associated with the same payment; do not interpret issuer code as the reversal response.
4. Replay identical advice and verify unchanged lifecycle version and evidence counts in the backend; refresh the UI and confirm the same payment remains CONFIRMED.
5. Capture redacted screenshots of the row and details, actual checkout SHA, correlated ISO result and backend assertions.

The UI does not expose the signed receipt or reversal response code separately. Those require backend evidence. Fixture-only browser tests and history API tests do not by themselves establish this live path; the separate real-service REV-UI test does. **Status: backend and isolated hosted UI PASS at the recorded revision.** Do not insert or update database rows manually to manufacture evidence.

### Confirmed reversal demonstration flow

The following diagram describes the verified isolated-hosted workflow. It is not a production payment integration.

```mermaid
%%{init: {"theme":"base","themeVariables":{"fontFamily":"Arial, sans-serif","primaryColor":"#eaf2ff","primaryTextColor":"#172554","primaryBorderColor":"#2563eb","lineColor":"#64748b","actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#fff7e9","noteTextColor":"#78350f","noteBorderColor":"#b45309","activationBkgColor":"#dbeafe","activationBorderColor":"#2563eb"}}}%%
flowchart LR
  %% Hosted CI, not retained local developer DB.
  classDef action fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef verified fill:#ecfdf3,stroke:#15803d,color:#14532d,stroke-width:1.5px
  classDef evidence fill:#fff7e9,stroke:#b45309,color:#78350f,stroke-width:1.5px
  subgraph SETUP["ISOLATED HOSTED CI · disposable data"]
    direction TB
    A["Fresh services + Keycloak"]:::action --> B["Original synthetic ISO authorization"]:::action
    B --> C["Persist original fraud result"]:::verified
    C --> D["Authenticated React: original approval"]:::verified
  end
  subgraph REV["SYNTHETIC DISPENSE FAILURE + AUTHORITY"]
    direction TB
    D --> F["Stage failed dispense"]:::action
    F --> G["Send framed ISO 0420"]:::action
    G --> H["Independent authority commits one effect"]:::verified
    H --> I["Verify Ed25519 receipt"]:::verified
    I --> J["Durable CONFIRMED reversal"]:::verified
    J --> K["Replay: correlated 0430/00<br/>no duplicate effect"]:::verified
  end
  subgraph UI["AUTHENTICATED READ PATH"]
    direction TB
    J --> L["Payment-history API"]:::action
    L --> M["Authenticated BFF"]:::action
    M --> N["React: FAILED dispense + CONFIRMED reversal"]:::verified
  end
  D -.-> O[("Bounded CI evidence<br/>original + reversal screenshots<br/>and backend assertions")]:::evidence
  K --> O
  N --> O
```

| Acceptance reference | Expected evidence | Status |
| --- | --- | --- |
| REV-UI-01 | Original approved payment screenshot | PASS — run #45975479332 |
| REV-UI-02 | Correlated 0430/00 | PASS — run #45975479332 |
| REV-UI-03 | React row showing CONFIRMED | PASS — run #45975479332 |
| REV-UI-04 | Details showing FAILED dispense and CONFIRMED reversal | PASS — run #45975479332 |
| REV-UI-05 | Original fraud evaluation remains associated | PASS — run #45975479332 |
| REV-UI-06 | Stable replay version and evidence counts | PASS — run #45975479332 |
| REV-UI-07 | One independent authority effect | PASS — run #45975479332 |
| REV-UI-08 | Authentic screenshot and backend artifact inspection | PASS — artifact #15187446931 inspected (three PNGs and backend.txt) |

### Hosted reproducible demonstration

Run the Real Playwright E2E (Keycloak + ATM + maker-checker) workflow using workflow_dispatch on the reviewed branch, or its pull-request trigger. It requires a fresh GitHub-hosted runner and refuses retained Compose state. The original approved RRN is generated by the existing workflow; the new opt-in test uses that same payment database and an independent disposable authority. It stages failed dispense, sends framed reversal advice, verifies lost acknowledgement replay and prints a bounded evidence line. React then authenticates through Keycloak and reads the same payment via the existing history API/BFF. The workflow uploads only selected synthetic payment row/details screenshots and the bounded backend result with checkout SHA. No OIDC screenshots, traces, cookies or credentials are collected. Download the confirmed-reversal-evidence artifact from the successful workflow run. Execution and artifact inspection passed in run #45975479332; no local retained database execution is supported.

### Recorded REV-UI acceptance — 27 November 2026

- [Real-service CI run #45975479332](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332) — SUCCESS. Target PR head: `a6d2da241b2a0545bcc2b5bd5f5efc486d8036c7`. The artifact's `checkout` value `1f6ff2a04b0ec7145b12199ced8b08d4b078a730` is the tested pull-request merge checkout; it is **not** the PR head.
- Backend line: `REV-UI PASS`, correlated `0430/00`, stable replay lifecycle version, authority effect count **1** and evidence-pair count **1**. Real Chromium REV-UI Playwright test **1/1 PASS** using Keycloak, the actual BFF/history API and shared payment database, without mock route interception.
- [Authentic evidence artifact #15187446931](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45975479332/artifacts/15187446931), ZIP SHA-256 `005c9b4fa08e2ee934f36f0c9d99f7480f65e2dbc15faf26a15c616b4be4eafb`: verified entries `backend.txt`, `original-approved.png`, `confirmed-row.png`, `confirmed-details.png`. All three screenshots inspected. Original and confirmed details show the same payment and original fraud evidence; subsequent status is **dispense FAILED / reversal CONFIRMED**, original authorization **APPROVED / issuer 00**, unchanged original correlation ID and three non-triggered rule outcomes.
- **Boundary:** Synthetic, hosted disposable payment/authority fixtures. Screenshots confirm the UI's projected lifecycle status; receipt verification, authority-effect uniqueness and ISO `0430` correlation are backend assertions, not visible UI elements. The screenshots are cropped DOM-element captures, not an assertion about the entire page or independent production execution. No release approval or closure of TC-09-014 follows.
