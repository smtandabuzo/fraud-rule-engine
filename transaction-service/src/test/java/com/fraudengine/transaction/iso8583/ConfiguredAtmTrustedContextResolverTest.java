package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ConfiguredAtmTrustedContextResolverTest {
    private static AtmAuthorizationDecisionPort.TrustedSimulationContext fixture() {
        return new AtmAuthorizationDecisionPort.TrustedSimulationContext(
                "SYNTH-CUST-01", "SYNTH-ACCOUNT-01", "ZAR", "ZA",
                Instant.parse("2025-11-14T20:30:45Z"), 100000);
    }

    @Test void tc07007KnownTerminalResolvesOnlyExplicitTrustedFixture() {
        var resolver = new ConfiguredAtmTrustedContextResolver(Map.of("ATM00001", fixture()));
        assertEquals("SYNTH-ACCOUNT-01", resolver.resolve("ATM00001").syntheticAccountId());
        assertNull(resolver.resolve("ATM00002"));
    }

    @Test void tc07007DefensivelyCopiesFixturesAndRejectsUntrustedConfiguration() {
        Map<String, AtmAuthorizationDecisionPort.TrustedSimulationContext> input = new HashMap<>();
        input.put("ATM00001", fixture());
        var resolver = new ConfiguredAtmTrustedContextResolver(input);
        input.clear();
        assertNotNull(resolver.resolve("ATM00001"));
        assertThrows(IllegalArgumentException.class, () -> new ConfiguredAtmTrustedContextResolver(Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ConfiguredAtmTrustedContextResolver(Map.of("bad-terminal", fixture())));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve("bad-terminal"));
    }
}
