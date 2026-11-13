package com.fraudengine.domain.service;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.mapper.FraudEvaluationMapper;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FraudEvaluationServiceTest {

    @Mock FraudRuleEngine fraudRuleEngine;
    @Mock FraudEvaluationRepository fraudEvaluationRepository;
    @Mock FraudEvaluationMapper fraudEvaluationMapper;
    @Mock FraudEvaluationOutboxRepository outboxRepository;
    @Mock FraudMetrics fraudMetrics;

    @InjectMocks FraudEvaluationService service;

    private FraudEvaluationEntity sampleEntity;

    @BeforeEach
    void setUp() {
        sampleEntity = FraudEvaluationEntity.builder()
                .id(UUID.randomUUID())
                .transactionId("txn-001")
                .customerId("CUST001")
                .decision("APPROVED")
                .riskScore(10)
                .evaluatedAt(Instant.now())
                .build();
    }


    @Test
    void evaluate_newTransaction_persistsEvaluationAndOutboxEvent() {
        var transaction = TransactionFixtures.standard();
        var engineResult = new FraudRuleEngine.EngineResult(
                List.of(new RuleResult("AMOUNT_THRESHOLD", false, 0, "ok")),
                0,
                new FraudDecision.Approved(0, "No fraud indicators detected")
        );

        when(fraudEvaluationRepository.existsByTransactionId(transaction.transactionId())).thenReturn(false);
        when(fraudRuleEngine.evaluate(transaction)).thenReturn(engineResult);
        when(fraudEvaluationMapper.toEntity(any(FraudEvaluation.class))).thenReturn(sampleEntity);
        when(fraudEvaluationRepository.save(sampleEntity)).thenReturn(sampleEntity);

        FraudEvaluation result = service.evaluate(transaction);

        assertThat(result).isNotNull();
        assertThat(result.decision()).isInstanceOf(FraudDecision.Approved.class);
        verify(fraudEvaluationRepository).save(sampleEntity);
        verify(outboxRepository).save(any(FraudEvaluationOutboxEntity.class));
        verify(fraudMetrics).record(any(FraudEvaluation.class));
    }

    @Test
    void evaluate_duplicateTransactionId_throwsAlreadyProcessedException() {
        var transaction = TransactionFixtures.standard();
        when(fraudEvaluationRepository.existsByTransactionId(transaction.transactionId())).thenReturn(true);

        assertThatThrownBy(() -> service.evaluate(transaction))
                .isInstanceOf(TransactionAlreadyProcessedException.class)
                .hasMessageContaining(transaction.transactionId());

        verify(fraudRuleEngine, never()).evaluate(any());
        verify(outboxRepository, never()).save(any());
    }

}
