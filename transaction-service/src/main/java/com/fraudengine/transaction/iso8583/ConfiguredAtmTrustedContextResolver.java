package com.fraudengine.transaction.iso8583;

import java.util.Map;
import java.util.Objects;

/**
 * Explicit, immutable allowlist of synthetic terminal fixtures supplied by a trusted caller.
 * No account/customer identifiers are derived from untrusted ISO message fields.
 * Production credential storage and fixture provisioning are separate deployment concerns.
 */
public final class ConfiguredAtmTrustedContextResolver
        implements AtmAuthorizationDecisionPort.TrustedContextResolver {
    private final Map<String, AtmAuthorizationDecisionPort.TrustedSimulationContext> fixtures;

    public ConfiguredAtmTrustedContextResolver(
            Map<String, AtmAuthorizationDecisionPort.TrustedSimulationContext> fixtures) {
        Objects.requireNonNull(fixtures, "fixtures");
        if (fixtures.isEmpty()) throw new IllegalArgumentException("At least one trusted terminal fixture is required");
        fixtures.forEach((terminal, context) -> {
            if (terminal == null || !terminal.matches("[A-Za-z0-9]{8}") || context == null)
                throw new IllegalArgumentException("Invalid synthetic terminal fixture");
        });
        this.fixtures = Map.copyOf(fixtures);
    }

    @Override
    public AtmAuthorizationDecisionPort.TrustedSimulationContext resolve(String terminalId) {
        if (terminalId == null || !terminalId.matches("[A-Za-z0-9]{8}"))
            throw new IllegalArgumentException("Invalid synthetic terminal ID");
        return fixtures.get(terminalId);
    }
}
