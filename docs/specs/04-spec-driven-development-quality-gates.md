# Task 04: Reliable Spec-Driven Development and Automated Quality Gates

## Status
- Phase: Implementation and substantial verification completed; acceptance reconciliation in progress. Conductor 0.1.45 terminal-status limitation requires the fail-closed PR-ready wrapper; remaining evidence gaps are documented separately.
- Target layer: all (Conductor workflows, Java reactor, frontend, verification documentation).
- Branch: `spec/04-conductor-verification-hardening`.
- Objective: Make automated verification fail closed, then collect trustworthy evidence for the outstanding acceptance criteria in specs 01, 02 and 03.

## Baseline authority and traceability
- Treat `docs/specs/BASELINE.md` and all three `docs/specs/00-*.md` files as authoritative documentation of existing contracts and regression anchors, not as disposable generated files.
- Review baseline invariants before changing verification workflows; map baseline requirements to existing tests and task-specific acceptance criteria.
- Preserve the existing baseline files; do not regenerate or overwrite them under Task 04 unless a specific documented defect is corrected.
- Preserve the existing feature branch and draft PR; commit messages must not include `Co-authored-by` or AI attribution trailers.

## Context and confirmed defects
- `.conductor/workflows/feature-dev.yaml`: `reverify_java` and `reverify_frontend` can reach `final_summary` without an explicit successful-exit condition. Initial verification routes also contain unconditional fallthrough paths. `load_spec` does not explicitly gate a failed read.
- `.conductor/workflows/pr-ready.yaml`: `reverify_java_gate` and `reverify_frontend_gate` can reach a success-labelled summary after a failed retry; initial verification has unconditional routes.
- `feature-dev` currently uses `mvn test`, which does not establish the 80% JaCoCo `verify` gate. Changed-file detection does not necessarily capture committed branch changes or workflow-only changes.
- Both workflows hard-code a developer-specific `JAVA_HOME` path.
- Specs 01 and 02 document pending full Maven/coverage verification; spec 02 additionally requires real PostgreSQL append-only verification and OIDC/Redis session evidence; spec 03 documents pending automated OIDC callback/Redis session verification.

## Requirements
### A. Fail-closed workflow routing
1. Inspect the actual Conductor workflow syntax and supported conditional expressions before editing routes. Do not assume that arbitrary boolean operators, `exit_code` scopes or `$end` semantics are supported.
2. For `load_spec`, Java test/verify, frontend test/build and every retry, route success only when the corresponding command exited with code 0. Route failure to one bounded fix attempt (where configured), then a terminal failure state. Never route an unsuccessful or skipped required check to a success-labelled summary.
3. Ensure routing is mutually exclusive, deterministic and complete for target_layer=java, frontend and all. A Java-only run must not accidentally execute frontend verification; a frontend-only run must not silently require Java tests.
4. A failure terminal must print the failed gate, command, exit status and relevant output location, then mark the overall workflow unsuccessful using a mechanism confirmed supported by Conductor. If the engine cannot propagate failure via a terminal script, document the limitation and implement a supported alternative; do not claim success.
5. A success terminal must state precisely which gates passed, which were legitimately skipped and why. No misleading `PR Verification Passed` banner on failure.
6. Keep retries bounded; do not loop indefinitely.

### B. Verification commands and change detection
1. Preserve quick targeted `mvn test` feedback in `feature-dev`, but require `mvn verify` (including the existing fraud-service >=80% JaCoCo gate) for PR/submission readiness. Do not conflate these checks.
2. Make Java selection portable: use a validated Java 25 runtime, with `JAVA_HOME` override where appropriate; avoid a hard-coded personal home path. Report the detected version and fail on incompatible Java.
3. Use a reliable change baseline for the feature workflow, including untracked changes and committed branch changes when appropriate; do not silently skip required verification because the working tree is clean. If change detection cannot establish a safe baseline, run the gate rather than skip it.
4. Ensure shell commands fail on pipeline errors and do not mask failed verification with `|| true`. Preserve the current module boundaries and existing build tooling.
5. Respect the user's Podman Desktop setup: do not start another Docker Engine, create/delete/prune containers or images, or modify persistent volumes autonomously. Provide precise user-run Podman commands when live services are necessary.

### C. Baseline generation and backfill safeguards
1. Inspect `.conductor/workflows/generate-baseline.yaml` and `.conductor/workflows/backfill-specs.yaml` against their intended Conductor runtime syntax.
2. Enforce the documented baseline length limit as a failing validation **before** replacing `BASELINE.md`; never replace a valid baseline with oversized, empty, malformed or incomplete output.
3. Prevent accidental overwrite of existing `00-*` specs by backfill: require an explicit overwrite opt-in and produce a reviewable diff. Validate required sections and nonempty output before writing.
4. Fail closed on invalid domain, missing inputs, generation failures and failed writes. Preserve existing baseline files on failure.
5. Include these two workflows in workflow regression tests. Avoid unrelated baseline rewrites.

