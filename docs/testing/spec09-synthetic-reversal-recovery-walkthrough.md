# Spec 09 — Synthetic ATM reversal: architecture and reproducible recovery tests

> **Scope:** This is a controlled **synthetic** payment-life-cycle and compensation demonstration, not real ATM cash dispensing, issuer posting, settlement or Postilion integration. The compensation authority and payment PostgreSQL stores are independent **disposable test fixtures**. Do not run database reset/schema scripts against retained assessor data.

This guide explains **what executes**, **where the durable boundary lies**, **what the CI tests prove**, and **how to reproduce the cases**. See the [Spec 09 contract](../specs/09-synthetic-compensation-authority-contract.md), [test-case catalogue](../specs/09-payment-lifecycle-test-cases.md), [execution ledger](../specs/09-payment-lifecycle-test-evidence.md), and [assessor acceptance matrix](../submission/2026-11-20/11-current-acceptance-matrix.md).

## 1. System responsibilities and trust boundaries

```mermaid
flowchart LR
  ATM["Synthetic ATM client\nframed ISO 0200 / 0420"] <-->|"0210 / 0430"| P["Java payment listener\ntrusted terminal & DE90 checks"]
  P --> L["Payment PostgreSQL\noriginal routing, attempt, lifecycle,\nevidence digest and signed receipt"]
  P -->|"Bearer-authenticated POST submit\nGET inquire • loopback only"| A["Independent authority JVM"]
  A --> D["Authority PostgreSQL\none immutable synthetic outcome\nper operation/payment"]
  D --> A
  A -->|"Ed25519 signed committed receipt"| P
  K["Pinned public verification key"] -.-> P
  S["Separate signing identity"] -.-> A
```

The payment application receives no authority-store write credentials or private signing key; the fixture uses separate processes and database roles, not production OS-level key isolation. The **persisted reversal attempt UUID** is the authority operation identity; repeated requests must inquire using that same identifier, not submit a new compensation. A CONFIRMED result means one committed *synthetic fixture* effect, never a real transfer of funds.

## 2. Normal reversal and atomic confirmation

```mermaid
sequenceDiagram
    participant ATM as Synthetic ATM
    participant P as Payment JVM
    participant DB as Payment PostgreSQL
    participant A as Independent Authority
    participant AD as Authority PostgreSQL
    ATM->>P: 0420 advice with original DE90 / RRN / STAN
    P->>DB: Verify persisted original and durable attempt
    alt First registered attempt
       P->>A: Authenticated submit(stable attempt ID)
       A->>AD: Commit immutable synthetic outcome
       AD-->>A: Committed outcome
    else Existing attempt
       P->>A: Authenticated read-only inquiry(attempt ID)
    end
    A-->>P: Ed25519-signed receipt
    P->>P: Verify key, operation, command digest and signature
    P->>DB: Single transaction: evidence + signed receipt + statuses
    DB-->>P: Commit durable terminal state
    alt Confirmed
      P-->>ATM: Correlated 0430 / DE39=00
    else Failed or unresolved
      P-->>ATM: Correlated 0430 / DE39=91
    end
```

**Transaction detail:** The existing [Mermaid atomic-reconciliation diagram](../specs/09-synthetic-compensation-authority-contract.md#b1--atomic-payment-side-reconciliation-pr-119-acceptance-pending-ci) shows the ordered locks, verification, evidence writes, status updates, commit, and rollback. **No remote HTTP call occurs while the payment DB row locks are held.** Failed verification must never produce an approved `0430`.

## 3. Crash windows and what the tests distinguish

```mermaid
flowchart TD
  R["Durable attempt exists"] --> A["Authority commits signed synthetic outcome"]
  A --> W1{"Payment JVM dies before\nlocal reconciliation?"}
  W1 -->|"Yes • REV-05"| N["Fresh payment JVM uses read-only inquiry\nREV-06: one durable reconciliation"]
  W1 -->|"No"| C["Local evidence and CONFIRMED committed"]
  N --> C
  C --> W2{"0430 acknowledgement delivered?"}
  W2 -->|"No • REV-07"| E["Repeat same framed 0420\nreturn correlated 0430/00\nno new effect or DB version"]
  W2 -->|"Yes"| F["Terminal success"]
  E --> F
  C -.-> X["Final TC-09-013 crash gate:\nforce-kill payment JVM after COMMIT\nbut before 0430 write"]
  X --> E
```

Do not conflate (a) killing a payment JVM **before** local reconciliation, (b) dropping a client response while the payment JVM remains running, and (c) **force-killing** the response-owning JVM **after local commit and before the response write**. Separate tests establish (a) and (b). The focused PR #124 tests (c), verified by CI #1212 and merged. The crash marker is test-only, placed at a default-no-op hook immediately before `0430` serialization. It cannot be interpreted as a production kill switch.

### Window A — authority committed, payment still pending (REV-05/06)

```mermaid
sequenceDiagram
    participant T as JUnit parent
    participant P as Payment child JVM
    participant DB as Payment PostgreSQL
    participant A as Independent authority JVM
    participant AD as Authority PostgreSQL
    P->>DB: Persist reversal attempt and token
    P->>A: Authenticated submit
    A->>AD: Commit one synthetic effect
    A-->>P: Signed receipt
    P-->>T: AUTHORITY_COMMITTED_LOCAL_PENDING
    T->>DB: Assert PENDING and zero evidence rows
    T->>AD: Assert one authority record
    T->>P: Force terminate
    participant N as Fresh payment JVM
    N->>DB: Read persisted attempt token
    N->>A: Read-only inquiry
    A-->>N: Signed committed receipt
    N->>DB: Verify and atomically reconcile
    N-->>T: READ_ONLY_INQUIRY_RECONCILED
    T->>DB: Assert CONFIRMED and one evidence pair
```

The parent also launches another recovery JVM and checks the attempt remains unchanged. No second compensation is required.

### Window B — payment committed, ISO acknowledgement not written (TC-09-013)

```mermaid
sequenceDiagram
    participant T as JUnit parent and ATM client
    participant A as Independent authority JVM
    participant P as Payment listener JVM
    participant DB as Payment PostgreSQL
    participant AD as Authority PostgreSQL
    T->>DB: Seed routed failed-dispense payment and attempt
    T->>A: Submit and verify signed committed outcome
    T->>P: Framed 0420
    P->>A: Authenticated read-only inquiry
    A-->>P: Signed receipt
    P->>DB: Atomic terminal commit
    P-->>T: PAYMENT_COMMITTED_0430_NOT_SENT marker
    T->>DB: Assert CONFIRMED and one evidence pair
    T->>P: Force terminate before ISO write
    Note over T,P: EOF or reset, no 0430 received
    participant N as Fresh listener JVM
    loop Twice, identical advice
        T->>N: Framed 0420
        N->>DB: Read durable attempt and outcome
        N-->>T: Correlated 0430 / DE39=00
        T->>DB: Assert stable version, token and evidence counts
    end
    T->>AD: Check authority record count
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
flowchart TD
    A[Fresh isolated CI environment] --> B[Real synthetic ATM authorization]
    B --> C[Persist original fraud evaluation]
    C --> D[React original approval verification]
    D --> E[Capture original payment screenshot]
    E --> F[Simulate failed dispense]
    F --> G[Submit synthetic 0420]
    G --> H[Independent compensation authority]
    H --> I[Verify signed receipt]
    I --> J[Persist CONFIRMED reversal]
    J --> K[Verify correlated 0430/00 replay]
    J --> L[Existing payment history API]
    L --> M[Authenticated BFF]
    M --> N[React confirmed reversal verification]
    K --> O[Evidence artifact]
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
