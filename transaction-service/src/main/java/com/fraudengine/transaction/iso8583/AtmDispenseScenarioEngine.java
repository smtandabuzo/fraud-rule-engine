package com.fraudengine.transaction.iso8583;

import java.util.Objects;

/**
 * Deterministic synthetic dispense decision engine. Never touches cash, accounts or
 * payment state. A 0210/00 alone is NOT sufficient to invoke a dispense scenario.
 *
 * Spec 09 must eventually supply a trusted, correlated financial lifecycle gate.
 */
public final class AtmDispenseScenarioEngine {
    private AtmDispenseScenarioEngine() {}

    public enum DispenseFixture { SUCCESS, FAILURE }
    public enum Outcome {
        BLOCKED_DECLINED, BLOCKED_UNKNOWN, BLOCKED_AWAITING_FINANCIAL_CONFIRMATION,
        SIMULATED_DISPENSE_SUCCESS, SIMULATED_DISPENSE_FAILURE
    }

    /**
     * Trusted simulation-only fixture representing independently confirmed
     * financial readiness. No production issuer/financial status is inferred.
     * A caller must source this from a trusted lifecycle integration, never wire DE39.
     */
    public record TrustedFinancialReadiness(String terminalId, String rrn, int stan,
                                            long amountMinorUnits, boolean confirmed) {
        public TrustedFinancialReadiness {
            if (terminalId == null || !terminalId.matches("[A-Z0-9]{8}")
                    || rrn == null || !rrn.matches("[A-Z0-9]{12}")
                    || stan < 0 || stan > 999999 || amountMinorUnits <= 0)
                throw new IllegalArgumentException("Invalid synthetic financial readiness fixture");
        }
    }

    public static Outcome evaluate(AtmSimulationRequestFactory.Scenario scenario,
                                   HeadlessAtmTcpClient.Result response,
                                   TrustedFinancialReadiness readiness,
                                   DispenseFixture fixture) {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(response, "response");
        Objects.requireNonNull(fixture, "fixture");
        if (response.status() == HeadlessAtmTcpClient.Status.DECLINED)
            return Outcome.BLOCKED_DECLINED;
        if (response.status() == HeadlessAtmTcpClient.Status.UNKNOWN)
            return Outcome.BLOCKED_UNKNOWN;
        if (response.status() != HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED
                || readiness == null || !readiness.confirmed()
                || !scenario.terminalId().equals(readiness.terminalId())
                || !scenario.rrn().equals(readiness.rrn())
                || scenario.stan() != readiness.stan()
                || scenario.amountMinorUnits() != readiness.amountMinorUnits())
            return Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION;
        return fixture == DispenseFixture.SUCCESS
                ? Outcome.SIMULATED_DISPENSE_SUCCESS : Outcome.SIMULATED_DISPENSE_FAILURE;
    }
}
