package com.fraudengine.domain.service;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.engine.FraudRuleEngine;
import com.fraudengine.exception.CustomerScopeViolationException;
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
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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

        FraudEvaluationEntity result = service.findById(id, null);

        assertThat(result).isSameAs(sampleEntity);
    }

    @Test
    void findById_unknownId_throwsNotFoundException() {
        UUID id = UUID.randomUUID();
        when(fraudEvaluationRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(id, null))
                .isInstanceOf(EvaluationNotFoundException.class);
    }

    @Test
    void findById_scopedClient_inScopeCustomer_returnsEntity() {
        UUID id = sampleEntity.getId();
        when(fraudEvaluationRepository.findById(id)).thenReturn(Optional.of(sampleEntity));

        FraudEvaluationEntity result = service.findById(id, Set.of("CUST001"));

        assertThat(result).isSameAs(sampleEntity);
    }

    @Test
    void findById_scopedClient_outOfScopeCustomer_throwsScopeViolation() {
        UUID id = sampleEntity.getId();
        when(fraudEvaluationRepository.findById(id)).thenReturn(Optional.of(sampleEntity));

        assertThatThrownBy(() -> service.findById(id, Set.of("CUST-OTHER")))
                .isInstanceOf(CustomerScopeViolationException.class)
                .hasMessageContaining("CUST001");
    }

    @Test
    void findAll_noFilters_returnsResults() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        Page<FraudEvaluationEntity> result = service.findAll(null, null, Pageable.unpaged(), null);

        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void findAll_withDecisionFilter_returnsResults() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        Page<FraudEvaluationEntity> result = service.findAll("blocked", null, Pageable.unpaged(), null);

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(fraudEvaluationRepository).findAll(any(Specification.class), eq(Pageable.unpaged()));
    }

    @Test
    void findAll_withCustomerIdFilter_returnsResults() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        service.findAll(null, "CUST001", Pageable.unpaged(), null);

        verify(fraudEvaluationRepository).findAll(any(Specification.class), eq(Pageable.unpaged()));
    }

    @Test
    void findAll_withBothFilters_returnsResults() {
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        service.findAll("flagged", "CUST001", Pageable.unpaged(), null);

        verify(fraudEvaluationRepository).findAll(any(Specification.class), eq(Pageable.unpaged()));
    }

    @Test
    void findAll_scopedClient_noFilters_returnsResults() {
        Set<String> scope = Set.of("CUST001", "CUST002");
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        Page<FraudEvaluationEntity> result = service.findAll(null, null, Pageable.unpaged(), scope);

        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void findAll_scopedClient_decisionFilter_returnsResults() {
        Set<String> scope = Set.of("CUST001");
        Page<FraudEvaluationEntity> page = new PageImpl<>(List.of(sampleEntity));
        when(fraudEvaluationRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        service.findAll("blocked", null, Pageable.unpaged(), scope);

        verify(fraudEvaluationRepository).findAll(any(Specification.class), eq(Pageable.unpaged()));
    }

    @Test
    void findAll_scopedClient_outOfScopeCustomerFilter_throwsScopeViolation() {
        assertThatThrownBy(() -> service.findAll(null, "CUST-OTHER", Pageable.unpaged(), Set.of("CUST001")))
                .isInstanceOf(CustomerScopeViolationException.class)
                .hasMessageContaining("CUST-OTHER");
    }
}
