package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.ApiKeyMetadataResponse;
import com.fraudengine.api.dto.response.ApiKeyRotationResponse;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.persistence.entity.ApiKeyEntity;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyAdminService {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int KEY_BYTES = 32;

    private final ApiKeyRepository apiKeyRepository;

    @Transactional
    public ApiKeyRotationResponse rotate(String clientName) {
        ApiKeyEntity entity = apiKeyRepository.findByClientName(clientName)
                .orElseThrow(() -> new EvaluationNotFoundException("API key not found for client: " + clientName));

        String newRawKey = generateKey();
        entity.setKeyHash(ENCODER.encode(newRawKey));
        apiKeyRepository.save(entity);

        log.info("Rotated API key for client '{}'", clientName);
        return new ApiKeyRotationResponse(clientName, newRawKey, Instant.now());
    }

    @Transactional
    public ApiKeyRotationResponse provision(String clientName, String role, Set<String> allowedCustomerIds) {
        if (apiKeyRepository.findByClientName(clientName).isPresent()) {
            throw new IllegalArgumentException("Client '" + clientName + "' already exists — use rotate to update the key");
        }

        String newRawKey = generateKey();
        ApiKeyEntity entity = new ApiKeyEntity();
        entity.setClientName(clientName);
        entity.setKeyHash(ENCODER.encode(newRawKey));
        entity.setRole(role);
        entity.setActive(true);
        if (allowedCustomerIds != null) {
            entity.setAllowedCustomerIds(new HashSet<>(allowedCustomerIds));
        }
        apiKeyRepository.save(entity);

        log.info("Provisioned API key for client '{}' with role '{}'", clientName, role);
        return new ApiKeyRotationResponse(clientName, newRawKey, Instant.now());
    }

    @Transactional
    public ApiKeyMetadataResponse setActive(String clientName, boolean active) {
        ApiKeyEntity entity = apiKeyRepository.findByClientName(clientName)
                .orElseThrow(() -> new EvaluationNotFoundException("API key not found for client: " + clientName));

        entity.setActive(active);
        apiKeyRepository.save(entity);

        log.info("Set API key for client '{}' active={}", clientName, active);
        return toMetadata(entity);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyMetadataResponse> listAll() {
        return apiKeyRepository.findAll().stream()
                .map(this::toMetadata)
                .toList();
    }

    private ApiKeyMetadataResponse toMetadata(ApiKeyEntity e) {
        return new ApiKeyMetadataResponse(
                e.getId(), e.getClientName(), e.getRole(), e.isActive(),
                Set.copyOf(e.getAllowedCustomerIds()), e.getCreatedAt(), e.getLastUsedAt());
    }

    private static String generateKey() {
        byte[] bytes = new byte[KEY_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
