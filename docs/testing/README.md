# Testing and evidence strategy

This repository separates **test definitions**, **executable checks**, and **execution results**. An imported test case is not an executed check. A green CI build is not evidence for a browser/platform scenario that CI did not run.

## System walkthrough

Use the [illustrated system walkthrough](system-walkthrough.md) for ordered demonstrations and evidence.

## Engineering evidence map

Use the [traceability and engineering evidence index](engineering-evidence.md) to connect contracts, executable checks, recorded results and security/deployment boundaries. Historical records remain authoritative for their tested revisions.

## Current operational acceptance

[Current engineering acceptance](current-acceptance.md) · [Operational runbook](operational-runbook.md) · [OA-01A](oa01a-payment-iso-metrics.md) · [OA-01B](oa01b-authority-lifecycle-metrics.md). Historical results remain revision-specific.

## Where to find the truth

| Need | Authority |
| --- | --- |
| Review functional cases without a BrowserStack account | [Authentic nine-capture BrowserStack case-list evidence](browserstack-testmanagement-authentic-ui-2026-11-28.md) and its [published ZIP](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-browserstack-catalogue-2026-11-28/BrowserStack_TestManagement_Catalogue_Evidence_2026-11-28.zip) (independent recipient access pending); [source CSVs](../browserstack-import/README.md) retained for traceability |
| Read original Java/unit/integration checks | Source modules under `src/test` and the Maven reactor |
| Inspect Playwright browser expectations | `frontend/e2e/`, `frontend/playwright.browserstack.config.ts` |
| Inspect reproducible execution results | [GitHub Actions](https://github.com/smtandabuzo/fraud-rule-engine/actions), relevant BrowserStack Automate build IDs |
| Review synthetic ATM preflight performance | [Spec 15 contract](../specs/15-atm-locust-performance-acceptance.md), [recorded Locust CSVs](../submission/2026-11-20/10-spec15-recorded-performance-evidence.md) |
| Review browser compatibility | [Spec 16](../specs/16-browserstack-compatibility-acceptance.md) |
| Review API/ISO/maker–checker contracts | Versioned specs `docs/specs/05–14` and executable tests; BrowserStack catalogue IDs link scenarios |

## Assessor evidence — distinct source categories

**Real Playwright browser captures:** [test-to-image provenance and source-run evidence](playwright-genuine-browser-evidence.md) from successful [CI run #46269758560](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/46269758560). Three authentic retained browser captures were approved for curated assessment preparation and are now available as [clickable screenshot previews in the root README](../../README.md#automated-testing-and-test-management) and a [downloadable offline ZIP gallery](evidence/playwright-real/Playwright_Authentic_Browser_Evidence.zip); complete native HTML reports remain restricted.

**Historical developer/operator screenshots:** [separate illustrative application inventory](application-operator-evidence.md). These images are **not Playwright CI screenshots**, and must not be described as independent evidence of execution.

**Locust:** [six-capture offline ZIP gallery](evidence/locust-spec15/Locust_Authentic_Performance_Evidence.zip) and [LOC-VIS-04 assessor report](locust-assessor-report.md), accepted [historical run #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649); ten-user synthetic HTTP preflight is not ISO payment throughput.

**Release state:** screenshot pixels from the developer-approved source archives have been committed with Git blob identity checks; two separate curated ZIP galleries are downloadable through the repository. **Independent recipient-access and digest verification are still outstanding**. Complete native HTML remains restricted. The [developer-reviewed assessment evidence policy](developer-reviewed-assessment-evidence.md) forbids mislabeling provenance and releasing native HTML under curated-image approval.

## Real BrowserStack Test Management UI screenshots (28 November 2026)

The [authentic nine-capture catalogue index](browserstack-testmanagement-authentic-ui-2026-11-28.md) records actual Test Management browser views across pages 1–3, including PW, MC and TC-09 case titles, a displayed 253-result count, and package SHA-256. The [authentic screenshot ZIP](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-browserstack-catalogue-2026-11-28/BrowserStack_TestManagement_Catalogue_Evidence_2026-11-28.zip) is published as a GitHub prerelease asset, with unmodified originals, cropped reading views and a browsable offline HTML gallery. The asset SHA-256 matches the recorded package digest; independent recipient access verification remains OPEN. These captures do not prove individual case execution or a successful CI result.

## Authentic BrowserStack screenshot evidence

The [evidence-only GitHub prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) contains a [downloadable BrowserStack evidence ZIP](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-spec16-2026-11-27/Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip) with original historical screenshots and checksums (ZIP SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`). They demonstrate the historical Safari PW-003 2/2 result, **not** the full 24/24 matrix. Final compatibility acceptance is established by [composite GitHub Actions run #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573). A reviewer needs GitHub access when the repository is private, but does not need a BrowserStack account to inspect the PDF; an independent recipient download check is still outstanding.

## Case ownership and import provenance

**Canonical case catalogue:** the private BrowserStack Test Management project `PR-2` (project ID `4364577`). **The authentic UI captures replace export-derived illustrations in the assessor-facing evidence path.** An external reviewer can inspect those real screenshots **once the verified evidence ZIP is supplied**; this does not grant access to the private BrowserStack account. Imported cases retain source-ID prefixes (`TC-05-…`, `PW-…`, `MC-…`). The [historical backend CSV](../browserstack-import/backend-github-testcases.csv) contains **226** source rows and the [historical browser/maker–checker CSV](../browserstack-import/browser-github-testcases.csv) contains **21** rows (10 PW, 11 MC). These committed CSVs remain immutable migration snapshots, not a second editable catalogue or substitute for screenshots.

**Evidence provenance:** [Backend CSV — 226 source cases](../browserstack-import/backend-github-testcases.csv) · [Browser/MC CSV — 21 source cases](../browserstack-import/browser-github-testcases.csv) · [Authenticated inventory run #45430693414](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45430693414) · [Actual test-result reconciliation run #45587958484](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45587958484). The owner-captured screenshots show visible case titles, and the inventory results provide historic counts; neither establishes successful execution, current BrowserStack account state or post-archive count. The import files may contain older source-reported statuses; consult actual CI/BrowserStack execution evidence for any PASS claim.

Read-only verification run [#45430693414](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45430693414) counted **253 active cases** with six overlapping logical PW identifiers. Original automated cases `TC-99, TC-100, TC-101, TC-102, TC-104, TC-103` **remain canonical**: [read-only run #45587958484](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45587958484) verified 29 linked historical test-result records on the originals versus zero on imported copies `TC-591, TC-592, TC-593, TC-594, TC-595, TC-598`. The duplicates are documented in the [case reconciliation register](../browserstack-import/SPEC16_DUPLICATE_RECONCILIATION.md). **Do not delete these cases or claim they have been archived.** Expected unique logical IDs after a reviewed six-case archive: 247 active; actual last verified active total: **253**.

Never infer a PASS from a title, CSV field, or a BrowserStack imported record. Executable evidence must identify the tested Git SHA, environment/browser, result, and test name. Existing test cases may map to different evidence streams; backend tests cannot all execute in BrowserStack Automate.

## Illustrated synthetic ATM reversal and recovery

The [Spec 09 architecture and test walkthrough](spec09-synthetic-reversal-recovery-walkthrough.md) includes GitHub-rendered **Mermaid sequence, trust-boundary and crash-window diagrams**, a scenario-to-JUnit test matrix, commands for disposable Testcontainers reproduction, and expected SQL/ISO evidence. It distinguishes B1 signed reconciliation, REV-05/06 forced JVM recovery, REV-07 lost acknowledgement replay, and the final combined TC-09-013 post-commit/pre-0430 forced process-death test in merged PR #124 (CI #1212 PASS; TC-09-013 CLOSED for bounded synthetic scope). Do not infer PASS from diagrammed expectations.

## Developer checks

```bash
mvn verify -B --no-transfer-progress
```

This requires the configured Maven/Java toolchain and Docker/Testcontainers availability. Focused integration tests may additionally require the documented isolated Compose dependencies. For the core fraud REST smoke use the [clean environment bootstrap](../../README.md#getting-started). For synthetic ATM ISO/DB/UI checks use [deployment guide](../DEPLOYMENT.md).

## Assessor test — outbox retry exhaustion (TC-05-015)

Use a disposable fraud-core Compose stack with freshly provisioned credentials and no other traffic. Follow the [core fraud startup instructions](../../README.md#getting-started) first. This test writes a terminal row to PostgreSQL. The existing focused unit test mocks both Kafka and the repository.

Run the following in Bash from the repository root. The temporary override sends the fraud-service Kafka producer to an unreachable address and caps outbox attempts at two. The exit trap restores the normal service configuration even if the smoke request or database check fails.

```bash
(
  set -e
  override=$(mktemp)
  restore_outbox_demo() {
    docker compose -f docker-compose.yml up -d --no-deps --force-recreate --wait fraud-service
    rm -f "$override"
  }
  trap restore_outbox_demo EXIT
  cat > "$override" <<'YAML'
services:
  fraud-service:
    environment:
      FRAUD_OUTBOX_MAX_ATTEMPTS: '2'
      SPRING_KAFKA_PRODUCER_BOOTSTRAP_SERVERS: '127.0.0.1:1'
      SPRING_KAFKA_PRODUCER_PROPERTIES_MAX_BLOCK_MS: '5000'
YAML
  docker compose -f docker-compose.yml -f "$override" \
    up -d --no-deps --force-recreate --wait fraud-service

  set -a
  . ./.env
  set +a
  result=$(python3 scripts/submission-fraud-smoke.py)
  printf '%s\n' "$result"
  evaluation_id=$(printf '%s\n' "$result" | sed -n 's/^ASSESSOR_EVALUATION_ID=//p')
  test -n "$evaluation_id"

  for attempt in $(seq 1 45); do
    row=$(docker compose exec -T postgres sh -c \
      'psql -XAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v evaluation_id="$1"' \
      sh "$evaluation_id" <<'SQL'
SELECT status, attempts, published_at IS NULL
FROM public.fraud_evaluation_outbox
WHERE evaluation_id = :'evaluation_id'::uuid;
SQL
    )
    printf 'Outbox state: %s\n' "$row"
    if [ "$row" = 'DEAD_LETTER|2|t' ]; then
      exit 0
    fi
    sleep 2
  done
  echo 'FAIL: expected one committed DEAD_LETTER row after two attempts' >&2
  exit 1
)
```

Record the tested commit (`git rev-parse HEAD`), the synthetic `ASSESSOR_EVALUATION_ID`, and `Outbox state: DEAD_LETTER|2|t`. The query confirms a committed row with two failed attempts and no publication timestamp. To inspect the retained row in DBeaver after the service is restored, run the same SELECT with the printed UUID as a quoted literal in place of `:'evaluation_id'`. The [outbox runbook](../specs/05-outbox-operations-runbook.md) describes the terminal state and operator handling. Inbound Kafka failures routed to `transaction.received.DLT` are a separate test path.

## CI and end-to-end workflow ownership

The repository uses a smaller set of **specialized workflows**, rather than separate YAML files for every lightweight script check:

| Check | Current workflow | When it executes |
| --- | --- | --- |
| Java unit/integration, coverage, Pact, frontend build/audit, Terraform | [`ci.yml`](../../.github/workflows/ci.yml) | Relevant `main` pushes, PR creation/updates (`synchronize`), or manual |
| Local credential bootstrap and shell safety | [`ci.yml`](../../.github/workflows/ci.yml), `local-credential-check` job | Relevant script changes or manual full CI |
| Spec 14 live-log privacy verifier | [`ci.yml`](../../.github/workflows/ci.yml), `python-verifier` job | Relevant verifier changes or manual full CI |
| Spec 15 Locust **harness/threshold unit contract** | [`ci.yml`](../../.github/workflows/ci.yml), `validate-harness` job | Relevant load-test harness changes or manual full CI |
| README and architecture SVG integrity | [`ci.yml`](../../.github/workflows/ci.yml), `svg-xml-and-readme-references` job | Relevant README/SVG changes or manual full CI |
| Isolated Chromium UI contracts | [`playwright-browser.yml`](../../.github/workflows/playwright-browser.yml) | Relevant UI changes or manual |
| **Real Keycloak + BFF + ISO ATM + maker–checker E2E** | [`playwright-real-integration.yml`](../../.github/workflows/playwright-real-integration.yml) | Relevant UI/integration/Compose changes or manual |
| Payment PostgreSQL/ISO smoke | [`payment-demo-smoke.yml`](../../.github/workflows/payment-demo-smoke.yml) | Relevant payment changes or manual |
| Operational Prometheus/Grafana acceptance | [`spec13-operational-monitoring.yml`](../../.github/workflows/spec13-operational-monitoring.yml) | Relevant monitoring changes or manual |
| Synthetic ATM preflight Locust load | [`spec15-atm-benchmark.yml`](../../.github/workflows/spec15-atm-benchmark.yml) | **Manual, disposable CI only** |
| BrowserStack browser compatibility | [`spec16-browserstack.yml`](../../.github/workflows/spec16-browserstack.yml) | **Manual**; prior one-time push trigger also exists |
| Test Management read-only inventory and case reconciliation | [`browserstack-testmanagement-inventory.yml`](../../.github/workflows/browserstack-testmanagement-inventory.yml) and [`browserstack-reconcile-duplicates.yml`](../../.github/workflows/browserstack-reconcile-duplicates.yml) | **Manual**, authenticated, read-only |
| PIT mutation coverage | [`pit-mutation.yml`](../../.github/workflows/pit-mutation.yml) | Manual |

**Unified real-service sequence:** one fresh GitHub-hosted runner provisions local-only credentials and the same isolated Compose services once, proves authenticated real core/ATM evaluations, checks approved and blocked payment evidence, executes the full Playwright integration suite, validates unsigned/forged actor rejection (`403`), runs `MC-PRE` independent maker–checker approvals/negative paths, submits a fresh ISO withdrawal governed by the approved policy, verifies its distinct SQL evidence and unchanged earlier payment, then executes `MC-POST` React assertions. The old separate maker–checker **workflow file** was retired only after the unified complete sequence [passed run #45615782554](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45615782554); all executable specifications and their assertions remain.

**Verification discipline:** Conditional CI jobs can be intentionally **skipped**, so a green parent workflow does not prove that every suite ran. For merge evidence, inspect the relevant job's conclusion at the exact commit SHA and do not mistake `success` from an unrelated check for acceptance. The four lightweight replacement jobs were directly verified in [run #45615649351](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45615649351).

## Remote browser execution

The [Spec 16 GitHub Actions workflow](../../.github/workflows/spec16-browserstack.yml) is manually dispatched for BrowserStack Automate, with separate smoke/Safari/full modes. It requires correctly scoped BrowserStack Actions secrets and an isolated synthetic fixture server; it does **not** validate production banking identity.

**Latest composite full BrowserStack acceptance (25 Nov 2026): 24/24 PASS** — [GitHub Actions #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573), merged PR #108 SHA `efe9e8a12ce4dedbdb82c9c12d43f530495ef6f3`. Windows Chrome 6/6; Android Chrome 6/6; macOS Safari 6/6; iOS Safari 6/6. The workflow ran 18 non-iOS tests in one SDK process plus six individually isolated iOS SDK processes, all with zero failures. [BrowserStack Automate build reported by all SDK processes](https://automate.browserstack.com/dashboard/v2/builds/1bb23295511957c7a269ef9571ccced6b628340e); the same build URL was returned by seven distinct process sessions, so **one GitHub Actions aggregate pass does not mean a single 24-case SDK invocation or seven distinct BrowserStack build URLs**. This is CI-only synthetic React/BFF compatibility, not live SSO, ISO or database acceptance. Historical failed runs, separate cold-start deep-link coverage, and provenance details remain in [Spec 16](../specs/16-browserstack-compatibility-acceptance.md).

## Performance

The [Spec 15 manual-only benchmark workflow](../../.github/workflows/spec15-atm-benchmark.yml) uses a **fresh disposable runner**, not retained workstation volumes. It measures `POST /api/v2/atm/assessments` (synthetic fraud preflight), **not** ISO ATM transaction throughput. The acceptance gate remains p95 <=750 ms, p99 <=1500 ms, >=5 responses/s, <=1% failed requests, >=200 completed requests, plus required resource evidence. **Latest accepted run:** [#45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) PASSED the 10-user steady gate at tested SHA `33727d2d`: 1,180 requests, 9.91 RPS, 0% failures, p95 110ms and p99 130ms, with resource monitoring PASS. Older run #45403872519 failed before the merged optimizations and remains historical evidence; this is synthetic HTTP preflight, not ISO transaction throughput.

## Security and retention

Use only synthetic data, least-privilege CI secrets, disposable test instances, and short-lived artifacts where necessary. Do not commit credentials, real customer/card data, session cookies, DB exports or unredacted BrowserStack API payloads. Keep versioned failure evidence where needed; do not overwrite historical measurements when a new run changes the outcome.

- [Documentation Roundup C release evidence baseline](release-evidence-baseline-2026-11-27.md) — exact CI disposition, link checks, visual reviews, authentic screenshot distribution and clean-checkout gate.
