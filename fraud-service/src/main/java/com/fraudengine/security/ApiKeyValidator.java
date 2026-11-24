package com.fraudengine.security;

import com.fraudengine.persistence.repository.ApiKeyRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Authentication remains authoritative for every request. Fixed-name aggregate
 * timers expose database retrieval versus password verification cost without
 * retaining credentials, client identifiers, hashes or request attributes.
 */
@Component
@RequiredArgsConstructor
public class ApiKeyValidator {

    private final ApiKeyRepository apiKeyRepository;
    private final PasswordEncoder passwordEncoder;
    private final MeterRegistry meterRegistry;

    public Optional<ValidatedApiKey> validate(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return Optional.empty();
        }
        long started = System.nanoTime();
        try {
            long queryStarted = System.nanoTime();
            var activeKeys = apiKeyRepository.findByActiveTrue();
            meterRegistry.timer("fraud.auth.api_key.db.duration")
                    .record(System.nanoTime() - queryStarted, TimeUnit.NANOSECONDS);

            long verificationStarted = System.nanoTime();
            try {
                return activeKeys.stream()
                        .filter(key -> passwordEncoder.matches(rawKey, key.getKeyHash()))
                        .findFirst()
                        .map(key -> new ValidatedApiKey(
                                key.getClientName(),
                                key.getRole(),
                                key.getAllowedCustomerIds().isEmpty() ? null : Set.copyOf(key.getAllowedCustomerIds())));
            } finally {
                meterRegistry.timer("fraud.auth.api_key.verify.duration")
                        .record(System.nanoTime() - verificationStarted, TimeUnit.NANOSECONDS);
            }
        } finally {
            meterRegistry.timer("fraud.auth.api_key.total.duration")
                    .record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
        }
    }
}
