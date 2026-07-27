package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.RuleConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RuleConfigRepository extends JpaRepository<RuleConfigEntity, String> {}
