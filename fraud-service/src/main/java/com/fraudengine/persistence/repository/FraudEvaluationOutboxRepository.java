package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;

import java.util.UUID;

public interface FraudEvaluationOutboxRepository extends JpaRepository<FraudEvaluationOutboxEntity, UUID> {
    boolean existsByEvaluationId(UUID evaluationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select row from FraudEvaluationOutboxEntity row where row.id = :id")
    java.util.Optional<FraudEvaluationOutboxEntity> lockById(@Param("id") UUID id);

    long countByStatus(String status);

    @Query(value = "SELECT COALESCE(EXTRACT(EPOCH FROM (CURRENT_TIMESTAMP - MIN(created_at))), 0) FROM fraud_evaluation_outbox WHERE status IN ('PENDING', 'IN_FLIGHT')", nativeQuery = true)
    double oldestUnpublishedAgeSeconds();

    @Query(value = "SELECT * FROM fraud_evaluation_outbox WHERE (status = 'PENDING' AND next_attempt_at <= :now) OR (status = 'IN_FLIGHT' AND lease_expires_at <= :now) ORDER BY created_at LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<FraudEvaluationOutboxEntity> lockDue(@Param("now") Instant now, @Param("limit") int limit);
}
