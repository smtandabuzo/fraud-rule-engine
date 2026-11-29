# OA-02 — Payment JVM Prometheus scrape and Grafana acceptance

**State: HOSTED AND OPERATOR-LOCAL FUNCTIONAL ACCEPTANCE VERIFIED; RUNTIME CLEANUP AND LATEST ARTIFACT INSPECTION VERIFIED; FINAL REVIEW OPEN.** Separate from README/release PR #136 and independent of the previously closed OA-01A/OA-01B process-local instrumentation.

## Scope and architecture

The **host JVM** runs the existing Java ISO listener and a second, opt-in **metrics-only** HTTP endpoint. Both share the same Micrometer Prometheus registry; no payment lifecycle/ISO/authority protocol or durable PostgreSQL evidence semantics change. The default is **metrics disabled**. Binding to wildcard/public addresses is rejected.

| Runtime | Purpose | Exposure |
| --- | --- | --- |
| Java ISO listener | Synthetic ISO requests; existing loopback-only 19090 | Always localhost-only |
| Payment metrics exporter | HTTP `GET /metrics` on 19092 | Opt-in; explicit loopback/private bind only |
| Root Prometheus | Existing fraud-service metrics plus opt-in payment scrape | Separate `payment-integration` target only with overlay |
| Grafana | Existing fraud dashboard plus dedicated *Synthetic Payment Lifecycle (OA-02)* dashboard | Same existing Compose provisioned datasource |
| PostgreSQL | Authoritative payment state and recovery evidence | **Not** replaced by counters |

**Critical distinction:** `atm_fraud_preflight_total` measures fraud evaluation; `payment_iso_responses_total` measures a successful synthetic ISO response write classification. Neither alone is issuer settlement, ATM cash dispense, delivery to the remote client, unique reversal effects, or PostgreSQL reconciliation truth. A process death resets metrics. Authority receipt parsing alone is not Ed25519 signature verification.

## Safe, reproducible Linux/Docker operator path

Use **only** the existing local root Compose network `10.89.0.0/24`. Discover its actual gateway from the running root Compose network and use that *same* private IP for the host exporter and the opt-in Prometheus host mapping. The procedure is Linux/Docker-specific and is not an arbitrary Docker Desktop/Podman or production configuration; stop if the gateway is not reachable. Do not use retained database cleanup, schema-reset scripts or `docker compose down -v`.

