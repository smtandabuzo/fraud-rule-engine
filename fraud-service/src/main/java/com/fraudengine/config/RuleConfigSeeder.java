package com.fraudengine.config;

import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@Order(2)
public class RuleConfigSeeder implements ApplicationRunner {

    private static final Object[][] DEFAULTS = {
        { "AMOUNT_THRESHOLD",       50, Map.of("threshold", "50000") },
        { "VELOCITY_CHECK",         40, Map.of("window-seconds", "60", "max-transactions", "5") },
        { "COUNTRY_BLOCKLIST",      80, Map.of("blocked-countries", "NG,KP,IR") },
        { "MERCHANT_RISK",          35, Map.of("high-risk-categories", "7995,6211,4829") },
        { "TIME_OF_DAY",            20, Map.of("start-hour", "0", "end-hour", "5") },
        { "GEOGRAPHIC_ANOMALY",     45, Map.of() },
        { "DUPLICATE_DETECTION",    55, Map.of("window-seconds", "300") },
        { "NEW_ACCOUNT_HIGH_VALUE", 40, Map.of("threshold", "10000") },
        { "IDEMPOTENCY_CHECK",      60, Map.of() },
    };

    private final RuleConfigRepository ruleConfigRepository;

    @Override
    public void run(ApplicationArguments args) {
        for (Object[] row : DEFAULTS) {
            String name = (String) row[0];
            int weight = (int) row[1];
            @SuppressWarnings("unchecked")
            Map<String, String> params = (Map<String, String>) row[2];

            if (!ruleConfigRepository.existsById(name)) {
                ruleConfigRepository.save(new RuleConfigEntity(name, weight, true, params));
                log.info("Seeded rule config for '{}'", name);
            }
        }
    }
}
