package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.projection.DecisionCount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface FraudEvaluationAnalyticsRepository extends JpaRepository<FraudEvaluationEntity, UUID> {

    long countByDecision(String decision);

    @Query("SELECT AVG(e.riskScore) FROM FraudEvaluationEntity e")
    Double findAverageRiskScore();

    @Query("SELECT new com.fraudengine.persistence.projection.DecisionCount(e.decision, COUNT(e)) FROM FraudEvaluationEntity e GROUP BY e.decision")
    List<DecisionCount> countGroupedByDecision();
}
