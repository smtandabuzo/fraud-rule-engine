package com.fraudengine.domain.service;

import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import com.fraudengine.persistence.mapper.FraudEvaluationMapper;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import io.micrometer.observation.annotation.Observed;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
public class FraudEvaluationService {

    private final FraudRuleEngine fraudRuleEngine;
    private final FraudEvaluationRepository fraudEvaluationRepository;
    private final FraudEvaluationMapper fraudEvaluationMapper;
    private final FraudEvaluationOutboxRepository outboxRepository;
    private final FraudMetrics fraudMetrics;

    public FraudEvaluationService(
            FraudRuleEngine fraudRuleEngine,
            FraudEvaluationRepository fraudEvaluationRepository,
            FraudEvaluationMapper fraudEvaluationMapper,
            FraudEvaluationOutboxRepository outboxRepository,
            FraudMetrics fraudMetrics) {
        this.fraudRuleEngine = fraudRuleEngine;
        this.fraudEvaluationRepository = fraudEvaluationRepository;
        this.fraudEvaluationMapper = fraudEvaluationMapper;
        this.outboxRepository = outboxRepository;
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
            outboxRepository.save(new FraudEvaluationOutboxEntity(
                    UUID.randomUUID(),
                    UUID.fromString(evaluation.evaluationId()),
                    transaction.transactionId(),
                    transaction.customerId(),
                    evaluation.decision().decisionName(),
                    evaluation.riskScore(),
                    evaluation.evaluatedAt(),
                    Instant.now()
            ));
            fraudMetrics.record(evaluation);

            log.info("evaluationId={} decision={} riskScore={}", evaluation.evaluationId(),
                    evaluation.decision().decisionName(), evaluation.riskScore());

            return evaluation;
        } finally {
            MDC.remove("transactionId");
            MDC.remove("customerId");
        }
    }

    // POPIA: customer IDs are PII — log only a masked form for correlation, never the full value
    private static String maskCustomerId(String id) {
        if (id == null || id.length() <= 4) return "***";
        return id.substring(0, 2) + "***" + id.substring(id.length() - 2);
    }
}
