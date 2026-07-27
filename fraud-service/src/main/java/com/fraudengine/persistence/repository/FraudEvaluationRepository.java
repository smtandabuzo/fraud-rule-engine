package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface FraudEvaluationRepository extends JpaRepository<FraudEvaluationEntity, UUID> {

    boolean existsByTransactionId(String transactionId);

    Optional<FraudEvaluationEntity> findByTransactionId(String transactionId);

    @Override
    @EntityGraph(attributePaths = {"ruleResults"})
    Page<FraudEvaluationEntity> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"ruleResults"})
    Page<FraudEvaluationEntity> findByDecision(String decision, Pageable pageable);

    @EntityGraph(attributePaths = {"ruleResults"})
    Page<FraudEvaluationEntity> findByCustomerId(String customerId, Pageable pageable);

    @EntityGraph(attributePaths = {"ruleResults"})
    Page<FraudEvaluationEntity> findByCustomerIdAndDecision(String customerId, String decision, Pageable pageable);

    // ── Scoped queries (restricted clients) ──────────────────────────────────

    @EntityGraph(attributePaths = {"ruleResults"})
    @Query("SELECT e FROM FraudEvaluationEntity e WHERE e.customerId IN :allowedCustomerIds")
    Page<FraudEvaluationEntity> findAllInScope(
            @Param("allowedCustomerIds") Set<String> allowedCustomerIds, Pageable pageable);

    @EntityGraph(attributePaths = {"ruleResults"})
    @Query("SELECT e FROM FraudEvaluationEntity e WHERE e.decision = :decision AND e.customerId IN :allowedCustomerIds")
    Page<FraudEvaluationEntity> findByDecisionInScope(
            @Param("decision") String decision,
            @Param("allowedCustomerIds") Set<String> allowedCustomerIds, Pageable pageable);
}
