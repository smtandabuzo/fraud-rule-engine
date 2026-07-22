package com.fraudengine.kafka.producer;

import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.domain.model.FraudEvaluation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class FraudEvaluationEventPublisher {

    private final KafkaTemplate<String, FraudEvaluationCompleted> kafkaTemplate;

    public FraudEvaluationEventPublisher(KafkaTemplate<String, FraudEvaluationCompleted> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(FraudEvaluation evaluation) {
        FraudEvaluationCompleted event = FraudEvaluationCompleted.newBuilder()
                .setEvaluationId(evaluation.evaluationId())
                .setTransactionId(evaluation.transaction().transactionId())
                .setCustomerId(evaluation.transaction().customerId())
                .setDecision(evaluation.decision().decisionName())
                .setRiskScore(evaluation.riskScore())
                .setEvaluatedAt(evaluation.evaluatedAt())
                .build();

        kafkaTemplate.send(Topics.FRAUD_EVALUATION_COMPLETED, evaluation.transaction().transactionId(), event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish FraudEvaluationCompleted evaluationId={} transactionId={}",
                                evaluation.evaluationId(), evaluation.transaction().transactionId(), ex);
                    }
                });
    }
}
