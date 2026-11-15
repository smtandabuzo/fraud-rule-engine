package com.fraudengine.transaction.iso8583;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Seeded, repeatable, entirely synthetic Spec 08 demonstration fixtures.
 * No actual account, card, customer or financial readiness information.
 *
 * Seeds intentionally map to deterministic protocol identifiers and clocks.
 * This is not a durable sequence generator and must not be used in production.
 */
public final class AtmSyntheticScenarioCatalog {
    public enum Case {
        APPROVED_DISPENSE_SUCCESS,
        APPROVED_DISPENSE_FAILURE,
        DECLINED,
        APPROVED_READINESS_UNCONFIRMED,
        UNKNOWN_RESPONSE
    }

    public record Fixture(
            Case scenarioCase,
            AtmSimulationRequestFactory.Scenario scenario,
            AtmDispenseScenarioEngine.TrustedFinancialReadiness readiness,
            AtmDispenseScenarioEngine.DispenseFixture dispense,
            AtmSimulationReversalFactory.SyntheticInstitutionIds institutions,
            String stubWithdrawalCode,
            AtmDispenseScenarioEngine.Outcome expectedDispense,
            AtmDispenseFailureReversalClient.Status expectedReversal) {
        public Fixture {
            Objects.requireNonNull(scenarioCase);
            Objects.requireNonNull(scenario);
            Objects.requireNonNull(dispense);
            Objects.requireNonNull(institutions);
            Objects.requireNonNull(expectedDispense);
            Objects.requireNonNull(expectedReversal);
        }
    }

    private AtmSyntheticScenarioCatalog() {}

    /**
     * Accepted seed range is intentionally bounded to allow unique RRN/STAN and
     * a stable demonstrator clock for every seed in this local catalogue.
     */
    public static Fixture fromSeed(int seed, Case scenarioCase) {
        if (seed < 0 || seed > 999999)
            throw new IllegalArgumentException("Synthetic seed out of range");
        Objects.requireNonNull(scenarioCase, "scenarioCase");
        var scenario = new AtmSimulationRequestFactory.Scenario(
                "ATM00001", "SYN%09d".formatted(seed), seed,
                1000 + seed, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
        boolean confirmed = scenarioCase == Case.APPROVED_DISPENSE_SUCCESS
                || scenarioCase == Case.APPROVED_DISPENSE_FAILURE;
        var readiness = confirmed ? new AtmDispenseScenarioEngine.TrustedFinancialReadiness(
                scenario.terminalId(), scenario.rrn(), scenario.stan(),
                scenario.amountMinorUnits(), true) : null;
        var dispense = scenarioCase == Case.APPROVED_DISPENSE_SUCCESS
                ? AtmDispenseScenarioEngine.DispenseFixture.SUCCESS
                : AtmDispenseScenarioEngine.DispenseFixture.FAILURE;
        var expectedDispense = switch (scenarioCase) {
            case APPROVED_DISPENSE_SUCCESS -> AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_SUCCESS;
            case APPROVED_DISPENSE_FAILURE -> AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE;
            case DECLINED -> AtmDispenseScenarioEngine.Outcome.BLOCKED_DECLINED;
            case APPROVED_READINESS_UNCONFIRMED ->
                    AtmDispenseScenarioEngine.Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION;
            case UNKNOWN_RESPONSE -> AtmDispenseScenarioEngine.Outcome.BLOCKED_UNKNOWN;
        };
        return new Fixture(scenarioCase, scenario, readiness, dispense,
                new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                        "00000000001", "00000000002"),
                scenarioCase == Case.DECLINED ? "05"
                        : scenarioCase == Case.UNKNOWN_RESPONSE ? null : "00",
                expectedDispense,
                scenarioCase == Case.APPROVED_DISPENSE_FAILURE
                        ? AtmDispenseFailureReversalClient.Status.ACKNOWLEDGED_UNVERIFIED
                        : AtmDispenseFailureReversalClient.Status.NOT_REQUIRED);
    }
}
