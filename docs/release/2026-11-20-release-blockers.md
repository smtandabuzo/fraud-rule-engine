# Release-blocker audit — Friday 20 November 2026

## 18 November 2026 — current release-stabilization reconciliation (supersedes historical P0 statuses below)

**Scope/freeze:** The 20 November deliverable is the *local, loopback-only synthetic ATM portfolio demonstration* as defined in [milestone acceptance](2026-11-20-milestone-acceptance.md), **not** a production release, AWS/shared staging, complete Spec 09, or a new ATM administration UI. The chronological 16 November audit below is preserved for historical traceability; its OPEN/UNVERIFIED labels no longer describe the final state of features completed on 17–18 November. This checkpoint is the current interpretation.

**Exact verified source:** merged PR #6 `036309cca068d6e06c68e2f465f9683f731890a2`, followed by merged ATM governance PR #15 `35dd9bf`, #16 `371d15f`, #18 `39c7a57a414fbd1a87d712ec6317f248cb903a4c`. The current `main` tip inspected on 18 Nov is `0ace24f3fab53d85ec6cf159301033c8679d6e93`; its sole change after `39c7a57` is **docs/ATM-OPERATIONS-FEATURE-REGISTER.md**, verified by commit comparison. [Main CI #785](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44267448739) executed on application SHA `39c7a57`: **Java Build/Test/Coverage SUCCESS**, Maven `payment-integration-service` **117 tests, zero failures/errors/skips**, including `PaymentReversalJvmRestartIntegrationTest` **1 executed**, `PaymentOwnedAuthorizationJvmRestartIntegrationTest` **1 executed**, and `SyntheticAtmPaymentLoopbackListenerIntegrationTest` **8 executed**. Docker/Testcontainers payment PostgreSQL integration tests ran. Frontend and Terraform **SKIPPED**, not passed in #785.

**Separate merged milestone evidence:** PR #6 [CI run 44161470279](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470279) Java and Terraform jobs **SUCCESS**, frontend audit **FAILED** (#11). [Payment Compose smoke 44161470302](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470302) **SUCCESS** with injected synthetic fraud fixtures. [Credential checks 44161470309](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44161470309) **SUCCESS**. Actual authenticated local fraud + TCP + PostgreSQL demonstrations are **operator-observed** on 17 Nov as recorded in the [Spec 09 evidence ledger](../specs/09-payment-lifecycle-test-evidence.md); do not represent them as a fresh 18 Nov post-merge demonstration.

### Current P0 disposition for the *limited local synthetic demo*

