package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.persistence.repository.FraudEvaluationAnalyticsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
                .map(r -> new RuleMetadataResponse(r.name(), r.description(), r.maxScore()))
                .toList();
    }


    @Transactional(readOnly = true)
    public EvaluationStatsResponse stats() {
        Map<String, Long> counts = analyticsRepository.countGroupedByDecision().stream()
                .collect(Collectors.toMap(r -> (String) r[0], r -> (Long) r[1]));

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