### D. Workflow regression tests
Create an automated workflow validation/regression test compatible with the repository tooling. Prefer a lightweight static graph validator plus representative execution tests using stubbed commands, subject to actual Conductor semantics. At minimum cover:
- missing spec;
- Java first-pass success/failure, Java retry success/failure;
- frontend first-pass success/failure, frontend retry success/failure;
- all/java/frontend routing;
- coverage failure in PR-ready verification;
- clean working tree after committed branch changes;
- workflow-only change;
- success/failure terminal reporting.
A failed retry must never reach a success terminal. Avoid tests that depend on a developer-specific path or an independently started container engine.

### E. Close existing specifications without rewriting them
**Spec 01:** Execute and record `mvn -pl fraud-common,fraud-service test -am -B`, `mvn -pl fraud-common,fraud-service verify -am -B`, IntelliJ inspections for changed Java classes, and `cd frontend && npm test && npm run build`. Confirm >=80% line coverage using the actual JaCoCo report; record test results, environment and commit SHA.

**Spec 02:** Execute and record the same Java tests/verify; run PostgreSQL integration tests for audit UPDATE/DELETE/TRUNCATE rejection, role enforcement, maker-checker transitions, immutable actor/state snapshots, correlation IDs, UTC timestamps and absence of credentials. Resolve Testcontainers/Podman API compatibility without deleting volumes or changing to Flyway. Verify real OIDC authorization-code/PKCE callback, Redis-backed session persistence, logout and sign-in/out audit forwarding in the live stack; distinguish these from mocked BFF tests.

**Spec 03:** Preserve the previously checked local Compose and UI/Kafka UI evidence, but revalidate the changed OIDC callback and Redis-backed session lifecycle with automated integration coverage and a documented manual smoke test where automation cannot cover the full flow. Do not mark this completed based only on stub-session tests.

### F. Evidence and reporting
- Record for each gate: exact command, Java/Node/runtime versions, environment, commit SHA, date, pass/fail/blocked status and artifact/log location.
- Keep existing checked boxes intact unless contradicted by new evidence. Update outstanding checkboxes only after a successful execution; use `BLOCKED` with a specific reason when environment access prevents execution.
- Add a concise verification matrix to this spec or a linked evidence file; never invent test results.
- Preserve accepted ADRs, Avro schema contracts, append-only fraud evaluations, JPA/Hibernate schema management (no Flyway), BFF-only API keys and domain-layer authorization.
- Do not add ATM, ISO 8583, outbox or dynamic-rule changes under Task 04; those remain separate follow-up specifications.

## Acceptance criteria
- [ ] Conductor workflow syntax is validated against the actual installed/runtime-supported implementation.
- [ ] Feature-dev and PR-ready have explicit fail-closed first-pass and retry routes, with truthful terminal states.
- [ ] Baseline-generation and backfill workflows validate output before write, preserve existing files on failure and prevent accidental overwrite.
- [x] Workflow regression suite passed: 20 tests, 0 failures/errors; fail-closed Java/frontend negative probes passed through PR-ready wrapper.
- [ ] `feature-dev` and `pr-ready` use portable Java 25 selection and correct layer routing.
- [x] PR-ready wrapper observed Java 25 Maven `verify` success and configured >=80% JaCoCo line gate; exact coverage percentage still unreported.
- [x] Spec 01 pending checks reconciled with passing Maven/frontend evidence; IntelliJ inspection and JaCoCo line coverage (90.04% confirmed from CI #99 CSV) remain explicitly open.
- [x] Spec 02 pending checks reconciled with append-only, maker-checker, audit snapshot and sensitive-field screening evidence; PKCE, full credential assurance and some audit semantics remain explicitly open.
- [x] Spec 03 updated OIDC/Redis lifecycle has documented manual evidence (login, invalid-state rejection, refresh, BFF restart, logout); automated full-lifecycle and PKCE-specific integration remain open.
- [ ] No independent Docker engine is started, no existing Podman volumes are removed, and no unrelated application behaviour is changed.
- [ ] A final report separates PASS, FAIL, SKIPPED and BLOCKED; no unsupported production-ready claim.

## Suggested execution order
1. Validate Conductor syntax, all four workflow graphs, baseline invariants and current test harness.
2. Add failing regression tests for false-success routes.
3. Harden `feature-dev.yaml` and `pr-ready.yaml`; rerun regression tests.
4. Run fast Java/frontend gates, then full Maven verify and coverage.
5. With the user's Podman Desktop environment, execute database and OIDC/Redis integration checks.
6. Update specs 01–03 checkboxes and evidence only for verified outcomes.
7. Open a reviewable PR; do not merge without review.

## Constraints
- Work in the feature branch; do not commit to `main`.
- Do not treat GitHub source inspection as execution evidence.
- Preserve existing working code and specifications; make narrowly scoped corrections only.
