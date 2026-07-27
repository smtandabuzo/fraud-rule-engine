package com.fraudengine.security;

import com.fraudengine.persistence.entity.ApiKeyEntity;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyValidator {

    // BCryptPasswordEncoder is stateless — instantiated directly to avoid a
    // circular dependency with SecurityConfig (which also needs this filter).
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    private final ApiKeyRepository apiKeyRepository;

    public Optional<ValidatedApiKey> validate(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return Optional.empty();
        }
        return apiKeyRepository.findByActiveTrue().stream()
                .filter(key -> ENCODER.matches(rawKey, key.getKeyHash()))
                .findFirst()
                .map(key -> new ValidatedApiKey(
                        key.getClientName(),
                        key.getRole(),
                        key.getAllowedCustomerIds().isEmpty() ? null : Set.copyOf(key.getAllowedCustomerIds())));
    }
}
