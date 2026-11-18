package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.RuleConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface RuleConfigRepository extends JpaRepository<RuleConfigEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select config from RuleConfigEntity config where config.ruleName = :name")
    Optional<RuleConfigEntity> findByRuleNameForUpdate(@Param("name") String name);
}