| Historical P0 | Current evidence-backed status | Remaining action / release boundary |
| --- | --- | --- |
| REL-P0-01 clean Java build | **PASS — current application code CI #785**, 117/117 payment tests and PostgreSQL integration suites executed | Full **repository** CI is not green: inherited frontend `picomatch` security audit #11 remains failed. No promotion of affected frontend. |
| REL-P0-02 repository topology | **ACCEPTED for demo** — named ATM/payment monorepo and separately managed merchant repository; no new repository split required | Production service ownership/deployment isolation is a separate design/acceptance gate. |
| REL-P0-03 headless ATM/payment integration | **PASS for operator-observed local synthetic scope** — 0200/0210 with authenticated actual ATM-V2 fraud service, synthetic issuer and separate PostgreSQL; approved, country blocked and unavailable paths observed | No production switch/issuer/ATM funds or post-merge live rerun claimed. |
| REL-P0-04 reversal idempotency/recovery | **PARTIAL — honest limited-demo acceptance** — durable attempt registration, duplicate fencing, UNKNOWN and signed synthetic fixture reconciliation; JVM termination/restart regression CI verified; live reversal remains `0430/91` | **TC-09-013 OPEN/PARTIAL; [issue #9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9)**. Never claim compensation or successful wire reversal. Required for *full Spec 09*, not the already-agreed narrower demo. |
| REL-P0-05 minimum Spec 10 | **PARTIAL for bounded demo; NOT independently closed** — synthetic data, protected local SYSTEM credentials, HTTP role/fail-closed and correlation/privacy tests verified | Broader sentinel leak review and Spec 10 coverage **OPEN**. Use isolated trusted operator host; do **not** claim a secure production deployment. |
| REL-P0-06 reproducible startup/runtime | **PASS — operator-observed one-shot local flow and runbook**, backed by independent CI Compose fixture and credential script checks | Requires owner confirmation of demo host readiness and record of the exact revision used on 20 Nov; no AWS/shared staging. |
| REL-P0-07 failure/security behavior | **PASS for tested ATM-V2 bounded scenario** — no/invalid SYSTEM key and role isolation in Spring CI, fraud outage `0210/91`, conflicting identity `0210/91`, no false persisted approval | Full live negative-path matrix, Spec 10 and inherited frontend audit **not closed**. No frontend promotion. |

### Genuinely unresolved P0 work versus deferred scope

- **No newly discovered failing payment Java regression requires a code correction** at this checkpoint. Do not create speculative implementation commits or repeatedly rerun previously verified unchanged scenarios.
- **Mandatory final owner decision still pending**: review the exact runbook/evidence and approve **LOCAL SYNTHETIC DEMO ONLY**. Neither documentation nor CI substitutes for owner approval.
- **TC-09-013** ([#9](https://github.com/smtandabuzo/fraud-rule-engine/issues/9)) and **TC-09-014** ([#10](https://github.com/smtandabuzo/fraud-rule-engine/issues/10)) remain OPEN for full Spec 09. No authoritative reversal posting, complete payment-owned outbox, p95/p99/soak or production operations claim.
- **Security**: `picomatch` [#11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11) leaves full frontend audit RED; draft [PR #19](https://github.com/smtandabuzo/fraud-rule-engine/pull/19) has 34/34 frontend tests and build passing in CI #790, but its audit fails and it is **unmerged**. Keep it out of local milestone scope; do not bypass or reinterpret the audit.
- **ATM admin**: UI/BFF integration and rule-change operator acceptance ([#14](https://github.com/smtandabuzo/fraud-rule-engine/issues/14)) are separate. PR #18's backend concurrency test passed in CI #784 before merge, not proof of UI acceptance.
- **Freeze**: no `minimatch` tooling spike, new frontend scope, synthetic reversal authority redesign, broad Spec 10 retrofit, or general merchant refactor before the local demo. Reopen only a reproduced defect impacting the accepted demo path.

### 19–20 November closeout sequence (not yet executed)

1. **19 Nov:** verify `main` application diff from CI #785, protected local secret file exists, fraud/gateway/DB health and loopback port availability *without deleting volumes*; use recorded operator evidence unless code/environment drift requires a focused rerun. If a change is required, use one small PR and rerun its affected tests.
2. **19 Nov:** independently verify presentation artifacts and correspondence of operator RRNs/UUIDs to the evidence ledger; identify every PARTIAL/OPEN case explicitly. Do not mislabel historical observations as fresh tests.
3. **20 Nov:** review this record and [milestone acceptance](2026-11-20-milestone-acceptance.md); enter **owner-signed** GO (limited demo only), CONDITIONAL GO with disclosed caveats, or NO-GO. As of 18 Nov owner signoff is **PENDING**. Complete Spec 09, frontend release and production remain **NO GO**.

---


**Audit recorded:** 16 November 2026. **Target:** defensible, reproducible synthetic fraud/ATM demonstration with production-grade engineering controls. This is NOT certification or a claim that a production-ready payment switch exists.

**Immutable rule:** Do not call code, CI, deployment, security or financial operations *verified* without matching evidence (commit SHA, workflow/job, executed counts, runtime logs). PR #6 remains draft/unmerged until explicitly approved. No real PAN/PIN, cardholder data, funds transfers, or issuer authority.

## Repository/branch boundary

- ATM/payment monorepo: `smtandabuzo/fraud-rule-engine`, active Spec 09 PR #6 branch `spec/09-payment-lifecycle-recovery`; root POM includes `fraud-common`, `fraud-service`, `transaction-service`, `payment-integration-service` and `api-gateway`.
- Merchant extraction: `smtandabuzo/fraud-rules-engine-merchants` on `master` with `fraud-common` + `fraud-service`. Compile verification and complete service isolation require independent acceptance. A distinct ATM-specific repository was not discoverable through the connected GitHub installation at audit time.
- The **Spec 09 branch CI path filter already contains `payment-integration-service/**`**; `main` did not at audit time. Do not overwrite the branch workflow with older main version. PR branch history is not deployment evidence.
- The CI workflow's `pull_request` triggers are restricted to `opened`, `reopened`, `ready_for_review`. Branch-push runs are not enumerated by the currently connected GitHub workflow-lookup action. A completed GitHub Actions run without the actual build job and Maven reports is **not** a pass claim.
- `docs/CURRENT-IMPLEMENTATION-STATUS.md` on active branch remains dated 15 November and describes older Spec 07/08/09 state; refresh before submission to prevent contradictory assessor evidence.

## Hard release gates — P0

| ID | Gate | Audit evidence/status | Acceptance evidence required |
| --- | --- | --- | --- |
| REL-P0-01 | Correct clean build for release commit | **UNVERIFIED**: Spec 09 branch expects 98 payment tests; current-head run/job result not retrieved. | Exact SHA + full `mvn verify` job with non-skipped PostgreSQL/Testcontainers cases; review failures and test counts. |
| REL-P0-02 | Clear release topology after merchant extraction | **AT RISK**: merchant repo and monorepo share fraud modules; standalone ATM repository not confirmed in connected results. | Named repos/commits, approved module boundaries, build instructions and deliberate cross-service contract; no duplicated live ownership. |
| REL-P0-03 | Working headless ATM/payment integration | **OPEN**: Spec 08 has real loopback TCP tests with stub; Spec 09 primarily JDBC/domain components, no verified live payment listener/adapter. | One controlled `0200/0210` end-to-end run invoking approved synthetic assessment; decline/unknown never dispense. |
| REL-P0-04 | Reversal idempotency and durable compensation simulation | **OPEN**: `0420/0430` protocol and lifecycle model exist; no verified payment-owned durable reversal execution/restart safety. | DE90/original correlation; one durable synthetic compensation decision; duplicates do not repeat it; unknown remains unresolved. |
| REL-P0-05 | Minimum Spec 10 data protection | **OPEN**: Spec 10 requirements exist, implementation/verification still pending; synthetic-only scope. | Sentinel leak tests for log/HTTP/telemetry/persistence/outbox; secrets audit; do not change existing Avro contracts silently. |
| REL-P0-06 | Reproducible startup and runtime acceptance | **UNVERIFIED**: Maven/test modules and deployment configurations are not proof of deployed system. | Clean-machine runbook; boot required services; health checks; demo commands, sanitized evidence, rollback/failure behaviour. |
| REL-P0-07 | Release security failure behaviour | **NOT YET VERIFIED**: bounded network timeouts, trusted customer/terminal fixtures and access controls for the integrated path. | No trust from arbitrary browser data; no leaked test secrets; deny unauthorised access; fail closed on network timeout/unavailable services. |

## P1 and deferrals

| ID | Item | Decision |
| --- | --- | --- |
| REL-P1-01 | Minimal web ATM (synthetic session, balance fixture, withdrawal, result and receipt) | **Stretch only after P0 stable**; no real balances or cash. Prefer separate frontend module; clearly label simulation. |
| REL-P1-02 | Basic counters, latency, structured logs and health telemetry | Implement minimal operational signals if P0 gates met. |
| REL-P2-01 | More V2 HMAC negative cases, deeper forensic re-signing tests | **Freeze scope** until all release gates are green. Existing tests retained. |
| REL-P2-02 | Production issuer integration, true funds movement, PCI certification, distributed settlement | Explicitly OUT OF SCOPE; never claim. |
| REL-P2-03 | Full production key rotation, external audit anchoring, multi-node recovery, stress/soak benchmarks | Document deferred risks; do not present as verified. |

## Day-by-day release decisions

- **Mon 16 Nov:** freeze feature creep, retrieve exact CI SHA and job result; decide repo topology and authoritative runtime. Begin integration blocker work.
- **Tue 17 Nov:** complete working synthetic withdrawal and reversal path; exercise duplicates and fail-closed states.
- **Wed 18 Nov:** minimum Spec 10 controls and regression evidence; clean runnable deployment.
- **Thu 19 Nov:** full build, integrated E2E, restart and error handling; freeze release candidate and record pass/fail evidence.
- **Fri 20 Nov:** submission package, demonstration and honest limitations. No speculative production-readiness statements.

## Acceptance rule

If release-blocking integration, security, runtime or correctness checks remain unverified, label submission as a **synthetic engineering demonstration with known limitations**, not a verified production-grade payment system. If time is insufficient, cut the web UI first; do not cut transaction correctness or safety gates.

## Audit outcome and next action

First engineering action: obtain a real full-build CI result for the branch source SHA (a completed job and Maven/Surefire reports), ensure branch CI filter reaches release/main, and then implement the shortest working ATM-to-payment slice. Confirm actual merchant extraction boundaries before changing fraud service contracts. No additional optional evidence/HMAC tests until these gates are satisfied.

## P0 integration increment — Monday 16 November (CI PENDING)

- Added Maven dependency from `payment-integration-service` to existing `transaction-service` to reuse the validated synthetic ATM codec/framing, commit `4aacee4` (no second parser).
- Added loopback-only, single-connection `SyntheticAtmPaymentLoopbackListener` translating strictly validated `0200` to `SyntheticPaymentCommand`, calling the **owned, route-aware** synthetic fraud/issuer orchestrator, and returning correlated `0210` only after persisted issuer outcome. Fraud decline => synthetic `05`, issuer success `00`, insufficient-funds `51`, missing trusted context/UNKNOWN/errors => `91`. No real issuer or funds operations. Code commit `3523bd8`.
- Added three PostgreSQL/Testcontainers **real loopback TCP** integration cases for committed approval + replay without repeated fraud/issuer, fraud BLOCKED decline without issuer, and unavailable/missing trusted terminal never approving; test commit `ab6ce6f`.
- **CI verification pending.** Previous 98 payment test target rises to an **expected 101 tests**, assuming all three methods execute. No count or success claim until Maven/Surefire jobs are inspected.
- **Not yet an operational listener:** `handleNext(ServerSocket)` intentionally owns only one connection; startup/shutdown, network authentication, admission limits, service packaging, robust recovery and actual external fraud-service adapter remain P0 outstanding. The injected test fraud verdict is not an authenticated running Spec 06 engine. Payment service still lacks runtime deployment wiring. Do not mark REL-P0-03 complete yet.
- Stop new optional signed-evidence edge cases. Next action: verify exact-head CI and add actual runtime bootstrap with bounded service admission, then connect authenticated ATM fraud endpoint before closure.

## CI #659 — confirmed Maven compile failure (16 November 2026)

- [GitHub Actions CI #659](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43887796607), exact source SHA `ab6ce6fe65c241eaa8c7300d55d89a5ef47d894c`, completed **FAILURE** in Java Build, Test & Coverage, job `133370648414`.
- Fraud Common, Fraud Service and Transaction Service succeeded, but `payment-integration-service` **failed Java compilation**, so none of the expected 101 payment tests executed. Compiler: `SyntheticAtmPaymentLoopbackListener.java` cannot resolve `com.fraudengine.transaction.iso8583` / `AtmProfileCodec`.
- Root cause: `transaction-service` attaches Spring Boot `repackage` to its main artifact, replacing the ordinary JAR with executable `BOOT-INF/classes` layout. The newly introduced Maven dependency from the payment module cannot compile against BOOT-INF nested classes as normal classpath packages.
- Targeted corrective commit `cd95bbd` changes `transaction-service/pom.xml` to assign the Spring Boot executable artifact classifier `exec`, retaining the ordinary main JAR as the payment module's dependency. No functional fraud/payment contract or tests were altered.
- **FIX CI PENDING:** Need an exact matching Java job showing payment compilation success, expected 101 tests actually executed (including three TCP/PostgreSQL integration cases), and a complete Maven reactor pass. Do not claim #659 passed. Preserve the runnable executable `transaction-service-1.0.0-exec.jar` as a separately classified output; revisit any deployment scripts referencing the former unclassified executable JAR before release.


## CI #660 — 101/101 payment module verified

- [Run #660](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43890741365) CI executed **SUCCESS** at exact code SHA `cd95bbd073080d16cbbcab4822f465d93f54aa89`. GitHub Java job `133381058587` concluded **success**.
- `mvn verify` succeeded across the reactor, including `payment-integration-service`; Maven log: **101 tests, 0 failures, 0 errors, 0 skipped** in payment module. No inference from a mere run-completed status.
- `SyntheticAtmPaymentLoopbackListenerIntegrationTest`: **3 tests, 0 failures/errors/skips** on real framed TCP + PostgreSQL/Testcontainers, covering committed approval/replay without duplicate fraud/issuer work; fraud-blocked decline without issuer; missing or unavailable terminal context unresolved.
- The `transaction-service` Spring Boot executable classifier fix (`cd95bbd`) resolved CI #659's missing ISO codec dependency. Full reactor reported **BUILD SUCCESS**.
- Terraform and frontend jobs skipped because selective CI determined no relevant changes; **not verified by #660**.
- **Release P0-01 Java build + payment test gate now VERIFIED at `cd95bbd`.** P0-03 is **PARTIAL**, not complete: adapter is loopback one-client fixture, not a running authenticated service with live Spec 06 channel-aware ATM assessment. P0-04 reversals, P0-05 security, P0-06 deploy/restart and P0-07 end-to-end auth remain open.
- Retain precise SHA in release evidence; documentation-only commits subsequent to the tested code do not constitute new test evidence.

## P0 loopback runtime increment — CI pending

- `f969c79`: added `SyntheticAtmPaymentLoopbackServer`, a loopback-only Java runtime wrapper for the verified `0200/0210` adapter. Binds a restricted local `ServerSocket`, limits workers to 1–32 virtual-thread-backed slots, bounds the accept backlog, isolates malformed connections and closes acceptance/workers on shutdown. Each peer read is constrained by the adapter's socket timeout.
- `ab472ac`: added release regression cases for repeated TCP submissions through the running bounded server and rejection after shutdown, plus null-adapter configuration guard. **Expected payment-module test count: 103**, not yet verified by CI.
- This is a **bounded local demonstration server**, not an external service bootstrap: no production network listener, TLS/mTLS, end-to-end authenticated Spec 06 ATM fraud adapter, configuration/health endpoint, or service lifecycle automation. No live payment network or cash dispensing is claimed.
- The only verified payment baseline remains [CI #660](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43890741365) at `cd95bbd`, **101/101**. Following code changes `f969c79` and `ab472ac` require a new matching CI result; do not count them as verified until logs confirm.


## First local payment smoke harness — opt-in, CI pending

- GitHub CI #662 (run 43894852111, source `ab472ac`) **verified success**: Java job `133395656878` passed; payment module **103 tests, 0 failures, 0 errors, 0 skips**; full Maven reactor BUILD SUCCESS. Frontend and Terraform jobs skipped by selective CI.
- `542004c`: fixed transaction-service Dockerfile to copy the explicitly classified Spring Boot `*-exec.jar` rather than ambiguous `*.jar` after #659 packaging correction.
- `ea7c99b`: committed `SyntheticAtmLocalDemoMain` for an opt-in local smoke test using a real PostgreSQL DataSource, an in-process bounded loopback server and ISO `0200/0210`. The fraud verdict is an **explicitly injected synthetic fixture**, not connected to a live authenticated fraud engine.
- `3a9300a`: separate opt-in `docker-compose.payment-demo.yml` for disposable PostgreSQL on loopback port 5434, with first-boot schema initialization and isolated named volume. Does not mutate merchant or Keycloak Compose stack.
- `48f8442`: exact local build/start/run guide `docs/release/2026-11-20-local-smoke-runbook.md`. Requires the owner's selected Podman Desktop Docker-compatible context. No containers launched by these commits.
- `c4103b4`: pin listener bind to 127.0.0.1 to match the client consistently across IPv4/IPv6 host defaults.
- **New smoke harness and Docker change are unverified;** CI #662 verifies only preceding code through `ab472ac`. Run a matching CI build and local smoke before promoting any local/staging acceptance. **REL-P0-06 is still OPEN.** No production-grade readiness, live fraud integration or banking financial effect is claimed.


## Local demo smoke hardening and container build correction

- #666 was cancelled by subsequent code changes, not a CI pass. #668 run `43897736771` at source `dbf14c55` was **in progress** at last connected inspection. No latest-harness CI pass claimed.
- `aaee5cd`: PostgreSQL JDBC driver changed from runtime-only to compile scope because `SyntheticAtmLocalDemoMain` imports `PGSimpleDataSource` in main source. The old scope prevented compilation.
- `dbf14c5`: local smoke now checks expected `0210` response (fails Maven exec on mismatch) and accepts a synthetic 12-character `SYNTHETIC_DEMO_RRN` to test approved/blocked/unavailable flows **without wiping/reusing persistent payment identities**. `5aa746e`: updated exact demo commands and limitations.
- `ffaf4e9`, `ad6fff4`, `d375dd8`: existing gateway, transaction and fraud service Docker build stages now COPY `payment-integration-service/pom.xml` because their parent reactor declares the module. This is a **Docker build readiness change, not yet verified by a real container build**; preserve local Podman Desktop runtime context.
- Test/acceptance gate remains OPEN until GitHub Java CI passes the harness code SHA, a local Podman Compose PostgreSQL health check succeeds, and the Java smoke emits and persists the expected synthetic outcomes. The existing Keycloak merchant administration service remains unchanged; no live ATM-specific fraud adapter yet.


## Local smoke persistence assertions — 2026-11-16, CI PENDING

- CI #671 run `43897935876` was in progress during local-smoke hardening; CI #672 run `43900350032` at `99a8705` was also in progress at inspection. Neither was counted as a pass. Latest test source is `963990b` and needs a new source-matching result.
- `99a8705`: `SyntheticAtmLocalDemoMain.run(DataSource, Verdict, RRN, expectedCode)` is the same execution path as the local CLI, now requiring the persisted payment authorization and issuer-response mapping to agree with the expected wire result. Failures throw, rather than just print a misleading success line. Real fraud assessment remains injected **fixture-only**.
- `963990b`: two new JUnit cases; disposable PostgreSQL end-to-end smoke covers approved `0200/0210` / durable APPROVED, exact replay despite changing injected verdict, blocked fraud decline with no issuer response, UNAVAILABLE unknown, and explicit mismatched expectation failure. Second test validates malformed fixture/config without database access. **Expected payment tests: 105**, no CI pass claimed.
- Docker/Compose local run has not been executed on user's Podman context. REL-P0-06 remains OPEN; the merchant/Keycloak admin UI and external authenticated ATM fraud API have not been end-to-end validated.


## Opt-in container smoke path — local deployment gate pending

- `3611e70`: added `payment-demo-smoke` as an explicit Compose profile with a one-shot `run --rm` command, no host-visible payment service port, inherited isolated PostgreSQL dependency, and deterministic APPROVED/BLOCKED/UNAVAILABLE fixture controls.
- `88814b1`: added `payment-integration-service/Dockerfile.smoke` using the project's existing Confluent JAR bootstrap method. `c977590`: used that Dockerfile for smoke build, preserving preseeded Maven dependencies rather than masking them with an empty cache volume.
- `da575e5`: added preferred short-lived container smoke instructions to `docs/release/2026-11-20-local-smoke-runbook.md`, retaining the host-Java alternative.
- **No local container commands were executed by the connected GitHub tool.** Docker/Podman build, real database startup and smoke output remain unverified. This is a controlled demo fixture, not a continuously running payment service, live authenticated ATM fraud integration, or staging deployment.
- [CI #676](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43902127755) ran against code SHA `c977590`; Java job **in progress** at last inspection. Docs-only `da575e5` does not re-trigger CI. Do not claim a pass until exact job conclusion and Maven results are read.
- **REL-P0-06 deployment gate still OPEN.** Actual next step: run Compose on the owner's existing Podman context, inspect the smoke container exit code and durable PostgreSQL state, and capture sanitized evidence. Then replace injected verdict with running authenticated ATM fraud boundary.


## CI #676 — 105-payment-test verification

- [CI #676](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43902127755) at source commit `c97759006e9c6668e400982205eefee5f10effa2`: **SUCCESS**, Java job `133421374462` completed successfully; Maven reactor **BUILD SUCCESS**.
- Payment module **105 tests, 0 failures, 0 errors, 0 skips**. Specifically `SyntheticAtmLocalDemoMainIntegrationTest`: **2 tests, 0 failures/errors/skips** on disposable PostgreSQL. This verifies the fixture-based Java smoke implementation under CI.
- Frontend and Terraform jobs were skipped under selective CI. Local Docker/Podman Compose smoke image and startup were **not** executed by the Java CI job, so they remain **UNVERIFIED**; the earlier local `no such service: payment-demo-smoke` indicates the user must first check out the matching updated branch/Compose file.
- Post-tested changes `da575e5` (runbook) and `1ecd8ea` (release docs) do not alter tested Java code. Do not infer a live ATM fraud adapter, Keycloak validation, durable reversal execution, staging environment, or production deployment from this run.


## Containerized smoke green — user report, run link pending

- **User reports** the `Payment Demo Smoke (Compose)` workflow is green on 16 November 2026 after enabling the Spec 09 branch trigger. This is a user-provided status, not an independently retrieved GitHub run; no run ID, exact tested commit SHA, step logs or assertion summaries were available from the connected GitHub API at this checkpoint. **Do not record as independently CI-VERIFIED** until the precise run link is inspected.
- The isolated workflow is designed to validate password-authenticated disposable PostgreSQL, actual framed `0200/0210`, persisted approval (`00`), idempotent replay, fraud fixture blocked (`05`) and unavailable (`91`). These are **injected synthetic fraud fixtures**, not live ATM fraud-service assessments.
- Separate local Podman outcome and existing Keycloak administration authentication are **not demonstrated by a green GitHub Actions run**.
- Next release P0: continuously running, bounded payment process with reliable start/shutdown/health plus an authenticated ATM fraud adapter; preserve distinct merchant UI/Keycloak boundary. Only then configure private AWS staging with protected credentials, immutable image version, deploy/restart verification and post-deploy smoke. No AWS deployment has occurred.


## CI container payment smoke #1 — independently verified

- **VERIFIED**: [Payment Demo Smoke #1](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43908088266) at exact code SHA `cdc683935f5d58271ad3ee08d4b215ebe4b65a52`, job `133442269177`, **SUCCESS**. GitHub Actions job list and decoded logs inspected after user screenshots supplied.
- Compose config validation, isolated PostgreSQL start, **password-authenticated TCP** check, smoke Docker image build, each synthetic scenario and safe shutdown all passed. The log shows: original `0210/00`, persisted APPROVED + issuer `00`; exact-identity replay still `00`; blocked `0210/05`, persisted DECLINED with no issuer outcome; unavailable `0210/91`, persisted UNKNOWN with no issuer outcome. No scenario failures.
- This **closes automated Compose synthetic smoke gate only** for tested SHA `cdc6839`. The independent 105-test Java CI #676 was verified at source `c977590`. This run does not verify the owner-local Podman environment, actual merchant Keycloak login, live ATM fraud adapter, persistent running payment server, dispense/reversal or AWS staging.
- Nonblocking `actions/checkout@v4` Node.js 20 forced to 24 warning. Follow-up: upgrade checkout action once safe; not a release block for this run.
- Earlier "run link pending" entries are superseded by this exact evidence, but preserve them as historical checkpoints.


## Diagnostic long-lived process skeleton — unverified

- `6555012`: added `SyntheticAtmLocalServerMain`, a deliberately **fail-closed diagnostic process** which opens a real PostgreSQL connection, starts the existing bounded IPv4 loopback-only listener, waits until shutdown and closes the listener on termination. Its terminal resolver returns no trusted terminals and its synthetic fraud dependency returns UNAVAILABLE: **it cannot approve or perform any financial action**.
- This is a **process lifecycle scaffold, not functioning live fraud integration**, not an exposed service, not an independent endpoint that a second container can access, and not a suitable AWS staging deployment. Do not advertise READY as payment readiness; the log explicitly says `NO_LIVE_FRAUD_ADAPTER`. Port 0 is ephemeral and not yet exposed as configuration. No health endpoint, Dockerfile or runtime container was added here.
- **CI NOT YET VERIFIED** for this new source commit, and no startup/restart test executed. Keep REL-P0-06 open until real authenticated ATM fraud contract, terminal resolver, stable local port/service bootstrap, actual restart evidence and staging safety controls are in place.


## PAUSED checkpoint — 16 November 2026

**User requested pause and resume later. No further implementation initiated after this checkpoint.**

- Repository: `smtandabuzo/fraud-rule-engine`; working branch `spec/09-payment-lifecycle-recovery`; PR #6 remains **OPEN, DRAFT, UNMERGED**. Merchant extraction/Keycloak UI migration remain separate from this verified payment fixture.
- **Verified Java baseline:** CI #676, run `43902127755`, source SHA `c97759006e9c6668e400982205eefee5f10effa2`, 105 payment tests / 0 failures / 0 errors / 0 skips; full Maven reactor successful.
- **Verified containerized fixture:** Payment Demo Smoke #1, run `43908088266`, source SHA `cdc683935f5d58271ad3ee08d4b215ebe4b65a52`, job `133442269177` SUCCESS. Real Compose PostgreSQL password-authenticated TCP, build and synthetic ISO 0200/0210 approved `00`, durable replay `00`, fraud blocked `05`, unavailable `91`, matching persisted states all passed. This is not live ATM fraud integration.
- **Latest implementation:** `6555012` added `SyntheticAtmLocalServerMain`, a long-running **fail-closed, loopback-only diagnostic scaffold** connecting to PostgreSQL and shutting down gracefully; terminal resolver intentionally returns null. It is NOT a functioning payment service, external server, or live fraud connection. Evidence documented at `4e002ed`.
- **Current CI:** [CI #680](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43910686747), job `133451571733`, still **IN PROGRESS** at pause check; no PASS claimed. Check its final conclusion and logs **first** on resume.
- **Local Podman environment:** User reported initial credential mismatch and later stated credentials match. A successful owner-local smoke output has not been supplied; never conflate CI Compose proof with their local machine. Keep existing PostgreSQL volume and merchant/Keycloak stack untouched.
- **Next work on resume, in order:** (1) inspect CI #680 and repair only real failures; (2) ensure the diagnostic process tests/build pass, record exact SHA; (3) design and implement distinct authenticated ATM-specific fraud assessment contract + trusted terminal resolver, **not legacy merchant simulated-authorization endpoint**; (4) package a genuinely functional persistent service with local health/restart verification; (5) durable dispense failure/reversal and Spec 10 security; (6) Keycloak administration verification and private AWS staging with immutable image, secrets and post-deployment smoke. Do not claim any of these completed without evidence.
- Release target remains Friday **20 November 2026**. Prefer minimal integrated deliverables over expanding evidence/fixture-only tests; do not merge PR #6 without approval.

**Resume phrase:** `Resume Fraud Rule Engine — Spec 09 payment runtime and live ATM fraud integration (check CI #680).`


## CI #680 verified; ATM v2 fraud assessment endpoint implementation

- [CI #680](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43910686747), Java job `133451571733`, source `6555012ea5420576e53487515e25d97db4c4c445`: independently **SUCCESS**, Maven full reactor BUILD SUCCESS, payment integration **105 tests / 0 failed, 0 errors, 0 skipped**. This verifies compile/test baseline for the diagnostic local server, NOT its runtime operation.
- `ab42a46`: `AtmRuleAssessmentService` implements a narrow ATM-only policy selecting `AMOUNT_THRESHOLD`, `TIME_OF_DAY` and `COUNTRY_BLOCKLIST`; explicitly excludes merchant/MCC rules and prevents fabricated merchant context. Missing/disabled/failed policy controls yield UNAVAILABLE. The request requires trusted synthetic account/customer and terminal location; controller does not itself prove source provenance.
- `45863ab` / `c8b6666`: internal `POST /api/v2/atm/assessments`, guarded with `ROLE_SYSTEM`, separate from merchant V1; bad input is non-disclosing HTTP 400.
- `31a8d08`: four unit tests for ATM-specific policy isolation and fail-closed outcomes. **All new code CI PENDING;** never count these tests as passed until exact run verified.
- This is a first minimal channel policy, **NOT** the complete authenticated cross-process integration: payment-service HTTP adapter, trusted terminal metadata provisioning, fraud response authenticity, bounded end-to-end latency, persistence/canonical event identities, Redis policy and failure testing, and production Keycloak/merchant UI separation remain open. No functional live ATM withdrawal is claimed.


## Opt-in authenticated ATM V2 HTTP boundary — pending CI and live integration

- `17fadcf`, `110d2f0`: payment module now declares Jackson and implements `AuthenticatedAtmFraudHttpClient`, sending trusted synthetic `terminalId/accountId/customerId/country/amountMinor/occurredAt` to only `/api/v2/atm/assessments`. Requires non-empty SYSTEM key, bounded deadline, HTTPS unless loopback HTTP, denies redirects, and handles non-200/invalid body/version as UNAVAILABLE (no approval).
- `e13f49d`: 3 payment HTTP adapter tests for dedicated endpoint + API key + no fabricated merchant payload, malformed URL rejection and network unavailable fail closed.
- `f917201`: `SyntheticAtmLocalServerMain` now has an **explicit opt-in** `SYNTHETIC_ATM_ENABLE_V2_FRAUD=true`; requires SYSTEM API key and trusted synthetic terminal fixture settings, binds `127.0.0.1:19090` by default and uses the real HTTP client. Default remains fail-closed. No external network/payment switch endpoint is exposed.
- `8dd9bf3`: documented exact local setup at `docs/release/2026-11-20-local-atm-v2-integration.md`, including real fraud-service startup and local SYSTEM key provisioning. The gateway already routes `/api/**` to fraud-service; no route change required.
- Fraud side `ab42a46`, `45863ab`, `c8b6666`, `31a8d08`: first ATM-specific rule policy, SYSTEM-gated V2 endpoint, 4 rule-isolation tests, already described above.
- **ALL THESE COMMITS HAVE CI PENDING as of this checkpoint.** New Java source is after CI #680; verify the next exact code SHA and test count. This does not prove the running controller accepts a real SYSTEM key, a genuine authenticated response is received, the server restarts, or funds/reversal effects occur. **REL-P0-06 remains OPEN**.


## CI #688 Spring proxy failure and authenticated ATM TCP/HTTP/PostgreSQL regression

- [CI #688](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43915814975), Java job `133469802031`, source `f91720121dd4c56941c97336efa881601963ebee`, **FAILED**. Root-cause log: Spring Security CGLIB proxy could not subclass `final AtmRuleAssessmentController` under `@PreAuthorize`; fraud-service ApplicationContext failed, cascading to pre-existing fraud integration and child-JVM tests. The four new `AtmRuleAssessmentServiceTest` cases **passed** in that run; none of the cascading failures proves a payment business-logic defect.
- Targeted code fix `0a1d59f`: remove `final` from the SYSTEM-protected ATM controller; retain `@PreAuthorize` and the V2 route. [CI #689](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43925325616) was **IN PROGRESS** at last inspection and therefore cannot yet be counted as passed.
- New `15f3664`: `AuthenticatedAtmFraudPaymentIntegrationTest` uses a **real loopback HTTP exchange** to a controlled ATM V2 stub plus framed `0200/0210` TCP client/server and disposable PostgreSQL; verifies APPROVED `00`, unchanged replay (one fraud HTTP call and issuer effect), BLOCKED `05`, UNAVAILABLE `91`, persisted issuer/status outcomes and no fabricated merchant fields. The HTTP server is a stub; it does **not** assert a deployed fraud-service controller accepted the SYSTEM key.
- New code requires exact-matching CI success. Expected payment-module count is **109** (105 previously confirmed + 3 HTTP adapter cases + 1 cross-protocol case); do not claim this number without reading the Maven log. The new ATM-specific policy adds 4 fraud-module tests.
- **Still open:** actual running fraud-service endpoint with provisioned SYSTEM key, test of authentication denials, verified real fraud-rule outcomes, process restart, secured staging/private deployment, durable reversal and merchant Keycloak administration. The payment local server defaults to fail-closed without explicit V2 settings.


## Separate-process verification CLI and CI #691 gate

- `3a3faa9`: `SyntheticAtmLiveSmokeMain` added as a **separate operator-run JVM** against a persistent local payment listener on `127.0.0.1:19090` and payment PostgreSQL. Unlike the fixture smoke command, it neither starts a local in-process server nor injects a fraud verdict. It requires explicit RRN/expected response, checks returned `0210` plus durable authorization and issuer code, and fails on mismatches. It **does not alone authenticate proof of fraud-service execution**; inspect actual SYSTEM-account V2 server audit/tracing separately.
- `ce79537`: documented local command and independent fraud-service tracing + negative cases in `docs/release/2026-11-20-local-atm-v2-integration.md`.
- CI #689 was superseded by next pushes; CI #690 was **CANCELLED** by subsequent source commits, so no pass/fail claim about updated test suite can be made. [CI #691](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43925988849) at source SHA `3a3faa9722391b8ac42f5cd0243f3d97f032b559`, Java job `133505771390`, **IN PROGRESS** at last inspection. Need to check final conclusion and Maven module test count before proceeding. Do not trigger unnecessary new source pushes until verification completes.
- Complete local integration still pending a running SYSTEM-key-authenticated fraud-service, true rule evaluation provenance, live payment runtime client transaction and restart proof. No AWS staging or merchant Keycloak end-to-end readiness is claimed.


## CI #691 verified — 109 payment tests and ATM cross-protocol transport

- Independently inspected [CI #691](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/43925988849), job `133505771390`, tested SHA `3a3faa9722391b8ac42f5cd0243f3d97f032b559`: **SUCCESS**. Maven reactor `BUILD SUCCESS` and payment-integration-service `109 tests, 0 failures, 0 errors, 0 skips`.
- `AtmRuleAssessmentServiceTest`: **4 passed**; `AuthenticatedAtmFraudHttpClientTest`: **3 passed**; `AuthenticatedAtmFraudPaymentIntegrationTest`: **1 passed**. The Spring Security proxy defect reported in CI #688 is resolved at `0a1d59f`. The full fraud and payment reactors completed successfully.
- Cross-protocol test checks framed `0200/0210`, a real authenticated HTTP transport call to a *controlled local V2 HTTP test stub*, durable PostgreSQL approve/blocked/unavailable and exact-identity replay. The stub is **not** a running Spring fraud-service application; no evidence of actual fraud-service SYSTEM authentication, policy execution in a separate service, process restart, or AWS staging. Do not overclaim the scope.
- The `SyntheticAtmLiveSmokeMain` separate-process verifier was compiled at this SHA but was **not executed** as an operator host-JVM application in CI #691. Actual local fraud-service and payment runtime integration remains **OPEN**.
- Historical CI #689 and #690 incomplete/cancelled results are superseded for code validation by verified CI #691; preserve exact run history.


## Runtime SYSTEM credential wiring and Spring role enforcement — CI pending

- `28501b8`: existing root `docker-compose.yml` now passes `API_KEY_PAYMENT_GATEWAY` from the operator environment into fraud-service. Existing seeder creates a **SYSTEM** principal for client `payment-gateway` only if absent; this does not change Keycloak/merchant frontend or delete/overwrite the existing API key.
- `da1e74a`, `c0e650e`: extend the real Spring `FraudServiceIntegrationTest` with a V2 ATM request using disposable PostgreSQL/Redis, validating `401` absent/invalid API key, `403` valid RISK_MANAGER key, `200` SYSTEM key and ATM-V1 verdict response, and `400` malformed country. This exercises Spring HTTP/filters/controller and actual server policy, but is **not** a running separate payment-service ISO TCP integration.
- `5e30f45`: added non-destructive startup, SYSTEM key seeding/rotation caveats and gateway route to `docs/release/2026-11-20-local-atm-v2-integration.md`. No deployment was executed.
- [CI #694](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44015383320), Java job `133812011095`, head code `c0e650e81b644cec1924696c27bc44ea9d7487cd`, **IN PROGRESS** at inspection. New tests NOT VERIFIED until logs confirm results. CI #691 remains last independently verified build with 109 payment tests.
- Next release P0: inspect CI #694, then start fraud-service with an existing/provisioned SYSTEM key, run the separately running loopback payment process with opt-in V2 and execute `SyntheticAtmLiveSmokeMain`. Capture sanitized fraud V2 trace and durable response, restart and replay. AWS staging and Keycloak administration verification remain open.


## CI #694 VERIFIED — Spring ATM V2 SYSTEM authorization and payment suite

- **VERIFIED**: [CI #694](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44015383320), Java job `133812011095`, exact tested SHA `c0e650e81b644cec1924696c27bc44ea9d7487cd`, **SUCCESS**. Full Maven reactor BUILD SUCCESS.
- Real Spring `FraudServiceIntegrationTest` **17 tests, 0 failures/errors/skips**, including the ATM V2 SYSTEM endpoint authentication test: absent/invalid API key 401, valid RISK_MANAGER key 403, valid SYSTEM key 200 with version/verdict, invalid country 400. This verifies security controller + policy in disposable integration environment, not a separately deployed fraud-service.
- `payment-integration-service` **109 tests, 0 failures/errors/skips**; independently established cross-protocol fixture baseline retained. Frontend/Terraform were skipped by selective execution, not verified here.
- **Local runtime remains UNVERIFIED**: existing fraud-service has not yet been started with operator's `API_KEY_PAYMENT_GATEWAY`, cross-process payment listener hasn't been exercised using `SyntheticAtmLiveSmokeMain`, and neither actual fraud trace nor restart/replay across processes was captured. API-key seeder is idempotent: variable changes alone do not rotate a previously seeded `payment-gateway` key.
- Latest audit docs and runbook are documentation-only after the tested SHA. PR #6 stays draft/unmerged. AWS staging and Keycloak end-to-end remain outstanding.


## Owner-local authenticated ATM V2 / payment PostgreSQL smoke — 17 Nov 2026

**Operator-reported execution evidence (not independently observed by CI):** The owner successfully separated the disposable payment Compose project `fraud-payment-demo` while preserving `fraud-rule-engine_payment-demo-data`; payment PostgreSQL at `127.0.0.1:5434` was healthy and SQL login succeeded. Main fraud-service and API Gateway reported healthy, gateway `/actuator/health` returned `{"status":"UP"}`. With a provisioned SYSTEM credential, the real fraud endpoint `POST /api/v2/atm/assessments` returned HTTP `200` and `{"policyVersion":"ATM-V1","verdict":"APPROVED"}`.

The owner then reported the persistent JVM log:
```text
syntheticPaymentMode=AUTHENTICATED_ATM_V2_LOCAL startup=LOOPBACK_ONLY port=19090 paymentReadiness=NOT_PRODUCTION
```
and the separate-process `SyntheticAtmLiveSmokeMain` output:
```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

**Verified by the operator's smoke verifier:** synthetic framed ATM ISO 0200 received response `00`; matching PostgreSQL recorded `APPROVED` and issuer `00`; the payment runtime was separately running on local loopback. In conjunction with the independent authenticated fraud API probe, this is strong **local integration readiness evidence**, but the smoke verifier itself **does not capture fraud-service trace provenance** for the exact ISO transaction.

**Still open:** capture sanitized fraud-service V2 request tracing for this transaction, repeat exact-identity replay, terminate/restart the persistent payment JVM and repeat with unchanged DB (should return same `00`), verify no repeated external fraud/issuer action via observable counters or trace evidence; assess new RRN fraud BLOCKED and UNAVAILABLE cases; staging/CI deployment and merchant Keycloak remain separate scope. No live card data or money movement.


## Owner-local same-process replay evidence — 17 Nov 2026

After the initial operator-executed successful separate-process approval of synthetic ATM RRN `SYN000000901`, the owner reran `SyntheticAtmLiveSmokeMain` against the **still-running** persistent payment listener with unchanged synthetic identity and reported:

```text
mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE
```

**Operator-observed PASS for same-process replay response and durable record:** repeated ISO response code `00`, matching `APPROVED` authorization and issuer code `00` persisted in PostgreSQL. The standalone verifier does not expose a fraud HTTP call count or issuer invocation count, so it is **not** independent proof of zero repeated downstream actions.

**Next gate:** stop only the host JVM payment listener, restart with same database and environment, replay the same RRN/terminal/STAN/amount, verify response/record unchanged. Do not stop the database or the fraud-service during this step. Collect per-transaction source fraud-service trace and downstream invocation-count evidence separately. This is operator-reported evidence, not a CI assertion.

## 17 November 2026 — release gate re-assessment after 112-test local Maven PASS

**Evidence type:** operator-provided local Maven output; test execution completed `2026-11-17T13:46:50+02:00`. The `payment-integration-service` reports **112 tests / 0 failures / 0 errors / 0 skipped**, with complete Maven reactor **BUILD SUCCESS**. `SyntheticOwnedRoutingAuthorizationIntegrationTest` has **4/4 passing**. Corrected earlier test assertion in commit `a085286`. The operator's pasted output did not include an exact Git HEAD or CI job, so this is not an independently verified release-commit CI pass.

### Current P0 gate decisions (supersede the 16 November snapshot; do not silently overwrite historical audit)

| Gate | 17 November decision | Required next proof |
| --- | --- | --- |
| REL-P0-01 build | **LOCAL PASS, exact-head CI still OPEN** | Capture commit SHA, GitHub Java job, full executed/non-skipped test results and released artifact identity after final changes. |
| REL-P0-02 topology | **PARTIAL** | Verify ATM vs merchant module boundaries, compile/build of both and intended release configuration without disturbing working ATM path. |
| REL-P0-03 integrated ATM | **OPERATOR-OBSERVED PASS for synthetic 0200/0210** | Demonstrated live SYSTEM-key ATM-V1 APPROVED, BLOCKED and UNAVAILABLE via loopback and PostgreSQL; retain exact evidence, no external switch/issuer/physical ATM claim. |
| REL-P0-04 reversals | **BLOCKED** | TC-09-013 only proves durable FAILED dispense + PENDING reversal intent and format-only DE90; must implement and independently test real synthetic 0420/0430 with trusted original route, atomic durable attempt/once-only compensation state, duplicate fencing and UNKNOWN reconciliation. |
| REL-P0-05 data protection | **OPEN** | Implement minimum Spec 10 boundary inventory, sentinel redaction negative tests, secrets/fixture audit, error-path checks. |
| REL-P0-06 runtime | **PARTIAL** | Local owned JVM loopback startup and authenticated real fraud request observed; clean reproducible start/restart, post-run cleanup, final deployment smoke and rollback evidence not fully closed. |
| REL-P0-07 failure security | **PARTIAL** | Real fraud-service outage gives ISO 91 and durable UNKNOWN; validate complete transport timeout, authorization, trusted fixture and sensitive logging coverage. |

### TC-09-013 implementation order (no unsupported confirmation)

1. **Protocol ingress**: strict `0420` parsing; reject malformed DE90 / wrong MTI, require existing trusted synthetic terminal route. Do not infer trust from incoming DE90.
2. **Original lookup**: resolve committed payment from stored terminal, RRN, STAN, DE7, amount, currency, processing code and immutable trusted routing snapshot; fail closed on mismatch or missing original; never create a replacement original during reversal.
3. **Durable reversal operation**: introduce a unique reversal command/attempt identity and atomic PostgreSQL state transition, refusing duplicate compensation even under concurrent requests and after restart; maintain PENDING/UNKNOWN until an authoritative synthetic outcome is committed.
4. **Response**: emit correlated `0430` ONLY for supported, durable outcome; uncertain/timeout does not become CONFIRMED or a false successful response. No real ledger or cash compensation.
5. **Acceptance**: real loopback `0420/0430` with PostgreSQL/Testcontainers, conflicting and concurrent retries, controlled crash/restart, unknown reconciliation, operator runbook and exact-head CI evidence.

**TC-09-014 remains OPEN** for payment outbox (if events are added), operational metrics, and reproducible latency baseline. Web ATM UI and advanced stress/soak remain deferrable, not substitutes for P0 safety.

**Release decision:** AMBER / NO-GO for a production-grade synthetic release pending reversal, Spec 10 and final operational checks. A labeled synthetic demonstration with limitations may still be presented on 20 November if release checks are not all satisfied. No approval to merge PR #6 is implied.

## TC-09-013 fail-closed reversal network foundation — 17 November 2026

- Commit `044d06f`: listener accepts synthetic `0420` messages, requires server-side trusted terminal and an existing captured original routing snapshot, rejects mismatched DE90 original STAN/DE7, and replies with a correlated `0430/91` **without changing payment state or claiming compensation**.
- Commit `8aa36e0`: new TCP/PostgreSQL integration regression, two repeated reversal-advice requests while durable `reversal=PENDING`, checks `0430/91` and no fraudulent or issuer side effects.
- **CI PENDING** for new code. Previous owner-local regression **112/112** predates this increment. Expected payment test count **113**, conditional on execution.
- P0-04 remains **BLOCKED**: this deliberately cannot return successful reversal confirmation. Next safe increment is DB-owned atomic reversal-attempt/compensation state with authenticated original route and once-only semantics under concurrency and restart. Then test success/failure/UNKNOWN, not before.


## TC-09-013 local 113-test verification — 17 November 2026 14:13:45 SAST

Operator pasted the local Maven reactor result after the fail-closed reversal ingress and TCP/PostgreSQL regression commits (`044d06f`, `8aa36e0`):

- `payment-integration-service`: **113 tests, 0 failures, 0 errors, 0 skipped**.
- `fraud-common`, `transaction-service`, `payment-integration-service`: **SUCCESS**; Maven reactor **BUILD SUCCESS**.
- Elapsed: **02:17 min**; finished `2026-11-17T14:13:45+02:00`.
- **Classification: OPERATOR OBSERVED LOCAL PASS.** Operator excerpt omitted exact HEAD SHA and a matching GitHub Actions workflow/job ID; the report confirms the Maven summary, not a production deployment or independent CI certification.
- **Coverage boundary:** the added regression exercises repeated framed `0420` / correlated `0430/91`, confirms committed `reversal=PENDING` is not mutated, and guards against extra synthetic fraud/issuer calls in an isolated integration fixture. The code deliberately does not acknowledge successful reversal. Durable reversal attempt ownership, compensation state/once-only semantics, authoritative reconciliation, genuine process termination/restart, and Spec 10 security remain incomplete. TC-09-013 **PARTIAL**.


## LIFE-09-07 reversal-attempt registration — source committed, build pending

- Added review-only `payment_reversal_attempt` table and atomic JDBC registration for one synthetic reversal attempt per original approved/failed-dispense payment. Matching replays reuse the attempt token. Conflicting original identity, fingerprint, DE90 or independently trusted institution IDs fail closed.
- Enhanced existing PostgreSQL/TCP test with concurrent and repeated registration assertions, but repository registration is currently separate from the `0420` listener flow. The wire response remains `0430/91` and no simulated compensation is performed or confirmed.
- **TESTS NOT YET RUN against these commits.** Previous operator local pass 113/113 predates new repository/schema changes. Require exact-source CI/local Maven and explicitly verify PostgreSQL DDL and concurrency cases.
- P0-04 not closed: listener integration, atomic attempt+business transition boundary, authoritative CONFIRMED/UNKNOWN reconciliation, restart, trusted channel admission and production migration remain to implement.


## 17 November 2026 14:31 SAST — LIFE-09-07 local Maven PASS

- Following the prior testCompile failure and correction at `f9014ec`, the operator reported a successful Maven reactor: `payment-integration-service` **113 tests, 0 failures, 0 errors, 0 skips**; all four selected reactor modules SUCCESS, **BUILD SUCCESS** (total 03:15; finished `2026-11-17T14:31:06+02:00`).
- This is **OPERATOR-OBSERVED LOCAL PASS**. The pasted summary did not include the exact checkout SHA or a GitHub CI job ID; avoid labeling the release candidate independently CI VERIFIED.
- The new PostgreSQL reversal-attempt registration and concurrency/replay assertions are in the passing test suite. **No change to P0-04 closure:** the new repository is not called by the live `0420` listener; its `0430/91` response indicates unresolved reversal and does not execute or confirm synthetic compensation. Still require live path wiring, trusted route/provenance, consistent committed state, duplicate-safe effect boundary, authoritative reconciliation, restart and migration evidence.


## TC-09-013 P0-04 — live loopback reversal-attempt registration increment (verification pending)

- Reversal-enabled TCP listener now calls the existing atomic JDBC once-only attempt repository for valid original-route/de90/trusted-institution correlates and returns unresolved `0430/91`. Runtime local server opts in; legacy listener constructor remains inspection-only. TCP integration regression now proves first attempt originates from ingress, not a separate test-only direct repository registration.
- **UNVERIFIED new source:** complete `mvn -pl payment-integration-service -am test -B --no-transfer-progress` on current branch after these commits; expected 113 payment tests if all execute. Prior 113 PASS applies to previous source only.
- Local payment DB needs reviewed table creation/migration `payment_reversal_attempt`; do not assume running existing Compose PostgreSQL has automatically acquired new review DDL. Check privileges/backup and migration plan before applying outside disposable local demo.
- **P0-04 remains OPEN**: no authoritative CONFIRMED compensation action, no registered→UNKNOWN recovery protocol, no durable source-of-truth status reconciliation, no authenticated financial peer and no crash/restart proof. Exact-head CI, runtime DB migration, final rollout and Spec 10 checks remain outstanding.


## 17 Nov 2026 14:40:58 SAST — live 0420 attempt registration local suite PASS

- Operator reported full Maven reactor **BUILD SUCCESS** after wiring `0420` into `JdbcPaymentReversalAttemptRepository`: payment module **113 tests / 0 failures / 0 errors / 0 skips**, 03:18 min elapsed. **OPERATOR-OBSERVED LOCAL PASS**; not exact-head independently confirmed GitHub CI, since the pasted summary has no git SHA, run ID or job ID.
- This verifies the test-suite baseline of TCP-to-PostgreSQL durable attempt creation/replay, without treating `0430/91` as completed reversal. The local preexisting PostgreSQL schema update, genuine service crash/restart, authoritative outcome and atomic once-only compensation are not yet evidenced.
- **REL-P0-04 remains BLOCKED / TC-09-013 PARTIAL.** Next is source-of-truth synthetic compensation outcome and recovery design, with no automatic resend or false approval on UNKNOWN.


## P0-04 — token-fenced reversal uncertainty (implementation committed; verification pending)

- Committed atomic, token-fenced reversal `PENDING→UNKNOWN` recovery in the payment-owned attempt repository; both ledger and lifecycle statuses update in a single PostgreSQL transaction. Exact same-token repeat is idempotent; stale token, malformed state or attempted generic `CONFIRMED` bypass fail closed.
- Existing real TCP/PostgreSQL reversal test expanded; **not yet executed on current branch**. Last successful operator run was **113/113 at 14:40:58 SAST** on an older commit.
- This increment deliberately retains `0430/91` on the wire and no compensation or external financial effect. It does not supply authoritative confirmation, reconciliation process, automated retry rights, process crash proof or migration. **REL-P0-04 BLOCKED / TC-09-013 OPEN/PARTIAL.**


## 17 November 2026 14:49:32 SAST — token-fenced reversal UNKNOWN recovery local PASS

- Operator-reported Maven: `payment-integration-service` **113 tests, 0 failures, 0 errors, 0 skips**, selected reactor **BUILD SUCCESS** in **03:16**. This follows the atomic PENDING→UNKNOWN recovery and generic CONFIRMED bypass fencing increment.
- Classification: **OPERATOR-OBSERVED LOCAL PASS** only. Exact local HEAD SHA and GitHub Java workflow/run/job are not captured in this excerpt.
- This confirms automated regression status of recovery state consistency, NOT an authoritative source-of-truth reversal outcome or executed synthetic compensation. Existing `0430/91` remains fail-closed and release P0-04 remains **BLOCKED** until outcome authenticity, durable confirmation, restart/reconciliation and schema rollout checks pass.


## P0-04 — verified synthetic fixture reversal outcome (unverified increment)

- New signed synthetic fixture observation and one-per-attempt outcome evidence table; reconciler transactionally writes durable outcome and payment lifecycle only after a configured-key HMAC verifier returns a validated observation matching the exact attempt, original request fingerprint and DE90. Conflicts fail closed; exact signed replay is read-only.
- PostgreSQL test for signature tampering/key mismatch, original attempt mismatch, UNKNOWN→CONFIRMED and conflicting outcomes was added. **NEW SOURCE/TEST NOT YET EXECUTED**; expected payment-module count **114**. Last operator-observed payment suite **113/113** predates this increment.
- **REL-P0-04 remains BLOCKED** for genuine process crash/restart, trusted real issuer/processor inquiry, proof of once-only external effect, audited secret/key lifecycle and local DB migration. TCP remains `0430/91`. An HMAC fixture does not demonstrate real settlement or physical cash compensation.


## 17 Nov 2026 15:01:34 SAST — signed synthetic reversal reconciliation local PASS

- Operator-reported complete Maven reactor **BUILD SUCCESS** with `payment-integration-service` **114 tests, 0 failures, 0 errors, 0 skipped**; 03:18 min. The new signed synthetic fixture reconciliation and once-only evidence receipt regressions are included in the locally passing suite.
- Classification: **OPERATOR-OBSERVED LOCAL PASS**; exact checkout HEAD and GitHub Actions job not supplied in summary.
- **REL-P0-04 remains BLOCKED**: an HMAC-authenticated local synthetic fixture is not real processor/issuer posting evidence. Need genuine process crash/restart recovery, authoritative outcome source, proved once-only synthetic effect where in-scope, migration/operational verification and safe acknowledgement policy. Live wire still `0430/91`.


## 17 November 2026 15:01:34 SAST — signed synthetic reversal reconciliation local suite PASS

- Operator reported `payment-integration-service` **114 tests, 0 failures, 0 errors, 0 skips**. All selected Maven reactor modules **SUCCESS**, full **BUILD SUCCESS** in **03:18 min**.
- **OPERATOR-OBSERVED LOCAL PASS**, not exact-checkout or independently verified GitHub Actions run. This replaces the earlier verification-pending flag for the new signed-fixture reconciliation regression.
- The HMAC-signed synthetic fixture and atomic evidence/payment/attempt update now have passing regression coverage, but are **not evidence of real issuer compensation**. The reversal listener still replies `0430/91`. Genuine restart/reconciliation, independently sourced outcome, once-only simulated effect, local schema rollout, Spec 10 and final exact-head CI remain pending; **REL-P0-04 remains BLOCKED**.


## 17 November — focused reversal JVM crash/restart acceptance test (verification pending)

- Test-only multi-process acceptance added: first child JVM commits failed-dispense PENDING reversal attempt; parent force-kills JVM after marker; a NEW JVM reopens same disposable PostgreSQL, validates identity/token, refuses new attempt, reconciles synthetic signed fixture UNKNOWN→CONFIRMED once, and parent verifies a single durable outcome receipt.
- **Source committed, test NOT RUN:** `50b2ad8`, `8d3fbc1`; expected payment tests **115**. Previous operator 114/114 PASS predates this work. Require `mvn -pl payment-integration-service -am test -B --no-transfer-progress` and capture full summary.
- This proves survival of a committed intent through process termination only if the test passes; it does NOT prove actual cash/issuer reversal, crash during an external effect, or production reconciliation service. P0-04 still conditional on explicit synthetic-demo scope, schema review/rollout, security and final release checks.


## 17 November 2026 15:13:32 SAST — focused TC-09-013 JVM restart local PASS

- Operator reported `payment-integration-service` **115 tests, 0 failures/errors/skips**, all four selected Maven reactor modules SUCCESS, **BUILD SUCCESS** (03:24 elapsed) after the genuine child JVM force-kill/restart test was added.
- **OPERATOR-OBSERVED LOCAL PASS**; exact local commit SHA and independent GitHub Java workflow/job still not confirmed from the pasted output.
- Synthetic acceptance exercised: committed PENDING attempt survives child JVM termination; another JVM restores same original payment and reversal token; duplicate registration does not create another attempt; HMAC-verified test fixture permits one atomic UNKNOWN→CONFIRMED transition with one durable evidence receipt.
- **Scope boundary / release decision:** for a clearly labeled synthetic demonstration, count the focused restart acceptance as locally passed and **avoid further TC-09-013 feature expansion**. Real issuer reversal/compensation, failures while an external side effect is in flight and live 0430/00 are not implemented and must not be claimed. REL-P0-04 remains NOT REAL-PRODUCTION-COMPLETE, but synthetic release scope can be accepted with this explicit limitation.
- Remaining synthetic-demo GO gates: minimum Spec 10 redaction/secret handling, reviewed local payment DB schema/migration + reproducible restart/cleanup, final exact-head Java CI and evidence bundle, security/fail-closed checks, and documented deployment/rollback. Overall release assessment still **AMBER**.


## Spec 10 synthetic-demo minimum log boundary — source committed, verification pending

- Added focused `AuthenticatedAtmFraudHttpClientTest.sec10UntrustedHttpErrorBodyDoesNotAppearInOperationalLog` to assert test-only HTTP authentication and synthetic customer/account markers, remote failure-body marker and synthetic RRN are absent from Java fraud-client logs on HTTP 503. The test still expects an allowlisted UNAVAILABLE status for diagnosability.
- Added security boundary inventory to `docs/specs/10-sensitive-data-protection-and-obfuscation.md` covering synthetic ISO field allowlist, HTTP credential transport, PostgreSQL minimization and ATM telemetry; clearly distinguishes wider Kafka/outbox/service/CI security verification as unreviewed.
- Commits `5c1989f`, `6d94ad9`. **NOT YET TESTED**. Existing operator 115/115 payment tests predate this new test; target **116** if Maven executes all tests.
- After test pass, next synthetic release gates: local secrets exposure scan without printing values, operator DB schema version verification/migration, clean runtime smoke, final exact-head CI and release evidence. Do not infer enterprise-wide compliance from the narrow log test.


## 17 November 2026 15:26:58 SAST — focused Spec 10 HTTP error logging gate PASS

- Operator-reported local Maven reactor `payment-integration-service` **116/116 tests passing, zero failures/errors/skips**, all selected modules SUCCESS, **BUILD SUCCESS**, elapsed 03:25.
- New Spec 10 synthetic HTTP error-path log sentinel regression now locally PASS; evidence status **OPERATOR-OBSERVED LOCAL PASS**, not independently certified exact-head CI. No whole-system data protection or compliance claim.
- Shift synthetic-demo release effort to secrets handling / environment validation, the existing PostgreSQL payment schema compatibility gate, reproducible runtime startup/restart/cleanup and final exact-head CI. Spec 09 full real-financial compensation remains outside the synthetic demo scope.


## Existing local payment DB — 17 November schema discovery (operator verified)

- Operator ran read-only `to_regclass` checks on the existing persistent `payment_demo` database and returned `t|f|f|t`: `payment_lifecycle` and `payment_original_routing` EXIST; `payment_reversal_attempt` and `payment_reversal_outcome_evidence` are MISSING.
- The 116-test local Maven green suite used disposable fresh Testcontainers databases; it does not prove the existing local database has the new schema.
- Added explicit non-destructive SQL migration `docs/sql/migrations/2026-11-17-synthetic-reversal-tables.sql` (commit `d654b2e`). It refuses partially applied state, uses one PostgreSQL transaction and does not drop, truncate or rewrite existing payment tables. **MIGRATION NOT EXECUTED** by assistant. Operator must review and execute against intended local synthetic database; capture table verification `t|t|t|t` and live runtime smoke before closing runtime readiness.


## 17 November — existing-payment-schema fail-closed startup guard (source committed, tests pending)

- Operator's most recent observed state was `t|f|f|t`, where `payment_reversal_attempt` and `payment_reversal_outcome_evidence` are absent. A reviewed non-destructive migration was committed at `d654b2e`, but **has not been operator-confirmed as applied**.
- Added `SyntheticPaymentSchemaReadiness.verify(connection)` (commit `2b5e790`): read-only JDBC metadata gate for required tables and columns across payment lifecycle, recovery work, original routing, reversal attempts and signed outcome receipts. The owned `SyntheticAtmLocalServerMain` now refuses to bind the TCP listener if the database lacks these objects (commit `e1af70f`). Credentials and raw database error content are not included in the explicit readiness exception.
- Added disposable Testcontainers regression `releaseSchemaReadinessRejectsMissingReversalTablesAndAcceptsCompleteSchema` (commit `1a62658`) to verify complete-schema pass and missing-reversal-table fail-closed behavior. **UNVERIFIED:** target payment-module count **117** (prior 116 + 1). Latest operator 116/116 pass predates these changes.
- After migration is applied and latest tests pass, run local listener startup/cleanup and exact-head CI. Presence of table/column names alone does not validate schema constraints, grants, role privileges or data retention policies.


## 17 November 2026 15:43:44 SAST — DB startup schema regression PASS

- Operator reported `mvn -pl payment-integration-service -am test -B --no-transfer-progress` reactor **BUILD SUCCESS**: `payment-integration-service` **117 tests, 0 failures, 0 errors, 0 skips**; all selected reactor modules SUCCESS; elapsed **02:33**, finished `2026-11-17T15:43:44+02:00`.
- **Classification: OPERATOR-OBSERVED LOCAL PASS.** The pasted report does not show exact HEAD SHA, per-test report detail or GitHub Actions workflow run. The new read-only `SyntheticPaymentSchemaReadiness` readiness regression is included in the latest passing suite.
- **Existing persistent payment_demo schema remains unverified since initial `t|f|f|t` observation.** The non-destructive two-table migration is prepared but no operator success output has been provided. Do not claim migrated, ready-to-start, or a successful local payment listener startup until that evidence is supplied.
- Next gate: operator applies reviewed local migration (no volume reset), verifies all four tables `t|t|t|t`, runs local owned ATM smoke with fresh synthetic RRN and records cleanup; then capture exact-head CI and release artifacts.


## 17 November — persistent payment DB schema reinspection (operator PASS: presence/columns)

- Operator re-ran read-only PostgreSQL checks on the existing local `payment_demo` instance after an attempted forward-only migration refused preexisting reversal tables. `to_regclass` now returned **`t|t|t|t`** for `payment_lifecycle`, `payment_reversal_attempt`, `payment_reversal_outcome_evidence`, and `payment_original_routing`.
- Operator queried `information_schema.columns`: `payment_reversal_attempt` has **7 expected columns** and `payment_reversal_outcome_evidence` has **7 expected columns**, all reported `is_nullable=NO`. No schema mutation was performed by the aborted migration; exact time/method of prior table creation is unknown.
- **Evidence classification: OPERATOR-OBSERVED DB TABLE/COLUMN CHECK PASS.** This supersedes the earlier `t|f|f|t` discovery but does **not** verify primary/foreign/unique/check constraints, privilege configuration, table data correctness, live payment JVM startup or TCP behavior.
- **Next:** read-only `pg_constraint` inventory for both reversal tables; then local owned JVM startup and fresh-RRN ATM smoke, with clean shutdown and matching DB outcome. Do **not** rerun the two-table migration against the now-present schema.


## 17 November — follow-up acceptance checklist prepared, external observations pending

- Latest operator evidence: `payment_demo` four-table presence `t|t|t|t`; seven expected NOT NULL columns in each reversal table. No verified `pg_constraint` definition report or new live smoke output yet.
- Added read-only `pg_constraint` inventory and explicit observed runtime smoke/port cleanup procedure to `docs/release/2026-11-20-local-smoke-runbook.md`. This is a runbook-only update, not payment logic.
- At commit `eb8b31c`, GitHub's commit-associated PR workflow query surfaced a successful `Local credential bootstrap checks` workflow; this does **NOT** establish exact-head Java/payment integration CI passing. The draft PR #6 was still OPEN when inspected.
- Remaining gates: compare actual primary/foreign/unique/check constraint definitions; run live one-shot 0200/0210 with a fresh synthetic RRN, verify PostgreSQL outcome and that port 19090 is released; capture a matching exact-head Java CI run; retain the synthetic-only scope and unresolved `0430/91` limitation.


## 17 November 2026 15:51:18 SAST — persistent DB constraints and live ATM smoke operator PASS

**Constraint query (operator-provided):** `pg_constraint` against `payment_reversal_attempt` and `payment_reversal_outcome_evidence` returned all **13 expected constraints** (attempt: 1 primary key payment_id, 1 FK to payment_lifecycle, 1 unique attempt_token, 3 CHECKs on DE90/fingerprint/status; evidence: 1 primary key payment_id, 2 FKs to attempt payment_id/token, 1 unique source_reference, 3 CHECKs on MAC/outcome/source_reference). Definitions matched the review schema in `docs/sql/09-payment-lifecycle-postgresql.sql`. This completes read-only four-table presence/column and the two reversal-table constraint inspection; the exact DB creation mechanism remains unknown. No migration reapplication is needed.

**Live owned ATM smoke (operator-provided):** `bash scripts/local-atm.sh run SYN000000909 00` reported SYSTEM credential accepted by live ATM V2 endpoint HTTP 200; synthetic listener ready; `mode=SEPARATE_ATM_RUNTIME response=00 persistedAuthorization=APPROVED persistedIssuerCode=00 sourceFraudVerification=REQUIRES_SERVICE_TRACE`; Maven `BUILD SUCCESS`, completed **2026-11-17T15:51:18+02:00**. This verifies positive local authorization and durable PostgreSQL approval for a fresh synthetic RRN. Private runtime log reference: `.local/atm-runtime.pUBB0XiA.log` (do not commit its contents or credentials).

**Evidence classification: OPERATOR-OBSERVED LOCAL PASS for reviewed constraints + live synthetic 0200/0210 approval.** The smoke output expressly flags **REQUIRES_SERVICE_TRACE**; same-UUID fraud-service correlation was not provided. A post-run `ss -ltnp '( sport = :19090 )'` cleanup check has not been provided. This output also does **not** demonstrate a live 0420/0430 reversal request against the persistent DB, external compensation, exact-head GitHub Java CI, or complete Spec 10.

**Remaining release checks:** confirm fraud-service correlation through sanitized logs, port 19090 shutdown, release checkout SHA, and exact-head Java CI. No unnecessary further Spec 09 feature implementation for the synthetic demo.


## 17 November — runtime shutdown, payment-side fraud correlation, and local revision (operator-verified)

- After the live `SYN000000909` 0200/0210 approval, `ss -ltnp '( sport = :19090 )'` showed **no LISTEN row**. One-shot synthetic ATM listener shutdown/port release = **OPERATOR PASS**.
- Private runtime log (sanitized lines shared) reported `syntheticPaymentMode=AUTHENTICATED_ATM_V2_LOCAL startup=LOOPBACK_ONLY port=19090 paymentReadiness=NOT_PRODUCTION`. Payment client logged `atmFraudAssessment=REQUEST` then `atmFraudAssessment=APPROVED` with the **same correlation UUID** `c4749626-e183-4270-8f00-c8d819ef7498`. This proves matched payment-side request/decision logging; **fraud-service-side matching UUID is still NOT provided** and must not be marked independently reconciled.
- Operator captured local `git rev-parse HEAD` = `192532a7411ed7fa62249f3f75649433973b0e07` for the observed local verification. `git status --short` displayed untracked `.venv/`, `node_modules/`, `package-lock.json` and `package.json`. **Do not assume these belong in release or delete them without owner review**. No tracked dirty file was shown.
- GitHub commit-associated workflow check for the stated local SHA surfaced one successful `Local credential bootstrap checks` run (ID `44095841788`), **not a Java payment test CI run**. Full Java CI for exact local commit not independently established. Documentation commits subsequent to local SHA do not retroactively establish that a newer checkout was tested.
- Status: synthetic local authorization, persisted result, reversal DB constraints, listener port cleanup, payment-side assessment correlation PASS. Pending: fraud-service matching UUID, exact-SHA Java CI, final local runtime/rollback evidence, explicit synthetic-only GO/NO-GO signoff.


## 17 November 2026 15:51:18 SAST — cross-service ATM V2 trace correlation PASS

- Operator queried fraud-service container logs using the correlation UUID from the successful separate-JVM ATM payment smoke `SYN000000909`. Fraud-service emitted `atmFraudAssessment=APPROVED correlationId=c4749626-e183-4270-8f00-c8d819ef7498 policyVersion=ATM-V1` at `2026-11-17T13:51:18.699611553Z`, matching the earlier payment-integration-client `REQUEST` and `APPROVED` UUID exactly.
- Fraud log metadata: `clientName=payment-gateway`, `service=fraud-service`, `logger_name=com.fraudengine.authorization.AtmRuleAssessmentController`, `traceId=3b93834a636985717e2527716b7bae39`, `spanId=317a5d1e8f214755`. This is **OPERATOR-VERIFIED CROSS-SERVICE CORRELATION PASS** for one synthetic approved payment, not proof of general distributed trace propagation or production identity assurances.
- Combined evidence: SYSTEM credential accepted HTTP 200; live synthetic ATM 0200/0210 approved `response=00`; PostgreSQL persisted `APPROVED`/`00`; matching fraud-service ATM-V1 `APPROVED` correlation; listener port 19090 released. All **operator-observed local PASSED**. No need to repeat this particular successful RRN.
- Still pending: exact release-head Java/payment CI run and job status, final release documentation/rollback and synthetic-only GO/NO-GO approval. 117/117 local Maven payment tests are operator-reported; newer documentation commits are not covered by that exact prior local checkout SHA. No real payment, cash or issuer compensation claim.


## 17 November — GitHub Java CI verification recovered (PASS on latest application code)

- Inspected PR #6 branch-push CI pointer and GitHub Actions run [#752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364) / run ID `44094738364`, associated in the PR comment with source commit `1a626587525467d82a02eb63f02eefaa65c3e11e`.
- Independently fetched job status and steps for job `134078862529`: **`Build, Test & Coverage` SUCCESS**, including **`Build, test and enforce coverage` SUCCESS**, setup Java 25 SUCCESS, Surefire XML upload SUCCESS, JaCoCo artifact upload SUCCESS. `Detect changed areas` SUCCESS. Frontend/Terraform jobs SKIPPED by selective CI (not treated as passed).
- GitHub comparison from `1a626587525467d82a02eb63f02eefaa65c3e11e` to documentation commit `0229c870dac0754ca7c4e68713409ca7ad61af2b` reports 10 commits ahead and **only two changed files**: `docs/release/2026-11-20-local-smoke-runbook.md` and `docs/release/2026-11-20-release-blockers.md`. Thus the Java CI ran on the **latest Java/application code** at the comparison point; it is not literal exact-documentation-head CI.
- Distinct evidence: operator-observed local Maven **117/117** payment tests passing; successful live local ATM V2 + PostgreSQL + fraud trace and port cleanup; above independently inspected Java CI green. No new code modification was needed.
- **Release decision still conditional:** PR #6 remained OPEN/DRAFT at latest inspection; exact release revision and selective scopes must be disclosed, and opt-in `Payment Demo Smoke (Compose)` GitHub Actions run was not independently verified here. Keep synthetic-only limitations (no actual issuer reversal/cash/real finance). Do not mark an unconditional GO or merge PR without signoff.


## 17 November 2026 — independently verified Payment Demo Smoke (Compose) GitHub Actions SUCCESS

- Screenshot and GitHub job inspection confirm workflow **Payment Demo Smoke (Compose)** [run #45, run ID `44094738324`](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738324) marked **SUCCESS**, triggered by branch push for payment integration startup guard commit `1a626587525467d82a02eb63f02eefaa65c3e11e` (short `1a62658`), runtime ~4m25s.
- Connector independently fetched job `134078786153`, **Containerized PostgreSQL + ISO payment smoke** SUCCESS. Individual steps SUCCESS: generate isolated CI-only DB credential; validate Compose config; start isolated PostgreSQL; password-authenticated PostgreSQL TCP probe; build disposable Java smoke image; APPROVED `0210/00` persisted; replay of identical identity with changed fixture decision; BLOCKED `0210/05` persisted; UNAVAILABLE `0210/91` unresolved; non-destructive container stop. The failure-status diagnostic step was appropriately SKIPPED.
- The workflow page displayed a **Node.js 20 actions runtime deprecation warning for checkout@v4** and an **Ubuntu latest runner image migration notice**. Neither prevented successful CI. Track maintenance, not a synthetic-demo P0 failure.
- The latest application code from commit `1a62658` was also covered by the previously confirmed `Build, Test & Coverage` job SUCCESS in [CI run #752](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44094738364); all following branch commits reviewed through `0229c87` changed only release documentation. No claim of literal CI against subsequent documentation-only head.
- **Synthetic acceptance summary:** 117/117 local payment tests operator PASS; GitHub Java CI PASS; containerized Compose smoke PASS; persistent DB schema/constraints operator PASS; live local fraud-service ATM V2 authorization, cross-service UUID and shutdown operator PASS. Real issuer compensation/physical dispense, external outcome authenticity and whole-system security certification remain OUT OF SCOPE.
- **Promotion decision:** TECHNICAL DEMO GATES PASSED within agreed synthetic scope; final PR review, human GO/NO-GO approval, exact release commit identification, rollback notes and any policy checks still pending. PR #6 remains draft unless explicitly transitioned.


## Fraud Detection Readiness Audit resumed — 17 November 2026 evening

- Source audit committed in `docs/release/2026-11-17-fraud-detection-readiness-audit.md` (`1f8cf96`): nine implemented general fraud rules with named unit tests, weighted general decisions versus narrow ATM-V1 any-trigger blocks, proposal/maker-checker controls, Redis-neutral degradation and targeted Spec 10 fraud-service logging risks.
- Focused ATM policy boundary test added in `AtmRuleAssessmentServiceTest` (`df9d2d9`), exercising **real** amount/time/country rule instances with a mocked config provider and checking 100.00 ZAR approval / 100.01 ZAR block. This is **PENDING Maven/CI verification**, not live end-to-end high-value evidence; no new payment or reversal code changed.
- Highest priority after confirmation: targeted fraud-service logging security negatives, current rule-configuration and role evidence; consolidate release docs; avoid expanding payment scope.


## 17 November 2026 evening — ATM V2 fraud-policy targeted regression local PASS

- Operator's `AtmRuleAssessmentServiceTest` targeted Maven run passed **6/6** (0 failures/errors/skips); fraud-service and all selected reactor modules SUCCESS; completed `2026-11-17T19:30:39+02:00`. The new exception-sentinel fail-closed scenario is covered by this suite.
- JaCoCo warned about stale or mismatched execution data for three fraud-service classes; **do not claim this targeted run satisfies clean full-project coverage**. Recommend later clean verify in controlled local/CI environment, without deleting DB volumes or changing working services.
- CI [#754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696) was still running in the Java job when checked; no CI PASS yet. ATM V2 policy scope unchanged; shared scoring/evaluation services left untouched.


## CI #754 — ATM-specific fraud-service Java quality gate SUCCESS

- Independently confirmed GitHub [CI #754](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44137562696), run ID `44137562696`, for code SHA `61447ad8cba29cf76b6717cd46828dac027ee345`. `Build, Test & Coverage` and `Detect changed areas` both **SUCCESS**; unrelated Terraform/frontend jobs **SKIPPED**.
- ATM V2 rule-error suppression regression now has operator local 6/6 PASS and GitHub Java CI PASS. JaCoCo stale execution-data warning in the prior targeted local Maven test is not evidence that the GitHub coverage job failed; it requires a separate clean local coverage report if presenting that local report.
- Further audit remains limited to actual ATM endpoint/controller security; no broader general fraud/merchant scope expansion.


## 17 November evening — ATM V2 controller CI #755 SUCCESS

- [CI #755](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44140445583), code commit `352469ca7da0b97901837e0b6e31615296fc5cc6`: Java `Build, Test & Coverage` SUCCESS. Java job `134241615788` had Maven build/test/coverage, Surefire/JaCoCo artifact upload and Pact verification SUCCESS.
- This verifies automated ATM V2 API-key/role, malformed-input and correlation-logging regression at commit `352469c`. New test file has six methods; no independent standalone count from CI logs is claimed.
- Frontend and Terraform selective jobs SKIPPED. The live payment↔fraud positive and blocked scenarios remain separately operator-verified, not established by MockMvc tests alone.
- Next administrative priority: reconcile outdated implementation-status snapshots with released synthetic ATM/Spec 09 behavior; final documentation review, immutable release revision, PR #6 owner approval.
