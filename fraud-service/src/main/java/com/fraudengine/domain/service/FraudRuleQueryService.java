package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.api.dto.response.RuleStatsResponse;
import com.fraudengine.engine.FraudRule;
import com.fraudengine.engine.FraudRuleCategory;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.persistence.projection.DecisionCount;
import com.fraudengine.persistence.repository.FraudEvaluationAnalyticsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class FraudRuleQueryService {

    private final FraudRuleEngine fraudRuleEngine;
    private final FraudEvaluationAnalyticsRepository analyticsRepository;

    public FraudRuleQueryService(FraudRuleEngine fraudRuleEngine, FraudEvaluationAnalyticsRepository analyticsRepository) {
        this.fraudRuleEngine = fraudRuleEngine;
        this.analyticsRepository = analyticsRepository;
    }

    public List<RuleMetadataResponse> activeRules() {
        return fraudRuleEngine.activeRules().stream()
                .map(r -> new RuleMetadataResponse(
                        r.name(), r.description(), FraudRuleCategory.forRuleName(r.name()).label(), r.maxScore()))
                .toList();
    }

    public RuleStatsResponse ruleStats() {
        Map<String, Long> allCounts = emptyRuleCategoryCounts();
        Map<String, Long> activeCounts = emptyRuleCategoryCounts();
        List<FraudRule> allRules = fraudRuleEngine.allRules();

        allRules.stream()
                .filter(java.util.Objects::nonNull)
                .map(rule -> FraudRuleCategory.forRuleName(rule.name()))
                .forEach(category -> incrementCategoryCount(allCounts, category));

        List<FraudRule> activeRules = fraudRuleEngine.activeRules();
        activeRules.stream()
                .filter(java.util.Objects::nonNull)
                .map(rule -> FraudRuleCategory.forRuleName(rule.name()))
                .forEach(category -> incrementCategoryCount(activeCounts, category));

        return new RuleStatsResponse(
                allRules.size(),
                activeRules.size(),
                Map.copyOf(allCounts),
                Map.copyOf(activeCounts));
    }

    private Map<String, Long> emptyRuleCategoryCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (FraudRuleCategory category : FraudRuleCategory.values()) {
            counts.put(category.label(), 0L);
        }
        return counts;
    }

    private void incrementCategoryCount(Map<String, Long> counts, FraudRuleCategory category) {
        FraudRuleCategory safeCategory = category == null ? FraudRuleCategory.OTHER : category;
        counts.merge(safeCategory.label(), 1L, Long::sum);
    }


    @Transactional(readOnly = true)
    public EvaluationStatsResponse stats() {
        Map<String, Long> counts = analyticsRepository.countGroupedByDecision().stream()
                .collect(Collectors.toMap(DecisionCount::decision, DecisionCount::count));

        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        Double avgScore = analyticsRepository.findAverageRiskScore();

        return new EvaluationStatsResponse(
                total,
                counts.getOrDefault("APPROVED", 0L),
                counts.getOrDefault("FLAGGED", 0L),
                counts.getOrDefault("BLOCKED", 0L),
                avgScore != null ? avgScore : 0.0
        );
    }
}
