package com.fraudengine.authorization;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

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

    @Test void atmPolicyExcludesMerchantRulesAndApprovesWhenApplicableRulesClear() {
        var policies=rules(false);
        var cfg=mock(RuleConfigService.class);
        when(cfg.isEnabled(anyString())).thenReturn(true);
        var response=new AtmRuleAssessmentService(policies,cfg).assess(request());
        assertEquals(AtmRuleAssessmentService.Verdict.APPROVED,response.verdict());
        verify(policies.get(3),never()).evaluate(any());
        verify(policies.get(0)).evaluate(argThat(tx ->
                tx.merchantId()==null && tx.merchantCategory()==null
                && tx.ipAddress()==null && tx.amount().compareTo(
                        new java.math.BigDecimal("100.00"))==0));
    }

    @Test void atmApplicableRuleTriggersBlockWithoutMerchantAssessment() {
        var policies=rules(true);
        var cfg=mock(RuleConfigService.class);
        when(cfg.isEnabled(anyString())).thenReturn(true);
        assertEquals(AtmRuleAssessmentService.Verdict.BLOCKED,
                new AtmRuleAssessmentService(policies,cfg).assess(request()).verdict());
        verify(policies.get(3),never()).evaluate(any());
    }

    @Test void missingDisabledOrFailedApplicableRulesNeverApprove() {
        var cfg=mock(RuleConfigService.class);
        when(cfg.isEnabled(anyString())).thenReturn(true);
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(List.of(rule("AMOUNT_THRESHOLD",false)),cfg)
                        .assess(request()).verdict());
        var all=rules(false);
        when(cfg.isEnabled("TIME_OF_DAY")).thenReturn(false);
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(all,cfg).assess(request()).verdict());
        reset(cfg);
        when(cfg.isEnabled(anyString())).thenThrow(new IllegalStateException("outage"));
        assertEquals(AtmRuleAssessmentService.Verdict.UNAVAILABLE,
                new AtmRuleAssessmentService(all,cfg).assess(request()).verdict());
    }

    @Test void invalidTrustedContextRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                new AtmRuleAssessmentService.Request(
                        "ATM00001","account","customer","ZA",0,Instant.now()));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmRuleAssessmentService.Request(
                        "ATM00001","account","customer","XX1",100,Instant.now()));
    }
}
