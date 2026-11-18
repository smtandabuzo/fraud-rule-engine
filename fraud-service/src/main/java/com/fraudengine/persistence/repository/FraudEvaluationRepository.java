package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.lang.Nullable;

import java.util.Optional;
import java.util.UUID;

public interface FraudEvaluationRepository extends
        JpaRepository<FraudEvaluationEntity, UUID>,
        JpaSpecificationExecutor<FraudEvaluationEntity> {

    boolean existsByTransactionId(String transactionId);

    Optional<FraudEvaluationEntity> findByTransactionId(String transactionId);

    // GET-by-ID maps the lazy rule result collection after the query-service
    // read-only transaction returns (Open Session in View is disabled).
    // Fetch the complete evaluation aggregate for this retrieval operation.
    @Override
    @EntityGraph(attributePaths = {"ruleResults"})
    Optional<FraudEvaluationEntity> findById(UUID id);

    @Override
    @EntityGraph(attributePaths = {"ruleResults"})
    Page<FraudEvaluationEntity> findAll(@Nullable Specification<FraudEvaluationEntity> spec, Pageable pageable);
}
