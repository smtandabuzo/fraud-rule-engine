package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.RuleConfigResponse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Immutable fingerprint of the authoritative rule configuration at proposal
 * creation. Including updatedAt detects changes even when values are restored.
 * The configuration row is locked while capturing/comparing this fingerprint.
 */
final class AtmRuleConfigBaseline {
    private AtmRuleConfigBaseline() {}

    static boolean applies(String ruleName) {
        return "AMOUNT_THRESHOLD".equals(ruleName)
                || "TIME_OF_DAY".equals(ruleName)
                || "COUNTRY_BLOCKLIST".equals(ruleName);
    }

    static String capture(RuleConfigResponse config) {
        Objects.requireNonNull(config);
        Objects.requireNonNull(config.updatedAt(), "ATM config revision timestamp required");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            append(digest, config.ruleName());
            append(digest, Integer.toString(config.weight()));
            append(digest, Boolean.toString(config.enabled()));
            append(digest, config.updatedAt().toString());
            Map<String, String> sorted = new TreeMap<>(config.parameters());
            for (var entry : sorted.entrySet()) {
                append(digest, entry.getKey());
                append(digest, entry.getValue());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static void append(MessageDigest digest, String value) {
        byte[] data = Objects.requireNonNull(value).getBytes(StandardCharsets.UTF_8);
        // Length-prefix each component; never hash ambiguous concatenated strings.
        int size = data.length;
        digest.update(new byte[] {
                (byte) (size >>> 24), (byte) (size >>> 16),
                (byte) (size >>> 8), (byte) size
        });
        digest.update(data);
    }
}