1. Follow [README Getting started](../../README.md#getting-started) first. Ensure the fraud service, initialized payment-demo database, read-only history API and authenticated React frontend are healthy, and that `.local/atm-secrets.env` remains private. Discover the single private gateway on the **running fraud-service container** using the bundled read-only helper; no hard-coded gateway or `docker network inspect` guessing:

   ```bash
   export PAYMENT_METRICS_HOST_GATEWAY="$(bash scripts/oa02-payment-metrics-check.sh gateway)"
   printf 'Verified private bridge gateway: %s\\n' "$PAYMENT_METRICS_HOST_GATEWAY"
   ```

   Stop if the helper cannot find exactly one private gateway. Run the following commands from the project root. Both terminals must use the **same verified** `PAYMENT_METRICS_HOST_GATEWAY`. The helper never changes a database, credentials, or Compose service.

2. Start a **persistent** host payment JVM with its existing secrets and fraud adapter (terminal A). This preserves the current opt-in, fail-closed ATM configuration. The exporter binds a specific local bridge IP, **not** `0.0.0.0`:

   ```bash
   SYNTHETIC_PAYMENT_METRICS_ENABLED=true \
   SYNTHETIC_PAYMENT_METRICS_BIND_ADDRESS="$PAYMENT_METRICS_HOST_GATEWAY" \
   SYNTHETIC_PAYMENT_METRICS_PORT=19092 \
     bash scripts/local-atm.sh start
   ```

   The startup line must report `metrics=OPT_IN_PRIVATE`. For a loopback-only exporter self-check without Docker scraping, use `SYNTHETIC_PAYMENT_METRICS_BIND_ADDRESS=127.0.0.1`; that address is **not** reachable from normal Compose Prometheus containers.

3. In a second terminal, enable the **opt-in payment scrape**. This keeps the original fraud-service scrape and persistent Prometheus data:

   ```bash
   export PAYMENT_METRICS_HOST_GATEWAY="$(bash scripts/oa02-payment-metrics-check.sh gateway)"
   docker compose -f docker-compose.yml -f docker-compose.payment-metrics.yml \
     up -d --no-deps prometheus grafana
   curl -fsS --get http://localhost:9090/api/v1/query \
     --data-urlencode 'query=up{job="payment-integration"}'
   ```

   Require `status=success` and value `1` for the payment job. If the process has not started, returns `0`, or is unreachable, diagnose the bind address/bridge; do not infer successful payment processing or silently switch to `0.0.0.0`. After running a **fresh** approved `0200` (step 4), execute `bash scripts/oa02-payment-metrics-check.sh check` to assert `up=1`, a positive real payment sample, and preservation of the fraud-service scrape target.

4. With the **same persistent listener** running, submit distinct 12-character RRNs using the existing real fraud adapter:

   ```bash
   bash scripts/local-atm.sh verify
   RRN="OA$(date +%s)"
   # Use a new 12-character RRN for every invocation; do not reuse a prior RRN.
   bash scripts/local-atm.sh smoke "$RRN" 00
   bash scripts/local-atm.sh verify-blocked
   # Only if the NG policy fixture is verified, use a fresh RRN with the
   # existing supported blocked scenario procedure in the main README.
   ```

   Do not invoke one-shot `local-atm.sh run` while the persistent listener owns port 19090. That command starts/stops its own JVM and would not yield a stable scrape target.

5. Query actual payment metrics **after multiple scrape intervals**:

   ```bash
   curl -fsS --get http://localhost:9090/api/v1/query \
     --data-urlencode 'query=payment_iso_requests_total{job="payment-integration",mti="0200"}'
   curl -fsS --get http://localhost:9090/api/v1/query \
     --data-urlencode 'query=payment_iso_responses_total{job="payment-integration",mti="0200",response_code="00"}'
   ```

   Open Grafana at `http://localhost:3000`, select the provisioned *Synthetic Payment Lifecycle (OA-02)* dashboard and check **payment scrape health, ISO request/response rate, processing p95, authority observations, reconciliation, replays and failures**. Sparse one-shot traffic can appear as `No data` until enough samples are scraped; `No data` is not a count of zero.

6. For the **confirmed** reversal and **React** path, execute the separately documented [isolated hosted REV-UI acceptance workflow](spec09-synthetic-reversal-recovery-walkthrough.md#7-confirmed-reversal-and-react-verification). That hosted workflow has its **own disposable payment JVM/DB**. It does **not** feed the operator-local Grafana dashboard above. Do not manufacture a CONFIRMED reversal in PostgreSQL to populate metrics. A same-run hosted confirmed-reversal → PostgreSQL → Prometheus/Grafana → React demonstration is now verified in [CI #46124386289](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46124386289), but it is **separate from operator-local Grafana**; do not conflate the two.


## Operator-local outage and restart acceptance (bounded, no database cleanup)

This optional operator-local drill must not be confused with the **independently verified disposable** test of the same transition. Its purpose is to reproduce the `up=1 → up=0 → up=1` behaviour without touching the retained database or creating a synthetic financial reversal.

1. From the running setup above, execute `bash scripts/oa02-payment-metrics-check.sh check` only **after** a fresh `0200` smoke request and two 5-second scrapes. It requires the payment and fraud targets to be up and real payment traffic recorded. Save the printed observations as operator notes; do not commit local secrets or raw environment files.
2. Stop **only the payment JVM you started in terminal A** using Ctrl-C; leave Compose Prometheus, Grafana, PostgreSQL, and the retained assessor data running. After at least two scrape intervals, run `bash scripts/oa02-payment-metrics-check.sh offline`. It must report payment `up=0`. This means **no scrape**, not zero payments and not a completed reversal. It must not be replaced with an assertion that historical meter data disappeared.
3. Restart only that opt-in payment JVM with the same verified private gateway using step 2. Wait for payment target `up=1`; issue a **new 12-character RRN**, then run `bash scripts/oa02-payment-metrics-check.sh check`. Never reuse the old payment RRN to manufacture new transaction effects. After a real JVM restart, counters belong to a **new process registry**: compare a new scrape with its own fresh request activity, not a historical lifetime payment total.
4. If Grafana shows `No data` for a sparse p95 window, record that literally; a missing timeseries is not a zero latency observation. The backend/SQL record is authoritative for payment completion, while these metrics reflect process-local observations.

**Automated isolation:** `PaymentPrometheusScrapeIntegrationTest.exporterOutageAndFreshJvmRegistryDoNotMasqueradeAsContinuingPayments` runs a throwaway local Prometheus container and private loopback exporter, verifies missing-exporter `up=0`, live `up=1`, transition to `up=0`, then a fresh registry at the original port with a reset request counter. It never uses the assessor PostgreSQL instance or credentials. The operator-local drill is **not** proven to have been executed on a separate assessor workstation by this CI test; the separate operator evidence is recorded below.

## Same-run REV-UI + PostgreSQL + Prometheus + Grafana (hosted acceptance)

The [Real Playwright E2E workflow](../../.github/workflows/playwright-real-integration.yml) now adds a **bounded, opt-in OA-02 monitoring step** to its existing isolated `REVERSAL_UI_DEMO` test. On its fresh GitHub-hosted Linux runner it:

1. Starts the original fraud/Keycloak/history API/React services and the **same disposable payment PostgreSQL database** used by the original approved ISO request. It also starts the opt-in Prometheus scrape and Grafana provisioning on the existing private root Compose bridge.
2. Enables `REVERSAL_UI_METRICS_ENABLED=true` **only** for the existing `confirmedReversalForHostedReactDemo` test. That test uses the **same PrometheusMeterRegistry for its real correlated ISO `0420/0430` and signed independent-authority processing**. A private HTTP exporter remains alive while Prometheus scrapes; it is closed when the test ends.
3. Runs the original signed authority/lost-acknowledgement/replay assertions against the **same payment ID** and verifies one committed synthetic authority effect and one local receipt/evidence pair in PostgreSQL, with no terminal lifecycle-version drift.
4. Queries the **actual Prometheus HTTP API** for the `payment-integration` scrape target, reversal advice, successful response write observations, authority submission, reconciliation and replay. It fails unless all required series and bounded values are observed. The payment ID / RRN are **not metric labels**.
5. Checks the **existing authenticated React REV-UI test** against the same payment history database. It verifies original APPROVED, dispense FAILED, reversal CONFIRMED and retained original fraud evidence.
6. Checks the eight-panel Grafana dashboard via its authenticated API and verifies a real datasource proxy query returning a stored `payment_reconciliation_total` sample from this run. Dashboard provisioning alone is insufficient.
7. Publishes the same-run `confirmed-reversal-evidence` artifact: `backend.txt`, `original-approved.png`, `confirmed-row.png`, `confirmed-details.png`, `oa02-payment-observability.json`, `oa02-grafana.txt` and authentic `oa02-grafana-dashboard.png`. Record the run URL and exact workflow checkout SHA when reviewing.

**Correlation scope:** The synthetic RRN/payment UUID is shared by the backend SQL assertions and React screenshots and is present in the bounded evidence JSON. Micrometer counters are **process-wide**, not transaction-ID-labelled. The evidence establishes that this *isolated run* submitted the synthetic reversal and scraped the resulting aggregate metric deltas; it does not assert that Prometheus contains per-payment history. PostgreSQL remains authoritative. The active exporter exists only during the JVM test; after shutdown Prometheus may show `up=0`, even though historical samples remain queryable. There is no production AWS/issuer integration or real financial effect.

**Hosted combined acceptance PASSED** on PR #138 head `bfb7f78b5ef8cc8d39a56fcc599cb343ea82521c`: [CI #46124386289](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46124386289) and [artifact #15255532191](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46124386289/artifacts/15255532191). The real screenshot and seven-file artifact have been inspected. Historical checkpoint: operator-local verification was pending at this hosted run; see the subsequent operator-local record below.

### Verified hosted artifact — 28 November 2026

- **Exact PR head:** `bfb7f78b5ef8cc8d39a56fcc599cb343ea82521c`. Workflow checkout recorded `ed9f6b91000a4e2fb07fa467a8b5d69d86753ec9` (the PR merge checkout; not the PR branch tip).
- **All three CI workflows succeeded:** Java/front-end CI [#46124386329](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46124386329), isolated Spec 13 [#46124386286](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46124386286), real Playwright + REV-UI + OA-02 [#46124386289](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46124386289).
- Downloaded and opened `confirmed-reversal-evidence` artifact `15255532191`: seven files present: `backend.txt`, `original-approved.png`, `confirmed-row.png`, `confirmed-details.png`, `oa02-payment-observability.json`, `oa02-grafana.txt`, `oa02-grafana-dashboard.png`.
- **Identity correlation:** synthetic RRN `SYNF2CFA6804`, payment ID `e9d29852-b016-39af-8ceb-7e3acce55ede` match backend, metrics evidence JSON and the original/confirmed React views. Backend reports correlated `0430=00`, stable replay version, one authority effect, one evidence pair.
- **Observed Prometheus values:** reversal requests=3, reversal response writes=3, authority submissions=1, reconciliation=5, replay observations=4, `up=1` and three scraped samples. These are aggregate meter observations, **not payment-ID labels or proof of individual financial settlement**.
- **Grafana:** dashboard browser screenshot displays genuine *Synthetic Payment Lifecycle (OA-02)* with nonempty ISO request/response rate, authority and reconciliation panels; the Grafana datasource returned the expected reconciliation value and positive reversal request rate. **ISO processing p95 is not visibly populated** in the short captured run; do not claim all eight panels contain plotted data.
- **React:** original APPROVED transaction becomes FAILED dispense / CONFIRMED reversal for the same payment, with pre-existing fraud evidence unchanged. Screenshots substantiate UI state; backend assertions provide durable PostgreSQL evidence.
- **Historical remaining gates at this run:** verify the optional operator-local Compose flow and restart/outage/no-data behaviour (subsequently passed; see operator-local record below). The successful screenshot uses an explicit `en-US` browser locale to avoid the hosted runner's invalid `en-US@posix` language tag; it does not bypass authentication or panel rendering.

### Latest-head operator-helper and negative-path reconciliation — 28 November 2026

- **Exact implementation PR head:** `821518805bec13788343b8da52d5c500acf1a357`. The three head-associated workflows completed successfully: [Java/front-end CI #46128267149](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46128267149), [Spec 13 #46128267146](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46128267146), and [real Playwright + REV-UI + OA-02 #46128267170](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46128267170).
- **Negative-path test outcome:** `PaymentPrometheusScrapeIntegrationTest` — **2 run, 0 failures, 0 errors, 0 skipped** (Java CI job `140927723811`); exporter test `PaymentPrometheusEndpointTest` — **2 run, 0 failures, 0 errors, 0 skipped**. The broader Java build contains other skipped tests; therefore **do not claim the complete Maven build had zero skips**.
- **Gateway verification:** Real-service workflow job `140927618973` emitted `OA-02 PASS operator bridge gateway helper verified against running fraud-service`. This executes the actual bundled gateway helper against a **running disposable Compose service**; it is not evidence of execution on the operator's Ubuntu workstation.
- **Same-run live acceptance:** In that workflow, correlated synthetic reversal + SQL and live Prometheus scrape passed; Grafana datasource queries showed reconciliation and positive reversal request rate; authenticated Grafana screenshot capture and React reversal checks all passed. A new `confirmed-reversal-evidence` artifact **#15256847835** was uploaded for that exact head. Artifact metadata: SHA-256 `7bc205a2f4a1eb8d769f9f16b08bad16b40a5d2a0d9595ae746d2f8932f25497`; seven-file content was inspected in an earlier successful run (#15255532191), but **do not assume the new ZIP's contents have been independently re-inspected** based on job success alone.
- **Gate classification:** OA-02-01/02/03/06 **PASS in hosted CI**; OA-02-05 **PASS hosted, pending operator-local**; OA-02-04 **PENDING operator-local private bridge/Compose scrape**; OA-02-07 **automated outage/restart PASS in disposable CI, operator-local outage/restart/no-data observations PENDING**.
- **Historical outstanding independent acceptance (subsequently executed; see below):** On Ubuntu, use the read-only `gateway`, `check`, `offline` script modes and documented two-terminal steps; save sanitized outputs for payment `up=1`, positive fresh ISO sample and fraud target `up=1`, intentional exporter outage `up=0`, and post-restart new-process samples. Observe Grafana No-data literally rather than treating it as zero. At this hosted checkpoint no workstation execution had yet been claimed. Keep issue #137 open and do not mark OA-02 fully accepted solely on CI.
- **Safety:** No assessor DB/schema/volume cleanup, no synthetic reversal manufactured for dashboard population, no production/issuer claims or new application feature scope.

## Recorded acceptance gates

| Gate | Required evidence | Status |
| --- | --- | --- |
| OA-02-01 | Existing OA-01A/01B metric family values appear on **real HTTP** exporter, low-cardinality labels | **PASS — Java CI #46124386329**; exporter test and hosted sample evidence |
| OA-02-02 | Wildcard/public bind rejected, exporter opt-in and shutdown safe | **PASS — Java CI #46124386329** |
| OA-02-03 | Disposable Prometheus container **actually scrapes** HTTP exporter, `up=1` and ISO/reconciliation samples queryable | **PASS — Java CI and hosted CI #46124386289**; recorded `up=1`, reversal requests=3, writes=3, reconciliation=5 |
| OA-02-04 | Opt-in operator Compose overlay scrapes private bridge address and retains fraud target | **PASS operator-local**; private bridge scrape and fraud target verified |
| OA-02-05 | Grafana **real datasource** queries and dashboard render correctly with live synthetic traffic | **PASS in disposable hosted CI #46124386289**, including authentic browser screenshot; **PASS operator-local**, including visible p95 |
| OA-02-06 | Same hosted run correlates original approved ISO, independently signed reversal, SQL evidence, scraped metrics, Grafana datasource, and authenticated React | **PASS — CI #46124386289**, seven evidence files inspected; same RRN/payment ID in backend, JSON and React screenshots |
| OA-02-07 | Meter label privacy, restart/reset and scrape outage/no-data behaviour recorded | **PASS disposable CI** outage/restart test (2 run, 0 skips); **PASS operator-local** outage/restart and no-data observations |

**Hosted evidence confirms exported payment telemetry, not an always-on local or production endpoint.** Final README/architecture claims must distinguish opt-in availability, private-host scrape, process-local counter resets, and authoritative PostgreSQL data. Functional acceptance is recorded below; release closure remains subject to independent review and final documentation CI. Issue [#137](https://github.com/smtandabuzo/fraud-rule-engine/issues/137) tracks this scope.

## Operator-local acceptance — 28 November 2026 (Ubuntu, operator-supplied evidence)

All ten working operator-local checkpoints passed within the bounded synthetic scope. These are operator-supplied terminal outputs and Grafana screenshots reviewed in the acceptance conversation, not a new hosted CI run or an independent assessor review. All four original screenshots are published and checksum-verified; final runtime cleanup and firewall rollback passed.

| Checkpoint | Result |
| --- | --- |
| LOCAL-01 environment | PASS; root services healthy, retained payment DB started and ready |
| LOCAL-02 authentication | PASS; SYSTEM HTTP 200 after transient gateway 503 |
| LOCAL-03 bridge | PASS; gateway 10.89.0.1 discovered |
| LOCAL-04 JVM | PASS; private opt-in startup after current classes compiled |
| LOCAL-05 HTTP exporter | PASS; HTTP 200 on private bridge port 19092 |
| LOCAL-06 scrape | PASS; payment and fraud targets up=1 after scoped UFW remediation |
| LOCAL-07 ISO traffic | PASS; four approved requests, counter 4, positive rate 0.01016949/s |
| LOCAL-08 Grafana | PASS; scrape, request/response rate, p95 approximately 794–802 ms; authority/reconciliation/replay/failure panels No data |
| LOCAL-09 outage | PASS; payment up=0, fraud up=1, PostgreSQL accepting connections; Grafana transition visible |
| LOCAL-10 restart | PASS; new JVM PID 151965 versus 50119, empty registry, payment up=1, fresh approved request and counter 1; helper passed twice |

Four retained RRNs OA1795867760, OA1795869135, OA1795869150 and OA1795869164 were queried read-only after restart: all APPROVED/00, dispense NOT_STARTED, reversal NOT_REQUIRED, version 1. Initial recovery attempt OA1795870586 returned null response and no lifecycle row was found. Operator subsequently confirmed the previous payment-service terminal had not been shut down correctly; this is an operator-reported sequencing explanation, not a code-level root-cause proof. Fresh RRN OA1795871237 succeeded at 15:07 SAST with response 00, persisted APPROVED/00 and counter 1. Grafana shows sustained recovery after approximately 14:59 and a brief earlier recovery/outage; do not conceal it. Local p95 is a sparse functional observation, not a benchmark. Hosted confirmed reversal remains separate.

### Operator runbook additions

- Before startup, verify SYSTEM authentication with `bash scripts/local-atm.sh verify`. HTTP 503 is not proof of invalid credentials; inspect gateway/fraud logs before retrying, do not rotate credentials automatically.
- In each terminal using payment-demo Compose, load existing private credentials with `set -a; source .local/atm-secrets.env; set +a`. Verify existing retained volume `fraud-rule-engine_payment-demo-data` before starting the DB; if missing, stop rather than create a replacement. Use `docker compose -f docker-compose.payment-demo.yml up -d --no-deps payment-demo-db` only when needed, then `docker compose -f docker-compose.payment-demo.yml exec -T payment-demo-db pg_isready`. Check loopback port 5434. Never delete the volume.
- Verify the intended branch and current source, then compile current artifacts if stale: `mvn -pl payment-integration-service -am clean install -DskipTests -B --no-transfer-progress`. This is a local build prerequisite, not acceptance test evidence. The exec:java start command does not compile current sources itself.
- Stop only the payment JVM using Ctrl-C in its owning terminal. Before restart verify both `ss -ltnp 'sport = :19090'` and `ss -ltnp 'sport = :19092'` show no listeners. Verify the new startup suffix and HTTP exporter before submitting fresh traffic.
- If host curl succeeds but container wget times out, inspect Prometheus targets, container host mapping, bridge interface and host firewall logs. On the tested Ubuntu host UFW logs explicitly blocked TCP from 10.89.0.24 to 10.89.0.1:19092 on br-ac15af10cb1f. Only with operator authorization, use a narrowly scoped inbound TCP exception on the verified bridge from the private subnet to the private gateway port 19092; never disable UFW or expose the exporter publicly. Record the exact rule, and remove only the rule added for this exercise after verification. Re-discover bridge details on other hosts. Firewall rollback passed as recorded below.
- After stopping the JVM verify payment up=0, fraud up=1 and DB readiness. On restart check the exporter registry before traffic (empty or zero is valid), wait for up=1, then submit a fresh RRN and verify the counter. If smoke fails, reconcile the RRN read-only before another attempt.

### Release gates still open

Independent assessor and rendered documentation review; CI and merge of this documentation reconciliation; final integrated release verification and issue reconciliation. The four original operator screenshots are published and checksum-verified; final implementation-head CI and subsequent integrated main CI passed. No additional application changes are authorized by this record.

### Firewall rollback — operator verified 28 November 2026

UFW active, default deny incoming/deny routed/allow outgoing before rollback. Exact temporary rule: TCP 19092 on br-ac15af10cb1f, source 10.89.0.0/24, destination 10.89.0.1, comment OA-02 private payment metrics. After deletion only the pre-existing IPv4/IPv6 8080 rules remained. New container wget timed out, while an established connection from 10.89.0.24:54322 to Java PID 151965 continued scraping. This is consistent with stateful connection tracking. Restarting only Prometheus with the opt-in Compose overlay forced reconnection; payment up=0, host exporter still returned payment_iso_requests_total{mti="0200"} 1.0, fraud-service up=1. Firewall rollback PASS. Do not flush connection tracking or disable UFW. The separate /usr permissions warning is outside this release. Final payment JVM shutdown, default scrape restoration and retained DB readiness were subsequently verified (RG-06 below).

### Operator screenshot evidence manifest (original PNGs, published and verified)

Files committed to `docs/testing/evidence/oa02/` (SHA-256 of original bytes):

| File | SHA-256 |
| --- | --- |
| oa02-operator-local-01-payment-activity-2026-11-28.png | 0a7b238903376e82d96f784dd18105b8f837ffdffd949e62d64a57870acaa63b |
| oa02-operator-local-02-dashboard-coverage-2026-11-28.png | fff98c601357ab994db09bc5b9a0435c9caab066c6e650ab8778f331735f14b1 |
| oa02-operator-local-03-exporter-outage-2026-11-28.png | 66be76b5bb8ef43050482a0d63d89c0782bdc204ebcb92deedc40f14e909ed31 |
| oa02-operator-local-04-exporter-recovery-2026-11-28.png | e0e0b8dcd16e2b4685eb907f624a247cfbbcce09f03b90a186e4f2e9bbf99c14 |

Operator verified all four files against [SHA256SUMS](evidence/oa02/SHA256SUMS) using `git archive origin/main docs/testing/evidence/oa02` and `sha256sum -c SHA256SUMS` at main commit `2265b3c07979d702a7c29f422b862d5978ff8390`: four OK results. This verifies committed bytes, not independent reproduction. Independent rendered and privacy review remains outstanding.


## Final implementation and integrated CI reconciliation

PR [#138](https://github.com/smtandabuzo/fraud-rule-engine/pull/138) final head `3eac3eb79176a5c4786ef1e199868b124b79d654`: [CI](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46151332965), [Spec 13](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46151332881) and [real Playwright](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46151332952) succeeded. Latest hosted artifact [#15266078338](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46151332952/artifacts/15266078338) metadata digest `sha256:aaed56e6b59f820c8a8913798a4036bb50e802f93b9ebd0c5ff6927ff879d73a`; ZIP content inspection passed (RG-05 below).

| Main commit | Workflow | Disposition |
| --- | --- | --- |
| `01efebae78c4a2d71472ef7b07d4ba144e84a098` (#138) | [CI #46153024627](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46153024627) | CANCELLED; reason not established; neither pass nor fail |
| Same #138 merge | [Payment Demo Smoke #46153024540](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46153024540) | SUCCESS |
| `2265b3c07979d702a7c29f422b862d5978ff8390` (#139) | [CI #46154783835](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46154783835) | SUCCESS |

Push-triggered results supplied by operator using `gh run list --branch main` with exact SHA filtering. The cancelled run is retained as historical evidence; subsequent integrated CI is not a retroactive pass for that run. No rerun of the superseded commit is required absent a specific unresolved failure.

## Operator-local Grafana previews

Click each preview to open the original PNG. These are operator-supplied captures, not hosted reversal screenshots.

### Grafana preview — Payment activity

[<img src="evidence/oa02/oa02-operator-local-01-payment-activity-2026-11-28.png" alt="Payment activity" width="640">](evidence/oa02/oa02-operator-local-01-payment-activity-2026-11-28.png)

Fresh approved ISO traffic, positive request/response rate and scrape health; process-wide metrics, not a payment ledger.

### Grafana preview — Dashboard coverage

[<img src="evidence/oa02/oa02-operator-local-02-dashboard-coverage-2026-11-28.png" alt="Dashboard coverage" width="640">](evidence/oa02/oa02-operator-local-02-dashboard-coverage-2026-11-28.png)

Sparse p95 approximately 794–802 ms is a functional observation, not a benchmark. Authority, reconciliation, replay and failure panels show No data, not zero.

### Grafana preview — Controlled exporter outage

[<img src="evidence/oa02/oa02-operator-local-03-exporter-outage-2026-11-28.png" alt="Controlled exporter outage" width="640">](evidence/oa02/oa02-operator-local-03-exporter-outage-2026-11-28.png)

Payment scrape transitions to up=0; fraud scrape and retained database readiness were verified separately.

### Grafana preview — Exporter recovery

[<img src="evidence/oa02/oa02-operator-local-04-exporter-recovery-2026-11-28.png" alt="Exporter recovery" width="640">](evidence/oa02/oa02-operator-local-04-exporter-recovery-2026-11-28.png)

Sustained scrape recovery after approximately 14:59, including the earlier brief recovery/outage. Fresh request and reset counter verified separately by terminal output; no local confirmed reversal claimed.

## RG-05 — Latest hosted artifact inspection (PASS)

Run [46151332952](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46151332952), artifact [15266078338](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46151332952/artifacts/15266078338), PR head `3eac3eb79176a5c4786ef1e199868b124b79d654`, workflow checkout `ea559fbed66e45d8f13bd5d86a0e12217e240818`. Downloaded ZIP (247325 bytes) matched published SHA-256 `aaed56e6b59f820c8a8913798a4036bb50e802f93b9ebd0c5ff6927ff879d73a`; CRC validation passed and all seven expected files were present.

Backend and JSON correlate RRN `SYN38542568C`, payment ID `b9d7d3cf-a63e-3d4d-9457-98bb3c556808`. Backend reports correlated 0430=00, stable replay version, one authority effect and one evidence pair. These are recorded backend PostgreSQL assertions, not a new database query. React original/confirmed views preserve APPROVED/00 and original fraud evidence while dispense changes NOT_STARTED to FAILED and reversal NOT_REQUIRED to CONFIRMED.

Prometheus JSON: up=1, reversal requests=3, reversal writes=3, authority submissions=1, reconciliation=5, replays=4, reversal scrape samples=3. Grafana provisioning and reconciliation datasource query PASS. Screenshot shows positive 0420 request/response, authority and confirmed reconciliation observations; p95 is not visibly plotted and replay/failure plots are outside the viewport. No claim of all eight panels populated or per-payment metric labels.

[<img src="evidence/oa02/oa02-hosted-confirmed-reversal-2026-11-28.png" alt="Hosted confirmed reversal Grafana" width="640">](evidence/oa02/oa02-hosted-confirmed-reversal-2026-11-28.png)

Original PNG (80273 bytes), SHA-256 `5f631283ea252be5565237d6c17c056af4e15ac9097a0e6d956b73e93e748a12`. Operator verified all five files against the extended [manifest](evidence/oa02/SHA256SUMS). Hosted and local evidence remain separate.

## RG-06 — Operator-local runtime cleanup (PASS, 29 November 2026)

| Checkpoint | Evidence |
| --- | --- |
| OC-01 | Temporary scoped UFW rule removed |
| OC-02 | New container access blocked; after Prometheus reconnect payment up=0, host exporter still accessible |
| OC-03 | No listener on 19090 |
| OC-04 | No listener on 19092 |
| OC-05 | Default prometheus.yml mounted, ExtraHosts empty, only fraud-service target active; original Prometheus volume retained |
| OC-06 | Existing Grafana restarted, health database ok, version 11.2.0 |
| OC-07 | Fraud-service healthy, target up, lastError empty, up=1 |
| OC-08 | Existing payment-demo DB restarted, pg_isready accepting connections |
| OC-09 | Read-only query returned five expected version-1 records, failed RRN absent |
| OC-10 | Original fraud-rule-engine_payment-demo-data mounted at /var/lib/postgresql/data |

Operator confirmed overnight shutdown of wider environment. Initial fraud-service startup without dependencies failed JDBC connectivity; starting existing postgres, redis, kafka and schema-registry before fraud-service and Grafana restored health without image rebuild. No application regression established. Default Compose and Prometheus files matched origin/main. Use dependency-aware startup after shutdown; do not use --no-deps for fraud-service when dependencies are stopped.

All five queried records remained APPROVED/00, dispense NOT_STARTED, reversal NOT_REQUIRED, version 1:

| RRN | updated_at (UTC, 28 November 2026) |
| --- | --- |
| OA1795867760 | 12:09:25.416627 |
| OA1795869135 | 12:32:19.854388 |
| OA1795869150 | 12:32:34.094892 |
| OA1795869164 | 12:32:48.517088 |
| OA1795871237 | 13:07:22.255845 |

Failed attempt OA1795870586 absent. This is bounded record verification, not a full DB audit. No database reset or new transaction required. Operator evidence, not independent assessor reproduction.

## Final release reconciliation

PR #142 merge `277a7927ca5362ee00a9d37571f8d8702d480477`: operator exact-SHA post-merge [CI #46156207993](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46156207993) completed SUCCESS.

| Gate | Disposition |
| --- | --- |
| RG-01 | PASS integrated main CI |
| RG-02 | Reconciled historical cancelled run |
| RG-03 | PASS four original screenshots; extended manifest five OK |
| RG-04 | Merged #142 detailed evidence publication |
| RG-05 | PASS latest hosted ZIP inspection |
| RG-06 | PASS ten operator cleanup checkpoints |
| RG-07 | Final documentation and README publication pending PR CI/merge |
| RG-08 | Pending integrated release verification |
| RG-09 | Pending issue #137 reconciliation/closure |

## Outstanding release gates

Independent assessor reproduction, rendered desktop/mobile and recipient access review, and final documentation CI/merge remain outstanding. Issue #137 remains open. No additional application functionality or repeat reversal demonstration is authorized.
