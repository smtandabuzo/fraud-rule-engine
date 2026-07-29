package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.entity.RuleResultEntity;
import com.fraudengine.persistence.specification.FraudEvaluationSpecifications;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// disabledWithoutDocker=true — TestcontainersExtension evaluates this as an ExecutionCondition
// *before* attempting to start any @Container, so Docker detection failures skip the test
// rather than failing the build. In CI/CD (or Docker Desktop), this test runs against
// real PostgreSQL via Testcontainers.
@DataJpaTest
@Testcontainers(disabledWithoutDocker = true)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class FraudEvaluationRepositoryTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("testdb")
            .withUsername("testuser")
            .withPassword("testpass");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired FraudEvaluationRepository repository;
    @Autowired FraudEvaluationAnalyticsRepository analyticsRepository;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        repository.saveAll(List.of(
                entity("txn-approved-1", "CUST001", "APPROVED", 10),
                entity("txn-approved-2", "CUST001", "APPROVED", 15),
                entity("txn-flagged-1",  "CUST002", "FLAGGED",  45),
                entity("txn-blocked-1",  "CUST001", "BLOCKED",  85),
                entity("txn-blocked-2",  "CUST003", "BLOCKED",  95)
        ));
    }

    @Test
    void existsByTransactionId_existingId_returnsTrue() {
        assertThat(repository.existsByTransactionId("txn-approved-1")).isTrue();
    }

    @Test
    void existsByTransactionId_unknownId_returnsFalse() {
        assertThat(repository.existsByTransactionId("txn-does-not-exist")).isFalse();
    }

    @Test
    void findAll_withDecisionSpec_returnsOnlyMatchingDecision() {
        Specification<FraudEvaluationEntity> spec = FraudEvaluationSpecifications.hasDecision("BLOCKED");
        Page<FraudEvaluationEntity> blocked = repository.findAll(spec, PageRequest.of(0, 10));

        assertThat(blocked.getTotalElements()).isEqualTo(2);
        assertThat(blocked.getContent()).extracting(FraudEvaluationEntity::getDecision).containsOnly("BLOCKED");
    }

    @Test
    void findAll_withCustomerIdSpec_returnsOnlyMatchingCustomer() {
        Specification<FraudEvaluationEntity> spec = FraudEvaluationSpecifications.hasCustomerId("CUST001");
        Page<FraudEvaluationEntity> results = repository.findAll(spec, PageRequest.of(0, 10));

        assertThat(results.getTotalElements()).isEqualTo(3);
    }

    @Test
    void findAll_withComposedSpec_filtersOnBoth() {
        Specification<FraudEvaluationEntity> spec = FraudEvaluationSpecifications.hasCustomerId("CUST001")
                .and(FraudEvaluationSpecifications.hasDecision("APPROVED"));
        Page<FraudEvaluationEntity> results = repository.findAll(spec, PageRequest.of(0, 10));

        assertThat(results.getTotalElements()).isEqualTo(2);
        assertThat(results.getContent()).extracting(FraudEvaluationEntity::getCustomerId).containsOnly("CUST001");
    }

    @Test
    void findAll_withDecisionSpec_paginated_respectsPageSize() {
        Specification<FraudEvaluationEntity> spec = FraudEvaluationSpecifications.hasDecision("APPROVED");
        Page<FraudEvaluationEntity> page = repository.findAll(spec, PageRequest.of(0, 1));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    @Test
    void analyticsRepository_countByDecision_returnsCorrectCount() {
        assertThat(analyticsRepository.countByDecision("BLOCKED")).isEqualTo(2);
        assertThat(analyticsRepository.countByDecision("APPROVED")).isEqualTo(2);
        assertThat(analyticsRepository.countByDecision("FLAGGED")).isEqualTo(1);
    }

    @Test
    void analyticsRepository_findAverageRiskScore_returnsCorrectAverage() {
        // scores: 10 + 15 + 45 + 85 + 95 = 250 / 5 = 50.0
        Double avg = analyticsRepository.findAverageRiskScore();
        assertThat(avg).isEqualTo(50.0);
    }

    @Test
    void analyticsRepository_countGroupedByDecision_groupsCorrectly() {
        var groups = analyticsRepository.countGroupedByDecision();
        assertThat(groups).hasSize(3);
    }

    @Test
    void findAll_withScopeSpec_returnsOnlyScopedCustomers() {
        Specification<FraudEvaluationEntity> spec = FraudEvaluationSpecifications.customerInScope(Set.of("CUST001", "CUST002"));
        Page<FraudEvaluationEntity> results = repository.findAll(spec, PageRequest.of(0, 10));

        assertThat(results.getTotalElements()).isEqualTo(4);
        assertThat(results.getContent()).extracting(FraudEvaluationEntity::getCustomerId).doesNotContain("CUST003");
    }

    @Test
    void findAll_withScopeAndDecisionSpec_filtersDecisionAndScope() {
        Specification<FraudEvaluationEntity> spec = FraudEvaluationSpecifications.customerInScope(Set.of("CUST001"))
                .and(FraudEvaluationSpecifications.hasDecision("BLOCKED"));
        Page<FraudEvaluationEntity> results = repository.findAll(spec, PageRequest.of(0, 10));

        assertThat(results.getTotalElements()).isEqualTo(1);
        assertThat(results.getContent().get(0).getCustomerId()).isEqualTo("CUST001");
        assertThat(results.getContent().get(0).getDecision()).isEqualTo("BLOCKED");
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private FraudEvaluationEntity entity(String txnId, String customerId, String decision, int riskScore) {
        FraudEvaluationEntity e = FraudEvaluationEntity.builder()
                .id(UUID.randomUUID())
                .transactionId(txnId)
                .externalRef("EXT-" + txnId)
                .customerId(customerId)
                .accountId("ACC001")
                .merchantId("MERCH001")
                .amount(BigDecimal.valueOf(1000))
                .currency("ZAR")
                .decision(decision)
                .riskScore(riskScore)
                .evaluatedAt(Instant.now())
                .build();

        RuleResultEntity rr = new RuleResultEntity();
        rr.setEvaluation(e);
        rr.setRuleName("AMOUNT_THRESHOLD");
        rr.setTriggered(false);
        rr.setScore(0);
        rr.setReason("ok");
        rr.setEvaluatedAt(Instant.now());
        e.getRuleResults().add(rr);

        return e;
    }
}
