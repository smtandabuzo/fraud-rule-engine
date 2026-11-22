# ATM-V1 rule-outcome explainability (focused follow-up to PR #33)

This branch adds a **presentation-only**, non-sensitive explanation for each **persisted and actually evaluated** ATM-V1 rule outcome in the authenticated React ATM Transactions details panel. It does not change fraud decision semantics, payment persistence, schema, HTTP contracts, issuer behavior or early-block execution.

| Rule | Triggered meaning | Not-triggered meaning |
| --- | --- | --- |
| AMOUNT_THRESHOLD | Amount exceeded configured threshold at evaluation time | Amount did not exceed threshold |
| TIME_OF_DAY | Evaluation fell within restricted SAST hours | Evaluation fell outside restricted hours |
| COUNTRY_BLOCKLIST | Trusted terminal country matched blocklist | Country did not match blocklist |

**Evidence boundary:** These descriptions are generic interpretations of the stored rule name and Boolean outcome, **not** persisted detailed reasons or proof of the precise historical configuration/threshold. Do not display current rule configuration as the historical threshold. Missing fraud evidence remains UNAVAILABLE; early-stop evaluations list only executed rules. Do not describe rule triggers as confirmed criminal fraud.

**Verification gates (pending until observed on this exact head):** frontend `npm ci`, `npm test`, `npm run build`, `npm audit --audit-level=high`; Java module tests including PostgreSQL Testcontainers; authenticated BFF contracts; historical and blocked live payment UI acceptance. Existing frontend audit findings must remain visible and must not be waived. This branch is based on PR #33 and should be integrated only after PR #31 and PR #33 dependencies are reconciled and verified.
