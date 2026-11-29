package com.fraudengine.engine;

import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class AtmRuleRegistryTest {
    @Test void mandatoryCatalogueMatchesLegacyPolicy() {
        assertEquals(Set.of("AMOUNT_THRESHOLD", "TIME_OF_DAY", "COUNTRY_BLOCKLIST"), AtmRuleRegistry.mandatoryNames());
        assertEquals(Set.of("threshold"), AtmRuleRegistry.definition("AMOUNT_THRESHOLD").parameterKeys());
        assertEquals(Set.of("start-hour", "end-hour"), AtmRuleRegistry.definition("TIME_OF_DAY").parameterKeys());
        assertEquals(Set.of("blocked-countries"), AtmRuleRegistry.definition("COUNTRY_BLOCKLIST").parameterKeys());
        assertEquals(FraudRuleCategory.TRANSACTION_AMOUNT, FraudRuleCategory.forRuleName("AMOUNT_THRESHOLD"));
        assertEquals(FraudRuleCategory.TEMPORAL_RISK, FraudRuleCategory.forRuleName("TIME_OF_DAY"));
        assertEquals(FraudRuleCategory.GEOGRAPHIC_RISK, FraudRuleCategory.forRuleName("COUNTRY_BLOCKLIST"));
    }

    @Test void unknownAndGeneralRulesAreNotMandatory() {
        assertFalse(AtmRuleRegistry.isMandatory(null));
        assertFalse(AtmRuleRegistry.isMandatory("VELOCITY_CHECK"));
        assertFalse(AtmRuleRegistry.isMandatory("UNKNOWN"));
        assertNull(AtmRuleRegistry.definition("UNKNOWN"));
        assertEquals(FraudRuleCategory.VELOCITY_RISK, FraudRuleCategory.forRuleName("VELOCITY_CHECK"));
    }

    @Test void catalogueAndParameterKeysAreImmutable() {
        assertThrows(UnsupportedOperationException.class, () -> AtmRuleRegistry.mandatoryNames().clear());
        assertThrows(UnsupportedOperationException.class, () -> AtmRuleRegistry.definition("AMOUNT_THRESHOLD").parameterKeys().clear());
    }
}
