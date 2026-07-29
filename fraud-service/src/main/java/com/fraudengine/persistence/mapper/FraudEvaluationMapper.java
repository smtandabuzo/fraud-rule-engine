package com.fraudengine.persistence.mapper;

import com.fraudengine.api.dto.response.FraudEvaluationResponse;
import com.fraudengine.api.dto.response.RuleResultResponse;
import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.entity.RuleResultEntity;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class FraudEvaluationMapper {

    public FraudEvaluationEntity toEntity(FraudEvaluation domain) {
        FraudEvaluationEntity entity = FraudEvaluationEntity.builder()
                .id(UUID.fromString(domain.evaluationId()))
                .transactionId(domain.transaction().transactionId())
                .externalRef(domain.transaction().externalRef())
                .customerId(domain.transaction().customerId())
                .accountId(domain.transaction().accountId())
                .merchantId(domain.transaction().merchantId())
                .amount(domain.transaction().amount())
                .currency(domain.transaction().currency())
                .decision(domain.decision().decisionName())
                .riskScore(domain.riskScore())
                .evaluatedAt(domain.evaluatedAt())
                .build();

        List<RuleResultEntity> ruleResultEntities = domain.ruleResults().stream()
                .map(r -> toRuleResultEntity(r, entity, domain))
                .toList();
        entity.getRuleResults().addAll(ruleResultEntities);

        return entity;
    }

    private RuleResultEntity toRuleResultEntity(RuleResult domain, FraudEvaluationEntity parent, FraudEvaluation evaluation) {
        RuleResultEntity entity = new RuleResultEntity();
        entity.setEvaluation(parent);
        entity.setRuleName(domain.ruleName());
        entity.setTriggered(domain.triggered());
        entity.setScore(domain.score());
        entity.setReason(domain.reason());
        entity.setEvaluatedAt(evaluation.evaluatedAt());
        return entity;
    }

    public FraudEvaluationResponse toResponse(FraudEvaluationEntity entity) {
        return new FraudEvaluationResponse(
                entity.getId().toString(),
                entity.getTransactionId(),
                entity.getCustomerId(),
                entity.getDecision(),
                entity.getRiskScore(),
                entity.getEvaluatedAt(),
                entity.getRuleResults().stream().map(this::toRuleResultResponse).toList()
        );
    }

    public FraudEvaluationResponse toResponse(FraudEvaluation domain) {
        return new FraudEvaluationResponse(
                domain.evaluationId(),
                domain.transaction().transactionId(),
                domain.transaction().customerId(),
                domain.decision().decisionName(),
                domain.riskScore(),
                domain.evaluatedAt(),
                domain.ruleResults().stream()
                        .map(r -> new RuleResultResponse(r.ruleName(), r.triggered(), r.score(), r.reason()))
                        .toList()
        );
    }

    private RuleResultResponse toRuleResultResponse(RuleResultEntity entity) {
        return new RuleResultResponse(entity.getRuleName(), entity.isTriggered(), entity.getScore(), entity.getReason());
    }
}
