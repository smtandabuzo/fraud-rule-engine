# 00: Fraud Rules, Scoring Engine & RuleConfigService

## Purpose & Scope

Baseline for the fraud-service rule implementations, concurrent scoring, rule configuration, and evaluation flow. It documents the current code and regression tests; rule weights and thresholds are configurable rather than fixed scoring constants.

## Key Entry Points (Classes, Schemas & Routes)

- `FraudRule` defines `evaluate(Transaction)`, `name()`, `description()`, and `maxScore()`. `AbstractFraudRule` loads the configured weight for each evaluation, records a Micrometer observation, and gives triggered results that weight as their score; untriggered results score zero.
- `FraudRuleEngine.evaluate(Transaction)` filters disabled rules, evaluates enabled rules concurrently on virtual threads, and returns rule results, total score, and decision. `FraudEvaluationService.evaluate(Transaction)` rejects already-persisted transaction IDs, then evaluates, persists, publishes, and records metrics.
- Rule config is persisted in `rule_config` and `rule_config_parameters`; `RuleConfigCache.loadAll()` caches the map of configured rules. `RuleConfigService` reads that cache and updates persisted config.
- Avro schemas in `fraud-common/src/main/avro/`: `TransactionReceived` supplies transaction/customer/account/merchant identifiers, category, decimal-string amount, currency, country, optional IP, and timestamp-millis `occurredAt`. `FraudEvaluationCompleted` carries evaluation/transaction/customer IDs, decision, risk score, and timestamp-millis `evaluatedAt`.
- `FraudRuleController` is rooted at `/api/v1/rules`; its endpoints require `RISK_MANAGER` or `ADMIN`. `GET /` lists active rule metadata; `GET /configs` lists configured entries, including disabled ones; `GET /stats` reports counts by category; `GET /{ruleName}/config` returns config or 404. Rule names must match `[A-Z_]+`.
- `PUT /{ruleName}/config` creates a pending change proposal (202); `POST /{ruleName}/proposals` creates one (201). Request weight is 0–100, `parameters` is non-null, keys are at most 64 characters, values at most 255. Proposing requires an existing config; proposing does not apply the change. Approval applies it through `RuleConfigService.update`; a proposer cannot approve their own proposal.

## Existing Contracts & Business Rules

- Scoring sums only triggered rule scores and caps the total at 100. `0–29` is `APPROVED`, `30–69` is `FLAGGED`, and `70–100` is `BLOCKED`. The decision reason is the comma-separated triggered rule names, or `No fraud indicators detected` when none trigger.
- Disabled rules are omitted from evaluation results and active-rule listings. Unknown rule configs are enabled by default, have weight zero, and have no parameters. `allRules()` returns a copy of the registered list.
- Rule checks and defaults (parameter values override defaults where described):
  - `AMOUNT_THRESHOLD`: triggers only when amount is greater than `threshold`; default threshold 50000.
  - `VELOCITY_CHECK`: records by account using transaction time; triggers when the returned count is greater than `max-transactions`. Defaults: 60-second window, 5 transactions. A null count does not trigger.
  - `COUNTRY_BLOCKLIST`: exact country-code membership; default `NG,KP,IR`; `blocked-countries` overrides the list.
  - `DUPLICATE_DETECTION`: duplicate key is account, merchant, and plain-string amount; `window-seconds` defaults to 300.
  - `GEOGRAPHIC_ANOMALY`: compares the account's previous country with the current one and stores the current country for 30 days. No previous country establishes a non-triggering baseline.
  - `IDEMPOTENCY_CHECK`: triggers when the repository already contains the transaction ID.
  - `MERCHANT_RISK`: exact merchant-category membership; default categories `7995,6211,4829`; `high-risk-categories` overrides the list.
  - `NEW_ACCOUNT_HIGH_VALUE`: triggers when amount exceeds `threshold` and either account ID or customer ID starts with `NEW`; default threshold 10000.
  - `TIME_OF_DAY`: uses `Africa/Johannesburg` (SAST); default interval is hour `>= 0` and `< 5`. `start-hour` and `end-hour` override the interval.
- Redis facade failures and open-circuit outcomes are neutral: velocity returns null, duplicate detection false, and geographic lookup null. Consequently, these checks do not trigger for those neutral results. Other rule/config parsing or evaluation exceptions are not converted to a fraud decision.
- Engine rule exceptions are wrapped in `FraudEngineException`; interruption restores the thread interrupt flag and also fails evaluation. `FraudEvaluationService` checks duplicates before invoking the engine; it does not persist, publish, or record metrics when that check rejects the transaction.
- `RuleConfigService.update` upserts the named config, replaces (rather than merges) parameters, saves it, and evicts all `rule-configs` cache entries. Config reads use cached `loadAll()`; `getParameter` returns empty for a missing rule or key.

## Non-Negotiable Invariants

- A rule contributes its configured weight only when triggered; untriggered results score zero. The engine includes results from all enabled rules, including non-triggered ones.
- Total score cannot exceed 100, and decision boundaries are exact: 30 is flagged; 70 is blocked.
- Redis being unavailable does not itself block a transaction under the three Redis-backed checks; a rule execution failure does fail the engine evaluation.
- A transaction ID already evaluated is rejected before rule evaluation, persistence, or event publication.
- A proposed config change leaves current config unchanged until approval; self-approval is denied.

## Existing Test Coverage (Regression Anchors)

- `FraudRuleEngineTest`: no-trigger approval, score boundaries, cap at 100, triggered-only sum, disabled-rule omission, concurrent result collection, rule-failure wrapping, and active rules.
- `AmountThresholdRuleTest`, `VelocityRuleTest`, `NewAccountHighValueRuleTest`, and `TimeOfDayRuleTest`: comparison boundaries, configured thresholds/counts, account/customer prefix behavior, and SAST hours.
- `CountryBlocklistRuleTest`, `MerchantRiskRuleTest`, `DuplicateDetectionRuleTest`, `GeographicAnomalyRuleTest`, and `IdempotencyRuleTest`: matching/nonmatching inputs, config overrides where tested, baseline/duplicate behavior, and scores.
- `RedisCircuitBreakerFacadeTest`: Redis success results and open-circuit neutral values for each facade operation.
- `RuleConfigServiceTest`: cached reads, unknown defaults, missing parameters, config creation/update, parameter replacement. `FraudEvaluationServiceTest`: persistence/publication/metrics on a new transaction and duplicate rejection.
- `FraudRuleControllerTest`: access roles, active/config/stat routes, missing/invalid rule names, proposal responses, and weight validation. `SystemChangeProposalServiceTest`: pending proposals do not apply changes, approval applies and audits, self-approval denial, rejection audit, and proposal listing.
