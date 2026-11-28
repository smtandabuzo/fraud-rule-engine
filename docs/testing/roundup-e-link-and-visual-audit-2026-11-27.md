# Roundup E — documentation links and diagram review ledger

**27 November 2026. Audited reference:** merged PR #132 on `main` at commit `72316f05adf879d5768d1c86337fa5539b71ccde`. These are *read-only source inspections and recorded GitHub checks*, **not** an independent GitHub-rendered visual audit, blanket HTTP link crawl or release authorization.

## 1. CI and merge verification

PR #132 source head `dae3ff1e5f8ace34c71264c28df21772706fca0e` completed [GitHub Actions #45993995089](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45993995089) with **success**. Within that workflow, only **Detect changed areas** completed successfully; Java, frontend, SVG, Terraform, Python, harness and credential checks were **SKIPPED** by the documentation-only path selection. This is a documentation CI-pass disposition, **not** a fresh application test run. GitHub confirmed PR #132 merged at `72316f05adf879d5768d1c86337fa5539b71ccde`.

## 2. Scoped Markdown link audit

The repository's nontruncated Git tree contained 796 entries, including **111 Markdown** and **six SVG** files. The scoped assessor-facing review inspected **21 core Markdown documents** (root README, docs index/design/deployment, ten testing guides/evidence records, five submission navigation/acceptance records, AWS architecture and supplementary testing references). The 21-file scan found:

| Measurement | Observation |
| --- | --- |
| Relative Markdown link references checked against repository tree | **422** |
| Missing linked file or directory targets in that scope | **0** |
| External URL references inventoried (not individually HTTP-tested) | **139** |
| Markdown fragments checked against headings within retrieved destination set | **62 direct checks**, no mismatched fragment in those checked sets |
| Additional cross-document fragment references | **11** listed during the split-batch audit; known destination headings reviewed separately, but not a general-purpose GitHub-rendered anchor crawler |

The corrected assessor demonstration references `README.md#journey-b--synthetic-iso-atm-transaction--fraud-policy--postgresql--react` rather than the removed `#assessor-walkthrough--see-new-atm-transactions-in-the-live-ui` anchor. Cross-document target examples examined include the AWS `#21-gateway-modernization-gap--current-vs-proposed` heading and the PR #130 post-merge release-baseline heading.

**Scope limitations:** This is not a complete 111-Markdown-file scan; the parser examined ordinary inline Markdown links, not every possible reference-style link, raw HTML href, dynamically generated anchor, redirect or GitHub-specific rendering quirk. **Full repository link/anchor gate: OPEN.**

## 3. External destination checks

The GitHub repository API successfully retrieved the following *particular* linked resources:

| Resource | API verification |
| --- | --- |
| [PR #132 workflow #45993995089](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45993995089) | `completed/success` |
| [Real-service workflow #45991101372](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45991101372) | `completed/success` at historical PR #130 head |
| [Accepted Spec 15 benchmark #45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) | `completed/success` at its historical benchmark revision |
| [BrowserStack evidence-only release](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) | ZIP asset published; digest `sha256:18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc` |
| [Independent-recipient review #131](https://github.com/smtandabuzo/fraud-rule-engine/issues/131) | `open`, explicitly deferred |

**External-link gate: PARTIAL/OPEN.** GitHub API access for the repository owner is not proof that an unauthenticated or intended assessor account can open every page. The linked BrowserStack Test Management and BrowserStack Automate account pages may require private login and must not be represented as assessor-accessible. The original screenshot PDF in the release ZIP is a separate offline evidence path; external recipient verification remains **DEFERRED/OPEN** in #131. Other external redirects and availability have not been exhaustively verified.

## 4. SVG architecture and Mermaid source audit

All **six repository SVG files** were fetched. Each contained an `<svg>` root, `viewBox` and closing `</svg>` tag; none depended on an externally hosted `<image href="http...">` asset and none contained a `foreignObject` element. This is a **source-level check**, not a strict XML parse of all entities, a screenshot or a typography/readability judgment.

| Illustration | Source-level observation | Rendered review |
| --- | --- | --- |
| [Core fraud/outbox](../architecture/core-fraud-evaluation-flow.svg) | Text separates REST evaluation, atomic DB outbox and Kafka delivery | OPEN |
| [Overall technology](../architecture/fraud-rule-engine-technology-architecture.svg) | Identifies core fraud, synthetic ATM, operations and observability | OPEN |
| [Gateway comparison](../architecture/gateway-current-vs-aws.svg) | Clearly labels `CURRENT · LOCAL IMPLEMENTATION` vs `PROPOSED · AWS PRODUCTION EDGE (NOT DEPLOYED)` | OPEN |
| [Synthetic ATM path](../architecture/synthetic-atm-transaction-flow.svg) | Identifies synthetic ISO 0200/0210, fraud policy, payment evidence and React history | OPEN |
| [Browser and maker–checker cases](evidence/test-management-browser-maker-checker-cases.svg) | Export-derived illustration, **not** actual BrowserStack interface capture | OPEN |
| [Test catalogue overview](evidence/test-management-catalogue-overview.svg) | Explicitly says export-based, **not** a BrowserStack UI screenshot | OPEN |

The active documentation contains **14 Mermaid fenced diagrams** in the reviewed root README, engineering evidence, OA-01B, operational runbook, Spec 09 recovery walkthrough, system walkthrough and proposed AWS reference. Earlier operator-provided GitHub-preview screenshots only demonstrated rendering for the **historical five Spec 09 recovery diagrams**; new/changed diagrams are **not thereby verified**. Do not change existing visual assets merely because an inspection is pending.

**Rendered-visual gate: OPEN.** A reviewer must open all six SVGs and all fourteen Mermaid diagrams at the *actual final release SHA* in GitHub, check labels, arrows, icon accuracy and clipping on desktop/mobile, and record screenshots, reviewer, date, defects and corrections. No on-screen render verification is claimed by this ledger.

## 5. Assessor reproducibility and disposition

Use the [illustrated walkthrough](system-walkthrough.md), [assessor reproducibility checklist](assessor-reproducibility-checklist.md), [operational runbook](operational-runbook.md), and [current engineering acceptance](current-acceptance.md). A separate clean clone, disposable credential provisioning, health, fresh synthetic RRN → ISO → durable history → React checks and safe cleanup remain an **independent exercise**. Retained workstation volumes must not be destroyed or migrated solely for evidence.

| Final gate | Status |
| --- | --- |
| PR #132 docs CI/merge | **PASS/MERGED** at source/merge SHAs above |
| Scoped Markdown file paths | **PASS** for the 422 references scanned |
| Full repository anchors/external URLs | **OPEN** |
| Human rendered Mermaid/SVG visual review | **OPEN** |
| Clean independent checkout | **OPEN** |
| BrowserStack external-recipient download verification | **DEFERRED/OPEN — #131** |
| Owner assessor release approval | **OPEN** |

**No application feature development, paid BrowserStack reruns, real ATM/issuer operation or production deployment is part of this document-only continuation.**
