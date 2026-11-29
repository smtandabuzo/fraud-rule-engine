package com.fraudengine.authorization;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.domain.service.RuleConfigCache;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import com.fraudengine.engine.FraudRule;
import com.fraudengine.engine.rules.AmountThresholdRule;
import com.fraudengine.engine.rules.TimeOfDayRule;
import com.fraudengine.engine.rules.CountryBlocklistRule;
import io.micrometer.observation.ObservationRegistry;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AtmRuleAssessmentServiceTest {
    private static AtmRuleAssessmentService.Request request() {
        return new AtmRuleAssessmentService.Request(
                "ATM00001", "synthetic-account", "synthetic-customer", "ZA", 10_000,
                Instant.parse("2026-11-16T12:00:00Z"));
    }

    private static FraudRule rule(String name, boolean triggered) {
        var rule=mock(FraudRule.class);
        when(rule.name()).thenReturn(name);
        when(rule.evaluate(any(Transaction.class)))
                .thenReturn(new RuleResult(name,triggered,triggered?50:0,"fixture"));
        return rule;
    }

    private static List<FraudRule> rules(boolean amountTriggered) {
        return List.of(
                rule("AMOUNT_THRESHOLD",amountTriggered),
                rule("TIME_OF_DAY",false),
                rule("COUNTRY_BLOCKLIST",false),
                rule("MERCHANT_RISK",true));
    }

    private static Map<String, RuleConfigResponse> mandatoryConfigs(boolean timeEnabled) {
        var now = Instant.parse("2026-11-16T12:00:00Z");
        return Map.of(
                "AMOUNT_THRESHOLD", new RuleConfigResponse(
                        "AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "50000"), now),
                "TIME_OF_DAY", new RuleConfigResponse(
                        "TIME_OF_DAY", 20, timeEnabled, Map.of("start-hour", "0", "end-hour", "5"), now),
                "COUNTRY_BLOCKLIST", new RuleConfigResponse(
                        "COUNTRY_BLOCKLIST", 80, true, Map.of("blocked-countries", "NG,KP,IR"), now));
    }

    @Test void atmPolicyExcludesMerchantRulesAndApprovesWhenApplicableRulesClear() {
        var policies=rules(false);
        var cfg=mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(true));
        var response=new AtmRuleAssessmentService(policies,cfg).assess(request());
        assertEquals(AtmRuleAssessmentService.Verdict.APPROVED,response.verdict());
        assertEquals(3, response.ruleResults().size(), "Approval requires actual evaluation of all 3 ATM controls");
        assertTrue(response.ruleResults().stream().noneMatch(AtmRuleAssessmentService.RuleOutcome::triggered));
        verify(policies.get(3),never()).evaluate(any());
        verify(policies.get(0)).evaluate(argThat(tx ->
                tx.merchantId()==null && tx.merchantCategory()==null
                && tx.ipAddress()==null && tx.amount().compareTo(
                        new java.math.BigDecimal("100.00"))==0));
    }

    @Test void atmApplicableRuleTriggersBlockWithoutMerchantAssessment() {
        var policies=rules(true);
        var cfg=mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(true));
        assertEquals(AtmRuleAssessmentService.Verdict.BLOCKED,
                new AtmRuleAssessmentService(policies,cfg).assess(request()).verdict());
        verify(policies.get(3),never()).evaluate(any());
    }

    @Test void missingDisabledOrFailedApplicableRulesNeverApprove() {
        var cfg=mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(true));
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(List.of(rule("AMOUNT_THRESHOLD",false)),cfg)
                        .assess(request()).verdict());
        var all=rules(false);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(false));
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(all,cfg).assess(request()).verdict());
        reset(cfg);
        when(cfg.loadAll()).thenThrow(new IllegalStateException("outage"));
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(all,cfg).assess(request()).verdict());
    }

    @Test void missingMandatoryConfigMustFailClosedInsteadOfDefaultingEnabled() {
        var cfg = mock(RuleConfigService.class);
        var complete = mandatoryConfigs(true);
        when(cfg.loadAll()).thenReturn(Map.of(
                "AMOUNT_THRESHOLD", complete.get("AMOUNT_THRESHOLD"),
                "COUNTRY_BLOCKLIST", complete.get("COUNTRY_BLOCKLIST")));
        var response = new AtmRuleAssessmentService(rules(false), cfg).assess(request());
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE, response.verdict());
        verify(cfg, never()).isEnabled(anyString());
    }

    @Test void missingAllConfigMustFailClosedWithoutRuleExecution() {
        var cfg = mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(Map.of());
        var candidate = rules(false);
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(candidate, cfg).assess(request()).verdict());
        verify(candidate.get(0), never()).evaluate(any());
        verify(candidate.get(1), never()).evaluate(any());
        verify(candidate.get(2), never()).evaluate(any());
    }

    @Test void invalidTrustedContextRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                new AtmRuleAssessmentService.Request(
                        "ATM00001","account","customer","ZA",0,Instant.now()));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmRuleAssessmentService.Request(
                        "ATM00001","account","customer","XX1",100,Instant.now()));
    }

    @Test void actualAtmRulesReuseOneConfigurationFetchPerAssessment() {
        var cache = mock(RuleConfigCache.class);
        var repository = mock(RuleConfigRepository.class);
        var config = new RuleConfigService(repository, cache);
        var snapshot = mandatoryConfigs(true);
        when(cache.loadAll()).thenReturn(snapshot);
        var service = new AtmRuleAssessmentService(List.of(
                new AmountThresholdRule(new BigDecimal("50000"), config, ObservationRegistry.NOOP),
                new TimeOfDayRule(config, ObservationRegistry.NOOP),
                new CountryBlocklistRule("NG,KP,IR", config, ObservationRegistry.NOOP)), config);
        assertEquals(AtmRuleAssessmentService.Verdict.APPROVED, service.assess(request()).verdict());
        verify(cache, times(1)).loadAll();
        assertEquals(AtmRuleAssessmentService.Verdict.APPROVED, service.assess(request()).verdict());
        verify(cache, times(2)).loadAll();
    }

    @Test void atmRealAmountRuleBlocksAboveConfiguredThresholdButNotAtThreshold() {
        var config=mock(RuleConfigService.class);
        when(config.loadAll()).thenReturn(mandatoryConfigs(true));
        when(config.getWeight(anyString())).thenReturn(50);
        when(config.getParameter(eq("AMOUNT_THRESHOLD"),eq("threshold")))
                .thenReturn(Optional.of("100.00"));
        when(config.getParameter(eq("TIME_OF_DAY"),anyString()))
                .thenReturn(Optional.empty());
        when(config.getParameter(eq("COUNTRY_BLOCKLIST"),anyString()))
                .thenReturn(Optional.empty());

        var policy=new AtmRuleAssessmentService(List.of(
                new AmountThresholdRule(new BigDecimal("50000"),config,ObservationRegistry.NOOP),
                new TimeOfDayRule(config,ObservationRegistry.NOOP),
                new CountryBlocklistRule("NG,KP,IR",config,ObservationRegistry.NOOP)),config);

        // At exactly R100.00 the real rule evaluates amount > threshold as false.
        assertEquals(AtmRuleAssessmentService.Verdict.APPROVED,
                policy.assess(new AtmRuleAssessmentService.Request(
                        "ATM00001","synthetic-account","synthetic-customer","ZA",
                        10_000,Instant.parse("2026-11-16T12:00:00Z"))).verdict());
        // One cent above the configured limit blocks immediately, regardless
        // of the general scoring engine's independent weighted-score bands.
        assertEquals(AtmRuleAssessmentService.Verdict.BLOCKED,
                policy.assess(new AtmRuleAssessmentService.Request(
                        "ATM00001","synthetic-account","synthetic-customer","ZA",
                        10_001,Instant.parse("2026-11-16T12:00:00Z"))).verdict());
        // A larger amount also blocks, without inventing merchant-category data.
        assertEquals(AtmRuleAssessmentService.Verdict.BLOCKED,
                policy.assess(new AtmRuleAssessmentService.Request(
                        "ATM00001","synthetic-account","synthetic-customer","ZA",
                        5_000_001,Instant.parse("2026-11-16T12:00:00Z"))).verdict());
    }

    @Test void atmRuleExecutionFailureReturnsUnavailableWithoutLeakingDependencyDetails() {
        var config=mock(RuleConfigService.class);
        when(config.loadAll()).thenReturn(mandatoryConfigs(true));
        var amount=mock(FraudRule.class);
        when(amount.name()).thenReturn("AMOUNT_THRESHOLD");
        when(amount.evaluate(any(Transaction.class)))
                .thenThrow(new IllegalStateException("SYNTH_ATM_DEPENDENCY_MARKER_73"));
        var outcome=new AtmRuleAssessmentService(List.of(
                amount,rule("TIME_OF_DAY",false),rule("COUNTRY_BLOCKLIST",false)),config)
                .assess(request());
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,outcome.verdict());
        assertEquals("ATM-V1",outcome.policyVersion());
        assertFalse(outcome.toString().contains("SYNTH_ATM_DEPENDENCY_MARKER_73"));
    }

    @Test void duplicateMandatoryImplementationsFailClosedBeforeEvaluation() {
        var cfg = mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(true));
        var amount = rule("AMOUNT_THRESHOLD", false);
        var duplicate = rule("AMOUNT_THRESHOLD", false);
        var time = rule("TIME_OF_DAY", false);
        var country = rule("COUNTRY_BLOCKLIST", false);
        for (var candidates : List.of(List.of(amount, duplicate, time, country),
                List.of(amount, duplicate, time))) {
            var response = new AtmRuleAssessmentService(candidates, cfg).assess(request());
            assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE, response.verdict());
            assertTrue(response.ruleResults().isEmpty());
        }
        for (var candidate : List.of(amount, duplicate, time, country))
            verify(candidate, never()).evaluate(any(Transaction.class));
    }

    @Test void approvedEvidencePreservesInjectedEvaluationOrder() {
        var cfg = mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(true));
        var country = rule("COUNTRY_BLOCKLIST", false);
        var amount = rule("AMOUNT_THRESHOLD", false);
        var time = rule("TIME_OF_DAY", false);
        var response = new AtmRuleAssessmentService(List.of(country, amount, time), cfg).assess(request());
        assertEquals(AtmRuleAssessmentService.Verdict.APPROVED, response.verdict());
        assertEquals(List.of("COUNTRY_BLOCKLIST", "AMOUNT_THRESHOLD", "TIME_OF_DAY"),
                response.ruleResults().stream().map(AtmRuleAssessmentService.RuleOutcome::ruleName).toList());
        var order = inOrder(country, amount, time);
        order.verify(country).evaluate(any(Transaction.class));
        order.verify(amount).evaluate(any(Transaction.class));
        order.verify(time).evaluate(any(Transaction.class));
    }

    @Test void blockingRuleShortCircuitsInInjectedOrder() {
        var cfg = mock(RuleConfigService.class);
        when(cfg.loadAll()).thenReturn(mandatoryConfigs(true));
        var country = rule("COUNTRY_BLOCKLIST", false);
        var time = rule("TIME_OF_DAY", true);
        var amount = rule("AMOUNT_THRESHOLD", false);
        var response = new AtmRuleAssessmentService(List.of(country, time, amount), cfg).assess(request());
        assertEquals(AtmRuleAssessmentService.Verdict.BLOCKED, response.verdict());
        assertEquals(List.of(new AtmRuleAssessmentService.RuleOutcome("COUNTRY_BLOCKLIST", false),
                new AtmRuleAssessmentService.RuleOutcome("TIME_OF_DAY", true)), response.ruleResults());
        var order = inOrder(country, time);
        order.verify(country).evaluate(any(Transaction.class));
        order.verify(time).evaluate(any(Transaction.class));
        verify(amount, never()).evaluate(any(Transaction.class));
    }
}
