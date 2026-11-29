package com.fraudengine.engine;

import java.util.Map;
import java.util.Set;

/** Immutable catalogue of the existing mandatory ATM-V1 controls.
 * This is metadata, not a runtime rule authoring or activation API.
 */
public final class AtmRuleRegistry {
    public record Definition(String name, FraudRuleCategory category, Set<String> parameterKeys) {
        public Definition {
            java.util.Objects.requireNonNull(name);
            java.util.Objects.requireNonNull(category);
            parameterKeys = Set.copyOf(parameterKeys);
        }
    }

    private static final Map<String, Definition> DEFINITIONS = Map.of(
            "AMOUNT_THRESHOLD", new Definition("AMOUNT_THRESHOLD", FraudRuleCategory.TRANSACTION_AMOUNT, Set.of("threshold")),
            "TIME_OF_DAY", new Definition("TIME_OF_DAY", FraudRuleCategory.TEMPORAL_RISK, Set.of("start-hour", "end-hour")),
            "COUNTRY_BLOCKLIST", new Definition("COUNTRY_BLOCKLIST", FraudRuleCategory.GEOGRAPHIC_RISK, Set.of("blocked-countries")));

    private AtmRuleRegistry() {}

    public static Set<String> mandatoryNames() { return DEFINITIONS.keySet(); }

    public static boolean isMandatory(String name) {
        return name != null && DEFINITIONS.containsKey(name);
    }

    public static Definition definition(String name) {
        return name == null ? null : DEFINITIONS.get(name);
    }
}
