package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.SystemAuditEventEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.UUID;

public interface SystemAuditEventRepository extends Repository<SystemAuditEventEntity, UUID> {

    SystemAuditEventEntity save(SystemAuditEventEntity event);

    Page<SystemAuditEventEntity> findAllByOrderByOccurredAtDesc(Pageable pageable);
}
