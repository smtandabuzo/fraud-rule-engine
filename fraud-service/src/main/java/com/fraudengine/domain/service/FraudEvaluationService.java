package com.fraudengine.domain.service;

import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.exception.CustomerScopeViolationException;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import com.fraudengine.kafka.producer.FraudEvaluationEventPublisher;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.mapper.FraudEvaluationMapper;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.persistence.specification.FraudEvaluationSpecifications;
import io.micrometer.observation.annotation.Observed;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
public class FraudEvaluationService {

    private final FraudRuleEngine fraudRuleEngine;
    private final FraudEvaluationRepository fraudEvaluationRepository;
    private final FraudEvaluationMapper fraudEvaluationMapper;
    private final FraudEvaluationEventPublisher eventPublisher;
    private final FraudMetrics fraudMetrics;

    public FraudEvaluationService(
            FraudRuleEngine fraudRuleEngine,
            FraudEvaluationRepository fraudEvaluationRepository,
            FraudEvaluationMapper fraudEvaluationMapper,
            FraudEvaluationEventPublisher eventPublisher,
            FraudMetrics fraudMetrics) {
        this.fraudRuleEngine = fraudRuleEngine;
        this.fraudEvaluationRepository = fraudEvaluationRepository;
        this.fraudEvaluationMapper = fraudEvaluationMapper;
        this.eventPublisher = eventPublisher;
        this.fraudMetrics = fraudMetrics;
    }

    @Observed(name = "fraud.evaluation", contextualName = "evaluate-transaction")
    @Transactional
    public FraudEvaluation evaluate(Transaction transaction) {
        MDC.put("transactionId", transaction.transactionId());
        MDC.put("customerId", maskCustomerId(transaction.customerId()));
        try {
            if (fraudEvaluationRepository.existsByTransactionId(transaction.transactionId())) {
                throw new TransactionAlreadyProcessedException(transaction.transactionId());
            }

            FraudRuleEngine.EngineResult engineResult = fraudRuleEngine.evaluate(transaction);

            FraudEvaluation evaluation = new FraudEvaluation(
                    UUID.randomUUID().toString(),
                    transaction,
                    engineResult.ruleResults(),
                    engineResult.totalScore(),
                    engineResult.decision(),
                    Instant.now()
            );

            fraudEvaluationRepository.save(fraudEvaluationMapper.toEntity(evaluation));
            eventPublisher.publish(evaluation);
            fraudMetrics.record(evaluation);

            log.info("evaluationId={} decision={} riskScore={}", evaluation.evaluationId(),
                    evaluation.decision().decisionName(), evaluation.riskScore());

            return evaluation;
        } finally {
            MDC.remove("transactionId");
            MDC.remove("customerId");
        }
    }

    @Transactional(readOnly = true)
    public FraudEvaluationEntity findById(UUID id, Set<String> allowedCustomerIds) {
        FraudEvaluationEntity entity = fraudEvaluationRepository.findById(id)
                .orElseThrow(() -> new EvaluationNotFoundException("Evaluation not found: " + id));
        if (isRestricted(allowedCustomerIds) && !allowedCustomerIds.contains(entity.getCustomerId())) {
            throw new CustomerScopeViolationException(entity.getCustomerId());
        }
        return entity;
    }

    @Transactional(readOnly = true)
    public Page<FraudEvaluationEntity> findAll(String decision, String customerId, Pageable pageable,
                                               Set<String> allowedCustomerIds) {
        boolean restricted = isRestricted(allowedCustomerIds);

        if (restricted && customerId != null && !allowedCustomerIds.contains(customerId)) {
            throw new CustomerScopeViolationException(customerId);
        }

        Specification<FraudEvaluationEntity> spec = Specification.where(null);
        if (restricted)         spec = spec.and(FraudEvaluationSpecifications.customerInScope(allowedCustomerIds));
        if (customerId != null) spec = spec.and(FraudEvaluationSpecifications.hasCustomerId(customerId));
        if (decision != null)   spec = spec.and(FraudEvaluationSpecifications.hasDecision(decision.toUpperCase()));

        return fraudEvaluationRepository.findAll(spec, pageable);
    }

    private boolean isRestricted(Set<String> allowedCustomerIds) {
        return allowedCustomerIds != null && !allowedCustomerIds.isEmpty();
    }

    // POPIA: customer IDs are PII — log only a masked form for correlation, never the full value
    private static String maskCustomerId(String id) {
        if (id == null || id.length() <= 4) return "***";
        return id.substring(0, 2) + "***" + id.substring(id.length() - 2);
    }
}
