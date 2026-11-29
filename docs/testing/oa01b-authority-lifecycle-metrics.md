# OA-01B — Authority and lifecycle instrumentation

**OA-01B CLOSED/PASS — bounded synthetic process-local instrumentation (27 November 2026).** [PR #129](https://github.com/smtandabuzo/fraud-rule-engine/pull/129) merged at `4081ba164c7d1a796e6987f8eb92c707415f030d`; tested head `66e7e1b9767ac2f9634b36b66955c5dcb09d6ab3`, [CI #1231](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45837806276/job/139971318072): 143/143 payment tests, 15/15 listener tests, 7/7 independent authority tests, 2/2 metrics tests, 1/1 authority client test. The new authorization/replay fault-injection test asserts actual registry exceptions, ISO 00, unchanged durable outcome/version, one fraud and one issuer invocation. Authority-path telemetry failure remains helper-level coverage. No payment exporter, durable counters or TC-09-014 closure.

 Process-local diagnostic counters, not a durable ledger. Authority operations classify receipt parsing separately from signature verification. Reconciliation outcomes are observations and may repeat; invalid evidence can overlap unresolved. Committed transitions count only successful mutation paths, not initial creation or duplicate reads. Authorization replay is the state at repository lookup, not necessarily the eventual response. Reversal replay is a read-only exact evidence or UNKNOWN return. Registration is not a lifecycle transition. Counters may undercount on crash after commit. No schema or protocol changes; authority remains opt-in. Autocommit repository paths assume the existing JDBC autocommit contract. No Prometheus scrape or TC-09-014 closure.

Existing TCP tests cover fresh authorization/replay, one authority submission, repeated and concurrent inquiries, lost acknowledgement, one committed terminal transition and unchanged evidence counts. Negative-path, rollback, privacy and authorization/replay telemetry-failure checks passed in CI #1230–1231.

## Instrumentation architecture

```mermaid
flowchart TD
  ISO[ISO listener] --> AUTH[Authorization]
  ISO --> REC[Reconciliation]
  AUTH --> DB[Lifecycle repository]
  REC --> CLIENT[Authority client]
  REC --> REV[Reversal repository]
  CLIENT --> A[Independent authority]
  DB --> PG[(Payment PostgreSQL)]
  REV --> PG
  A --> APG[(Authority PostgreSQL)]
  ISO -. ISO metrics .-> M[Micrometer]
  CLIENT -. Operations and duration .-> M
  REC -. Observations .-> M
  DB -. Committed transitions and replay .-> M
  REV -. Committed transitions and replay .-> M
  classDef normal fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef success fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px
  classDef caution fill:#fff7ed,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  classDef failure fill:#fef2f2,stroke:#b91c1c,color:#7f1d1d,stroke-width:1.5px
  classDef context fill:#f1f5f9,stroke:#64748b,color:#334155,stroke-width:1.5px
  class ISO,AUTH,REC,CLIENT,A normal
  class DB,REV,PG,APG,M context
```

## Submission and replay

```mermaid
%%{init: {"theme":"base","themeVariables":{"actorBkg":"#eaf2ff","actorBorder":"#2563eb","actorTextColor":"#172554","actorLineColor":"#64748b","signalColor":"#334155","signalTextColor":"#172554","noteBkgColor":"#ecfdf5","noteBorderColor":"#059669","noteTextColor":"#064e3b"},"sequence":{"mirrorActors":false}}}%%
sequenceDiagram
  participant P as Payment reconciliation
  participant A as Authority
  participant R as Repository
  participant M as Metrics
  P->>A: Submit stable operation
  A-->>P: Signed receipt
  P->>M: SUBMIT observation
  P->>R: Verified receipt
  R->>R: Commit terminal state and evidence
  R->>M: Transition once
  P->>A: Inquire existing operation
  A-->>P: Same signed receipt
  P->>R: Verify identical durable evidence
  R->>M: Replay only
```

## Fail-closed path

```mermaid
flowchart TD
  A[Authority observation] --> B{Valid signed evidence?}
  B -->|Yes| C[Guarded reconciliation]
  C --> D{Commit succeeds?}
  D -->|Yes| E[Terminal state or exact replay]
  D -->|No| F[Rollback and database failure]
  B -->|No| G[Unresolved or invalid evidence]
  G --> H[Guarded UNKNOWN or existing terminal preserved]
  F --> I[ISO 91]
  H --> I
  classDef normal fill:#eaf2ff,stroke:#2563eb,color:#172554,stroke-width:1.5px
  classDef success fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px
  classDef caution fill:#fff7ed,stroke:#c2410c,color:#7c2d12,stroke-width:1.5px
  classDef failure fill:#fef2f2,stroke:#b91c1c,color:#7f1d1d,stroke-width:1.5px
  classDef context fill:#f1f5f9,stroke:#64748b,color:#334155,stroke-width:1.5px
  class A,C normal
  class B,D,H caution
  class E success
  class F,G,I failure
```

## Acceptance ledger

Initial CI [1229](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45832128871), head `30dfdd3d907e472ca729c1c6744cb8f6a5f26b1d`: 141/141 payment tests, 14/14 listener tests, 7/7 independent authority tests. Positive submit/inquire/replay assertions passed. The following historical candidate assertions passed in CI #1230; case 019 was extended in CI #1231.

| Case | Executable evidence |
| --- | --- |
| 009–012 | SyntheticAuthorityClientTest: timeout, transport, malformed, HTTP rejection |
| 013–017 | Existing exerciseAuthority scenarios: invalid signature, signed FAILED, repeated UNKNOWN, rollback and conflict |
| 018–019 | PaymentIsoMetricsTest: bounded tags and throwing registry filter (helper isolation, not yet full payment-path failure injection) |
| 020 | exerciseAuthority: submission timer and dispense/reversal phase counters |

No new production schema or protocol changes. TC-09-014 remains OPEN. Diagram rendering pending.

## CI #1230 reconciliation

[CI #1230](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45834643707/job/139960272251), tested head `dfe64a125a71c48ba1ded25962c194b6cd4c38f6`: 142/142 payment tests, 14/14 listener tests, 7/7 authority process tests, 2/2 metrics tests and 1/1 authority client test passed. Cases 009–018 and 020 passed their implemented assertions; 019 helper isolation passed. This supersedes the earlier pending-CI checkpoint. New `oa01bFailingTelemetryDoesNotChangeAuthorizationOrReplay` exercises framed authorization and replay, actual registry exceptions, persisted outcome/version equality and single fraud/issuer invocation. This test subsequently passed CI #1231. Authority-path telemetry failure remains helper-level coverage, not a separate full-path injection. Visual rendering pending. TC-09-014 remains open.
