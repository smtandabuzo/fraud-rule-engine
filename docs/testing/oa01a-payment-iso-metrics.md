# OA-01A — payment ISO instrumentation

**OA-01A ACCEPTED / CLOSED for bounded synthetic ISO process-local metrics (26 November 2026).** Verified PR #126 head `b8fdbfe511b0b9c404d7ad320a9a7911b887c1be` in [CI run #45825668264](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45825668264): Build, Test & Coverage SUCCESS; payment integration 141/141 PASS; SyntheticAtmPaymentLoopbackListenerIntegrationTest 14/14, PaymentIsoMetricsTest 1/1 and AuthorityProcessIntegrationTest 7/7, all zero failures/errors/skips. Accepted after the corrected independent-authority fixture was verified against the same registry. Previous CI #1218 was a foundation-only checkpoint and is superseded for OA-01A. No B2 acceptance change.

Process-local Micrometer registry records decoded supported requests (0200/0420), successful response writes (00/05/51/91), and processing duration from decoded frame to completion of response attempt. Replay counts as another request, not another effect. Socket read timeout and IO failures are counted separately; generic 91 is unresolved, not proof of a timeout. Failure categories can overlap with unresolved response classification and must not be summed as unique failed requests. No raw identifiers or exception text enter labels. Existing constructors remain no-op for instrumentation unless explicitly supplied a registry. Local main owns a SimpleMeterRegistry; no scrape endpoint or dashboard is introduced here. Prometheus histogram export and durable state gauges are subsequent work. No payment schema or authority changes.

Run with Java 25, Maven and Docker:
```sh
mvn -pl payment-integration-service -am test -B --no-transfer-progress
```
Verify PaymentIsoMetricsTest, SyntheticAtmPaymentLoopbackListenerIntegrationTest and existing AuthorityProcessIntegrationTest. No assessor database is required.

## Acceptance cases (verified in consolidated CI #45825668264)

| ID | Executable method in SyntheticAtmPaymentLoopbackListenerIntegrationTest | Expected evidence |
|---|---|---|
| TC-OA-01A-001/002 | oa01aFreshIsoResponsesAndReplayAreMeasuredWithoutChangingEffects | Two 0200/00 and timer observations, one fraud/issuer decision |
| TC-OA-01A-003 | tcRelease0200FraudDeclineNeverInvokesIssuer | One 0200/05, no issuer invocation |
| TC-OA-01A-004 | oa01aIssuerDeclineAndReadFailuresAreMeasured | One 0200/51, one issuer invocation |
| TC-OA-01A-005 | tcRelease0200UnavailableOrMissingTrustedTerminalIsNeverApproval | Two 0200/91 and unresolved classifications |
| TC-OA-01A-006 | b1IndependentAuthorityJvmReconcilesOneEffectAndConcurrentReadOnlyInquiries | One 0420/00, one timer, existing independent effect/evidence checks |
| TC-OA-01A-007 | rev07Lost0430AcknowledgementReplaysCorrelatedTerminalOutcomeWithoutResubmission | Three 0420 and timers, two or three successful writes, writes plus write IO failures = three, stable version and one effect/evidence pair |
| TC-OA-01A-008 | tc09013ReversalAdviceReturnsUnresolved0430WithoutChangingDurableIntent | Two 0420/91, two unresolved classifications, unchanged intent and token |
| TC-OA-01A-009/010 | oa01aIssuerDeclineAndReadFailuresAreMeasured | Invalid frame length READ/IO, idle socket READ/TIMEOUT and ISO_SOCKET timeout; no additional decoded requests or issuer/fraud calls |

A successful local write is not proof of client receipt. The lost-ack test intentionally permits either local write outcome for the discarded acknowledgement. All existing durable assertions are retained. These tests use disposable PostgreSQL only. The malformed-frame classification is generic READ/IO, not a dedicated parser-error metric. No new authority timeout instrumentation is claimed.

## Bounded closure decision

OA-01A is accepted for synthetic ISO socket ingress/egress instrumentation, low-cardinality counts, processing latency observations and classified IO/timeout failures at the verified SHA above. This does **not** close TC-09-014 or prove end-to-end client delivery, Prometheus scraping, production alerting, payment reconciliation metrics, unresolved-state gauges, payment-owned outbox delivery or ISO load p95/p99. OA-01B and subsequent operational packages retain separate acceptance gates. Existing TC-09-013 crash/replay closure remains unchanged.
