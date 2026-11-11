package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.engine.FraudRule;
import com.fraudengine.engine.FraudRuleCategory;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.persistence.projection.DecisionCount;
import com.fraudengine.persistence.repository.FraudEvaluationAnalyticsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FraudRuleQueryServiceTest {

    @Mock FraudRuleEngine fraudRuleEngine;
    @Mock FraudEvaluationAnalyticsRepository analyticsRepository;

    @InjectMocks FraudRuleQueryService service;

    @Test
    void stats_withDecisionsAndAvgScore_returnsCorrectBreakdown() {
        when(analyticsRepository.countGroupedByDecision()).thenReturn(List.of(
                new DecisionCount("APPROVED", 60L),
                new DecisionCount("FLAGGED",  25L),
                new DecisionCount("BLOCKED",  15L)
        ));
        when(analyticsRepository.findAverageRiskScore()).thenReturn(42.5);

        EvaluationStatsResponse result = service.stats();

        assertThat(result.totalEvaluations()).isEqualTo(100L);
        assertThat(result.approved()).isEqualTo(60L);
        assertThat(result.flagged()).isEqualTo(25L);
        assertThat(result.blocked()).isEqualTo(15L);
        assertThat(result.averageRiskScore()).isEqualTo(42.5);
    }

    @Test
    void stats_withNullAvgScore_returnsZeroAverage() {
        when(analyticsRepository.countGroupedByDecision()).thenReturn(List.of());
        when(analyticsRepository.findAverageRiskScore()).thenReturn(null);

        EvaluationStatsResponse result = service.stats();

        assertThat(result.totalEvaluations()).isZero();
        assertThat(result.averageRiskScore()).isEqualTo(0.0);
    }

    @Test
    void activeRules_returnsRuleMetadata() {
        FraudRule mockRule = mock(FraudRule.class);
        when(mockRule.name()).thenReturn("AMOUNT_THRESHOLD");
        when(mockRule.description()).thenReturn("Flags high-value transactions");
        when(mockRule.maxScore()).thenReturn(50);
        when(fraudRuleEngine.activeRules()).thenReturn(List.of(mockRule));

        List<RuleMetadataResponse> result = service.activeRules();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().name()).isEqualTo("AMOUNT_THRESHOLD");
        assertThat(result.getFirst().maxScore()).isEqualTo(50);
        assertThat(result.getFirst().category()).isEqualTo(FraudRuleCategory.TRANSACTION_AMOUNT.label());
    }

    @Test
    void ruleStats_countsActiveRulesByCategoryAndIncludesDisabledRulesInTotal() {
        FraudRule amountRule = mock(FraudRule.class);
        when(amountRule.name()).thenReturn("AMOUNT_THRESHOLD");
        FraudRule velocityRule = mock(FraudRule.class);
        when(velocityRule.name()).thenReturn("VELOCITY_CHECK");
        FraudRule disabledRule = mock(FraudRule.class);
        when(disabledRule.name()).thenReturn("MERCHANT_RISK");
        FraudRule unmappedRule = mock(FraudRule.class);
        when(unmappedRule.name()).thenReturn("UNMAPPED_RULE");

        when(fraudRuleEngine.allRules()).thenReturn(List.of(amountRule, velocityRule, disabledRule, unmappedRule));
        when(fraudRuleEngine.activeRules()).thenReturn(List.of(amountRule, velocityRule));

        var stats = service.ruleStats();

        assertThat(stats.totalRules()).isEqualTo(4);
        assertThat(stats.activeRules()).isEqualTo(2);
        assertThat(stats.rulesByCategory())
                .containsEntry(FraudRuleCategory.TRANSACTION_AMOUNT.label(), 1L)
                .containsEntry(FraudRuleCategory.VELOCITY_RISK.label(), 1L)
                .containsEntry(FraudRuleCategory.MERCHANT_RISK.label(), 1L)
                .containsEntry(FraudRuleCategory.OTHER.label(), 1L)
                .hasSize(FraudRuleCategory.values().length);
        assertThat(stats.activeRulesByCategory())
                .containsEntry(FraudRuleCategory.TRANSACTION_AMOUNT.label(), 1L)
                .containsEntry(FraudRuleCategory.VELOCITY_RISK.label(), 1L)
                .containsEntry(FraudRuleCategory.MERCHANT_RISK.label(), 0L)
                .containsEntry(FraudRuleCategory.OTHER.label(), 0L)
                .hasSize(FraudRuleCategory.values().length);
        for (FraudRuleCategory category : FraudRuleCategory.values()) {
            long totalCount = switch (category) {
                case TRANSACTION_AMOUNT, MERCHANT_RISK, VELOCITY_RISK, OTHER -> 1L;
                default -> 0L;
            };
            long activeCount = switch (category) {
                case TRANSACTION_AMOUNT, VELOCITY_RISK -> 1L;
                default -> 0L;
            };
            assertThat(stats.rulesByCategory()).containsEntry(category.label(), totalCount);
            assertThat(stats.activeRulesByCategory()).containsEntry(category.label(), activeCount);
        }
    }

    @Test
    void ruleStats_withNoRegisteredRulesReturnsZeroForEveryCategory() {
        when(fraudRuleEngine.allRules()).thenReturn(List.of());
        when(fraudRuleEngine.activeRules()).thenReturn(List.of());

        var stats = service.ruleStats();

        assertThat(stats.totalRules()).isZero();
        assertThat(stats.activeRules()).isZero();
        assertThat(stats.rulesByCategory()).hasSize(FraudRuleCategory.values().length);
        assertThat(stats.activeRulesByCategory()).hasSize(FraudRuleCategory.values().length);
        for (FraudRuleCategory category : FraudRuleCategory.values()) {
            assertThat(stats.rulesByCategory()).containsEntry(category.label(), 0L);
            assertThat(stats.activeRulesByCategory()).containsEntry(category.label(), 0L);
        }
    }

    @Test
    void ruleCategory_unknownRuleIsVisibleAsOther() {
        assertThat(FraudRuleCategory.forRuleName("NEW_RULE")).isEqualTo(FraudRuleCategory.OTHER);
        assertThat(FraudRuleCategory.forRuleName(null)).isEqualTo(FraudRuleCategory.OTHER);
        assertThat(FraudRuleCategory.forRuleName("   ")).isEqualTo(FraudRuleCategory.OTHER);
    }

    @Test
    void ruleStats_handlesUnknownAndNullRuleNamesWithoutNullUnboxing() {
        FraudRule nullNameRule = mock(FraudRule.class);
        when(nullNameRule.name()).thenReturn(null);
        FraudRule unknownRule = mock(FraudRule.class);
        when(unknownRule.name()).thenReturn("UNKNOWN_RULE");

        when(fraudRuleEngine.allRules()).thenReturn(List.of(nullNameRule, unknownRule));
        when(fraudRuleEngine.activeRules()).thenReturn(List.of(nullNameRule));

        var stats = service.ruleStats();

        assertThat(stats.totalRules()).isEqualTo(2);
        assertThat(stats.activeRules()).isEqualTo(1);
        assertThat(stats.rulesByCategory()).containsEntry(FraudRuleCategory.OTHER.label(), 2L);
        assertThat(stats.activeRulesByCategory()).containsEntry(FraudRuleCategory.OTHER.label(), 1L);
    }
}
