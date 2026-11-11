package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.ProposalStatus;
import com.fraudengine.persistence.entity.SystemChangeProposalEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SystemChangeProposalRepository extends JpaRepository<SystemChangeProposalEntity, UUID> {

    Page<SystemChangeProposalEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<SystemChangeProposalEntity> findAllByStatusOrderByCreatedAtDesc(ProposalStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select proposal from SystemChangeProposalEntity proposal where proposal.id = :id")
    Optional<SystemChangeProposalEntity> findByIdForUpdate(@Param("id") UUID id);
}
