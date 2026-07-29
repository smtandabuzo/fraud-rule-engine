package com.fraudengine.config;

import com.fraudengine.persistence.entity.RuleConfigEntity;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@Order(2)
public class RuleConfigSeeder implements ApplicationRunner {

    private record RuleDefault(String name, int weight, Map<String, String> params) {}

    private static final List<RuleDefault> DEFAULTS = List.of(
        new RuleDefault("AMOUNT_THRESHOLD",       50, Map.of("threshold", "50000")),
        new RuleDefault("VELOCITY_CHECK",         40, Map.of("window-seconds", "60", "max-transactions", "5")),
        new RuleDefault("COUNTRY_BLOCKLIST",      80, Map.of("blocked-countries", "NG,KP,IR")),
        new RuleDefault("MERCHANT_RISK",          35, Map.of("high-risk-categories", "7995,6211,4829")),
        new RuleDefault("TIME_OF_DAY",            20, Map.of("start-hour", "0", "end-hour", "5")),
        new RuleDefault("GEOGRAPHIC_ANOMALY",     45, Map.of()),
        new RuleDefault("DUPLICATE_DETECTION",    55, Map.of("window-seconds", "300")),
        new RuleDefault("NEW_ACCOUNT_HIGH_VALUE", 40, Map.of("threshold", "10000")),
        new RuleDefault("IDEMPOTENCY_CHECK",      60, Map.of())
    );

    private final RuleConfigRepository ruleConfigRepository;

    @Override
    public void run(ApplicationArguments args) {
        for (RuleDefault rule : DEFAULTS) {
            if (!ruleConfigRepository.existsById(rule.name())) {
                ruleConfigRepository.save(new RuleConfigEntity(rule.name(), rule.weight(), true, rule.params()));
                log.info("Seeded rule config for '{}'", rule.name());
            }
        }
    }
}
