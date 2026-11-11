package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.ApiKeyMetadataResponse;
import com.fraudengine.api.dto.response.ApiKeyRotationResponse;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.persistence.entity.ApiKeyEntity;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import com.fraudengine.security.CurrentActorContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyAdminService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int KEY_BYTES = 32;

    private final ApiKeyRepository apiKeyRepository;
    private final PasswordEncoder passwordEncoder;
    private final SystemAuditEventService auditEventService;
    private final CurrentActorContext actorContext;

    @Transactional
    public ApiKeyRotationResponse rotate(String clientName) {
        actorContext.requireAnyRole("ADMIN");
        ApiKeyEntity entity = apiKeyRepository.findByClientName(clientName)
                .orElseThrow(() -> new EvaluationNotFoundException("API key not found for client: " + clientName));
        Map<String, Object> before = keyState(entity);

        String newRawKey = generateKey();
        entity.setKeyHash(passwordEncoder.encode(newRawKey));
        apiKeyRepository.save(entity);
        Map<String, Object> after = keyState(entity);
        after.put("rotated", true);
        auditEventService.record("KEY_ROTATED", clientName, before, after);

        log.info("Rotated API key for client '{}'", clientName);
        return new ApiKeyRotationResponse(clientName, newRawKey, Instant.now());
    }

    @Transactional
    public ApiKeyRotationResponse provision(String clientName, String role, Set<String> allowedCustomerIds) {
        actorContext.requireAnyRole("ADMIN");
        if (apiKeyRepository.findByClientName(clientName).isPresent()) {
            throw new IllegalArgumentException("Client '" + clientName + "' already exists — use rotate to update the key");
        }

        String newRawKey = generateKey();
        ApiKeyEntity entity = new ApiKeyEntity();
        entity.setClientName(clientName);
        entity.setKeyHash(passwordEncoder.encode(newRawKey));
        entity.setRole(role);
        entity.setActive(true);
        if (allowedCustomerIds != null) {
            entity.setAllowedCustomerIds(new HashSet<>(allowedCustomerIds));
        }
        apiKeyRepository.save(entity);
        auditEventService.record("KEY_PROVISIONED", clientName, Map.of(), keyState(entity));

        log.info("Provisioned API key for client '{}' with role '{}'", clientName, role);
        return new ApiKeyRotationResponse(clientName, newRawKey, Instant.now());
    }

    @Transactional
    public ApiKeyMetadataResponse setActive(String clientName, boolean active) {
        actorContext.requireAnyRole("ADMIN");
        ApiKeyEntity entity = apiKeyRepository.findByClientName(clientName)
                .orElseThrow(() -> new EvaluationNotFoundException("API key not found for client: " + clientName));
        Map<String, Object> before = keyState(entity);

        entity.setActive(active);
        apiKeyRepository.save(entity);
        auditEventService.record("KEY_STATUS_CHANGED", clientName, before, keyState(entity));

        log.info("Set API key for client '{}' active={}", clientName, active);
        return toMetadata(entity);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyMetadataResponse> listAll() {
        actorContext.requireAnyRole("ADMIN");
        return apiKeyRepository.findAll().stream()
                .map(this::toMetadata)
                .toList();
    }

    private ApiKeyMetadataResponse toMetadata(ApiKeyEntity e) {
        return new ApiKeyMetadataResponse(
                e.getId(), e.getClientName(), e.getRole(), e.isActive(),
                Set.copyOf(e.getAllowedCustomerIds()), e.getCreatedAt(), e.getLastUsedAt());
    }

    private Map<String, Object> keyState(ApiKeyEntity entity) {
        return new java.util.LinkedHashMap<>(Map.of(
                "clientName", entity.getClientName(),
                "role", entity.getRole(),
                "active", entity.isActive(),
                "allowedCustomerIds", Set.copyOf(entity.getAllowedCustomerIds())));
    }

    private static String generateKey() {
        byte[] bytes = new byte[KEY_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
