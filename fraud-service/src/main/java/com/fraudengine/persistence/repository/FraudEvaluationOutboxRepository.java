package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface FraudEvaluationOutboxRepository extends JpaRepository<FraudEvaluationOutboxEntity, UUID> {
    boolean existsByEvaluationId(UUID evaluationId);
}
