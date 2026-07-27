package com.fraudengine.config;

import com.fraudengine.persistence.entity.ApiKeyEntity;
import com.fraudengine.persistence.repository.ApiKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Idempotent API key bootstrap.
 *
 * Each client is seeded only when its corresponding environment variable is present
 * and the client does not already exist in the database. No plaintext key is ever
 * stored in source code.
 *
 * Environment variables (set via Vault + ESO in Kubernetes, or .env locally):
 *   API_KEY_FRAUD_OPERATIONS   — FRAUD_ANALYST  (fraud operations team)
 *   API_KEY_RISK_MANAGEMENT    — RISK_MANAGER   (risk management team)
 *   API_KEY_COMPLIANCE_AUDIT   — AUDITOR        (compliance / internal audit)
 *   API_KEY_PAYMENT_GATEWAY    — SYSTEM         (upstream payment gateway)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyDataSeeder implements ApplicationRunner {

    private static final String[][] SEED_DEFINITIONS = {
        { "fraud-operations", "API_KEY_FRAUD_OPERATIONS", "FRAUD_ANALYST" },
        { "risk-management",  "API_KEY_RISK_MANAGEMENT",  "RISK_MANAGER"  },
        { "compliance-audit", "API_KEY_COMPLIANCE_AUDIT", "AUDITOR"       },
        { "payment-gateway",  "API_KEY_PAYMENT_GATEWAY",  "SYSTEM"        },
    };

    private final ApiKeyRepository apiKeyRepository;
    private final Environment environment;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public void run(ApplicationArguments args) {
        for (String[] def : SEED_DEFINITIONS) {
            String clientName = def[0];
            String envVar     = def[1];
            String role       = def[2];

            String rawKey = environment.getProperty(envVar);
            if (rawKey == null || rawKey.isBlank()) {
                log.debug("Skipping seed for '{}' — {} not set", clientName, envVar);
                continue;
            }

            if (apiKeyRepository.findByClientName(clientName).isPresent()) {
                log.debug("API key for '{}' already exists — skipping", clientName);
                continue;
            }

            ApiKeyEntity key = new ApiKeyEntity();
            key.setClientName(clientName);
            key.setKeyHash(passwordEncoder.encode(rawKey));
            key.setActive(true);
            key.setRole(role);
            apiKeyRepository.save(key);
            log.info("Seeded API key for client '{}' with role '{}'", clientName, role);
        }
    }
}
