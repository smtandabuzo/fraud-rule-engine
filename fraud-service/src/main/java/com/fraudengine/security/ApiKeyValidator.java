package com.fraudengine.security;

import com.fraudengine.persistence.entity.ApiKeyEntity;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Every request obtains the CURRENT active-key rows and CURRENT role/scope.
 * The small local fast path skips BCrypt only when this exact raw secret has
 * already passed BCrypt against the *identical currently active stored hash*.
 *
 * Cache keys are HMAC-SHA256(raw credential) under a random per-process key;
 * neither plaintext credentials, credential-derived unkeyed digests, roles nor
 * customer scopes are retained. Revocation/rotation is immediate at the next
 * authoritative active-key query (subject to normal database consistency).
 * No TTL-based authorization, distributed state or fail-open fallback.
 */
@Component
@RequiredArgsConstructor
public class ApiKeyValidator {

    private static final int MAX_VERIFIED_FINGERPRINTS = 256;
    private final ApiKeyRepository apiKeyRepository;
    private final PasswordEncoder passwordEncoder;
    private final MeterRegistry meterRegistry;

    private final byte[] hmacSecret = newSecret();
    // Access-order eviction caps memory, including attacker-generated keys.
    private final Map<String, String> verifiedHashes = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> entry) {
            return size() > MAX_VERIFIED_FINGERPRINTS;
        }
    };

    public Optional<ValidatedApiKey> validate(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return Optional.empty();
        }
        long started = System.nanoTime();
        try {
            long queryStarted = System.nanoTime();
            List<ApiKeyEntity> activeKeys = apiKeyRepository.findByActiveTrue();
            meterRegistry.timer("fraud.auth.api_key.db.duration")
                    .record(System.nanoTime() - queryStarted, TimeUnit.NANOSECONDS);

            long verificationStarted = System.nanoTime();
            try {
                String fingerprint = fingerprint(rawKey);
                String trustedHash;
                synchronized (verifiedHashes) {
                    trustedHash = verifiedHashes.get(fingerprint);
                }

                // Even a previously verified key cannot authorize against stale
                // roles/scopes, inactive keys, or a rotated stored hash.
                if (trustedHash != null) {
                    for (ApiKeyEntity candidate : activeKeys) {
                        if (trustedHash.equals(candidate.getKeyHash())) {
                            return Optional.of(toPrincipal(candidate));
                        }
                    }
                    synchronized (verifiedHashes) {
                        verifiedHashes.remove(fingerprint, trustedHash);
                    }
                }

                for (ApiKeyEntity candidate : activeKeys) {
                    if (passwordEncoder.matches(rawKey, candidate.getKeyHash())) {
                        synchronized (verifiedHashes) {
                            verifiedHashes.put(fingerprint, candidate.getKeyHash());
                        }
                        return Optional.of(toPrincipal(candidate));
                    }
                }
                return Optional.empty();
            } finally {
                meterRegistry.timer("fraud.auth.api_key.verify.duration")
                        .record(System.nanoTime() - verificationStarted, TimeUnit.NANOSECONDS);
            }
        } finally {
            meterRegistry.timer("fraud.auth.api_key.total.duration")
                    .record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
        }
    }

    private static ValidatedApiKey toPrincipal(ApiKeyEntity entity) {
        return new ValidatedApiKey(
                entity.getClientName(), entity.getRole(),
                entity.getAllowedCustomerIds().isEmpty() ? null : Set.copyOf(entity.getAllowedCustomerIds()));
    }

    private String fingerprint(String rawKey) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacSecret, "HmacSHA256"));
            return java.util.HexFormat.of().formatHex(mac.doFinal(rawKey.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException error) {
            // No insecure fallback: unavailable crypto means authentication fails.
            throw new IllegalStateException("API key authentication unavailable");
        }
    }

    private static byte[] newSecret() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return secret;
    }
}
