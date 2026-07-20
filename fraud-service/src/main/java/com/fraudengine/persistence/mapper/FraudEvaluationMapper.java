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
        FraudEvaluationEntity entity = new FraudEvaluationEntity();
        entity.setId(UUID.fromString(domain.evaluationId()));
        entity.setTransactionId(domain.transaction().transactionId());
        entity.setExternalRef(domain.transaction().externalRef());
        entity.setCustomerId(domain.transaction().customerId());
        entity.setAccountId(domain.transaction().accountId());
        entity.setMerchantId(domain.transaction().merchantId());
        entity.setAmount(domain.transaction().amount());
        entity.setCurrency(domain.transaction().currency());
        entity.setDecision(domain.decision().decisionName());
        entity.setRiskScore(domain.riskScore());
        entity.setEvaluatedAt(domain.evaluatedAt());

        List<RuleResultEntity> ruleResultEntities = domain.ruleResults().stream()
                .map(r -> toRuleResultEntity(r, entity, domain))
                .toList();
        entity.setRuleResults(ruleResultEntities);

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

    private RuleResultResponse toRuleResultResponse(RuleResultEntity entity) {
        return new RuleResultResponse(entity.getRuleName(), entity.isTriggered(), entity.getScore(), entity.getReason());
    }
}
