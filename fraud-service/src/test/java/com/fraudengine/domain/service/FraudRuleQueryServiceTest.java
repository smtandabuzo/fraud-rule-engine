package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.engine.FraudRule;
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
        assertThat(result.get(0).name()).isEqualTo("AMOUNT_THRESHOLD");
        assertThat(result.get(0).maxScore()).isEqualTo(50);
    }
}
