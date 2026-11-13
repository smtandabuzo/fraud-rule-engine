package com.fraudengine.authorization;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence contract only. Transactional replay coordination is not yet wired.
 */
public interface AuthorizationReplayRepository extends JpaRepository<AuthorizationReplayEntity, String> {
}
