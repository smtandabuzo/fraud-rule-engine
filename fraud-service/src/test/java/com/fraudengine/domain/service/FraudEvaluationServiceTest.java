package com.fraudengine.domain.service;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import com.fraudengine.kafka.producer.FraudEvaluationEventPublisher;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FraudEvaluationServiceTest {

    @Mock FraudRuleEngine fraudRuleEngine;
    @Mock FraudEvaluationRepository fraudEvaluationRepository;
    @Mock FraudEvaluationMapper fraudEvaluationMapper;
    @Mock FraudEvaluationEventPublisher eventPublisher;

    @InjectMocks FraudEvaluationService service;

    private FraudEvaluationEntity sampleEntity;

    @BeforeEach
    void setUp() {
        sampleEntity = new FraudEvaluationEntity();
        sampleEntity.setId(UUID.randomUUID());
        sampleEntity.setTransactionId("txn-001");
        sampleEntity.setDecision("APPROVED");
        sampleEntity.setRiskScore(10);
        sampleEntity.setEvaluatedAt(Instant.now());
        sampleEntity.setRuleResults(List.of());
    }

    @Test
    void evaluate_newTransaction_persistsAndPublishesEvent() {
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
        verify(eventPublisher).publish(any(FraudEvaluation.class));
    }

    @Test
    void evaluate_duplicateTransactionId_throwsAlreadyProcessedException() {
        var transaction = TransactionFixtures.standard();
        when(fraudEvaluationRepository.existsByTransactionId(transaction.transactionId())).thenReturn(true);

        assertThatThrownBy(() -> service.evaluate(transaction))
                .isInstanceOf(TransactionAlreadyProcessedException.class)
                .hasMessageContaining(transaction.transactionId());

        verify(fraudRuleEngine, never()).evaluate(any());
        verify(eventPublisher, never()).publish(any());
    }

    @Test
    void findById_existingId_returnsEntity() {
        UUID id = sampleEntity.getId();
        when(fraudEvaluationRepository.findById(id)).thenReturn(Optional.of(sampleEntity));

        FraudEvaluationEntity result = service.findById(id);

        assertThat(result).isSameAs(sampleEntity);
    }

    @Test
    void findById_unknownId_throwsNotFoundException() {
        UUID id = UUID.randomUUID();
        when(fraudEvaluationRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(EvaluationNotFoundException.class);
    }

    @Test
    void findAll_noFilters_delegatesToFindAll() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Pageable.class))).thenReturn(page);

        Page<FraudEvaluationEntity> result = service.findAll(null, null, Pageable.unpaged());

        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void findAll_withDecisionFilter_delegatesToFindByDecision() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findByDecision(eq("BLOCKED"), any(Pageable.class))).thenReturn(page);

        service.findAll("blocked", null, Pageable.unpaged());

        verify(fraudEvaluationRepository).findByDecision("BLOCKED", Pageable.unpaged());
    }

    @Test
    void findAll_withCustomerIdFilter_delegatesToFindByCustomerId() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findByCustomerId(eq("CUST001"), any(Pageable.class))).thenReturn(page);

        service.findAll(null, "CUST001", Pageable.unpaged());

        verify(fraudEvaluationRepository).findByCustomerId("CUST001", Pageable.unpaged());
    }

    @Test
    void findAll_withBothFilters_delegatesToFindByCustomerIdAndDecision() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findByCustomerIdAndDecision(eq("CUST001"), eq("FLAGGED"), any(Pageable.class)))
                .thenReturn(page);

        service.findAll("flagged", "CUST001", Pageable.unpaged());

        verify(fraudEvaluationRepository).findByCustomerIdAndDecision("CUST001", "FLAGGED", Pageable.unpaged());
    }
}
