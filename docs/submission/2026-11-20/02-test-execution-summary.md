# Test execution summary — actual observations versus unverified gates

**Evidence cutoff:** 18 November 2026, Africa/Johannesburg. All external GitHub CI references identify the **revision they actually tested**. PR #29's final acceptance is separate and must use its **last code SHA**.

| Gate | Test/run source | Observed outcome | Boundary |
| --- | --- | --- | --- |
| Core REST smoke on existing Docker stack | Developer terminal 18 Nov: `python3 scripts/submission-fraud-smoke.py` | **7/7 PASS**: gateway `200`, MCC assessment `201`, persisted detail `200`, filtered list `200`, missing auth `401`, duplicate `409`, invalid MCC `400` | Operator-observed synthetic local runtime; DB already existed |
| Fresh database and generated credentials | [Bootstrap #2](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296944796), [#3](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44296969809) | **PASS** image build, isolated empty PostgreSQL, credentials, same core fraud smoke, ephemeral cleanup | Earlier [#1](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44295978864) failed initial REST `503` |
| Spring Java integration | [CI #800](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44285185767) | **PASS** fraud-service integration **18/18** and payment module **117/117** | Specific merged Java source; frontend/Terraform skipped |
| ATM mandatory fail-closed policy | [CI #762](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44242163199) | **PASS** missing/disabled mandatory rules fail closed | No live browser signoff |
| ATM rule parameter validation | [CI #768](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250332453), [#769](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44250385151) | **PASS** strict amount/time/country schema and approval revalidation | Backend tests |
| Stale concurrent approval | [CI #784](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44261497101) | **PASS** real PostgreSQL `AtmStaleProposalConcurrencyIntegrationTest` **1/1** | Frontend skipped |
| Original core maker/checker | [Spec 04 manual record, 12 Nov](../../specs/04-verification-evidence-2026-11-12.md) | **OPERATOR PASS** real separate Keycloak browser accounts, self-approval `403`, distinct approval, `RULE_APPROVED` audit, SQL threshold **599000**, core evaluations **599000 clear** vs **599001 flagged** | **Pre-PR #19/#26** and **core REST**, not new ATM ISO or HMAC identity |
| Integrated ATM frontend with BFF mocks | [CI #818](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44327577172) | **38/38 frontend tests PASS** and build PASS | Full audit RED; stub sessions |
| ATM UI and stale amount description | [CI #824](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44337751670) | **40/40 frontend tests PASS**; TypeScript/Vite build PASS | Full audit RED; upstream source SHA `3325841` |
| Real ATM UI display, warning and editor visibility | Developer-provided Chrome screenshots 18 Nov, documented in [ATM browser record](03-atm-ui-maker-checker-evidence.md) | **OPERATOR BROWSER PASS** as limited per-screen | No direct HTTP forbidden API call, signature inspection, DB mutation or new ISO verdict |
| Integrated PR #29 current exact-source regression | [PR #29 checks](https://github.com/smtandabuzo/fraud-rule-engine/pull/29/checks) | **VERIFIED at integrated code SHA `15f2f239`**: Java Build/Test/Coverage **SUCCESS**, Maven **BUILD SUCCESS** (fraud and payment including payment **117/117**); frontend Vitest **40/40 PASS** and build **PASS**; mandatory frontend dependency audit **FAIL** (five HIGH); Terraform **SKIPPED**. Workflow conclusion **FAILURE**, not green | Previous branch tests cannot prove final SHA |

## New ATM live-history scope — PR #31 (not yet accepted)

The optional live-history API and BFF route from [PR #31](https://github.com/smtandabuzo/fraud-rule-engine/pull/31) read the existing isolated `payment_demo.payment_lifecycle` table. The React `ATM transactions (live)` view polls every three seconds while visible. [TC-ATM-UI-LIVE-001..003](../../ATM-OPERATIONS-TEST-CASES.md) remain **OPEN/PARTIAL** until current-branch Java, frontend and actual local terminal→DB→browser evidence is inspected and documented. A completed Java Testcontainers/Node contract check only proves its own scope, not that the operator's actual ATM JVM updated a UI.

Do not retroactively change the already-accepted 12 Nov core maker-checker or the 18 Nov ATM policy screenshots based on the new live-history implementation.

## CI interpretation

**The full frontend audit is intentionally blocking**, because the development/test dependency `picomatch` has five HIGH findings ([issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11)). Workflow [PR #27](https://github.com/smtandabuzo/fraud-rule-engine/pull/27) is already merged: Vitest and build still execute, then a final required step fails if `npm audit` did. Do **not** call the overall CI green, bypass audit or equate successful builds with risk acceptance.

**Remaining exact-work tests:** real authenticated editor request returning BFF `403` with no upstream write; validated independently authenticated SSO maker/checker with newly signed assertion and backend rejection of forged claims; `TC-ATM-OPS-012` approved config changing a **new** synthetic ATM ISO verdict (historical RRN replay unchanged). These are not prerequisite proof for the previously accepted 12 Nov baseline, but are necessary before making the new security/ATM acceptance claims.
