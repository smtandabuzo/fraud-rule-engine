package com.fraudengine.transaction.iso8583;

import java.util.Objects;

/**
 * Synthetic-only, single-attempt ATM scenario coordinator.
 *
 * The withdrawal response is protocol-level only. A separately supplied trusted
 * financial-readiness fixture is mandatory before the deterministic dispense
 * scenario can run. Neither this runner nor its transports post any money.
 */
public final class HeadlessAtmScenarioRunner {
    public record Result(
            HeadlessAtmTcpClient.Result withdrawal,
            AtmDispenseScenarioEngine.Outcome dispense,
            AtmDispenseFailureReversalClient.Result reversal) {
        public Result {
            Objects.requireNonNull(withdrawal);
            Objects.requireNonNull(dispense);
            Objects.requireNonNull(reversal);
        }
    }

    private final HeadlessAtmTcpClient withdrawalClient;
    private final AtmDispenseFailureReversalClient reversalClient;

    public HeadlessAtmScenarioRunner(HeadlessAtmTcpClient withdrawalClient,
                                     AtmDispenseFailureReversalClient reversalClient) {
        this.withdrawalClient = Objects.requireNonNull(withdrawalClient);
        this.reversalClient = Objects.requireNonNull(reversalClient);
    }

    public Result run(AtmSimulationRequestFactory.Scenario scenario,
                      AtmDispenseScenarioEngine.TrustedFinancialReadiness readiness,
                      AtmDispenseScenarioEngine.DispenseFixture dispenseFixture,
                      AtmSimulationReversalFactory.SyntheticInstitutionIds institutions) {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(dispenseFixture, "dispenseFixture");
        // No hidden retries: repeated submission/recovery requires Spec 09
        // durable identity and explicit replay rules.
        var withdrawal = withdrawalClient.submit(scenario);
        var dispense = AtmDispenseScenarioEngine.evaluate(
                scenario, withdrawal, readiness, dispenseFixture);
        var reversal = reversalClient.handle(scenario, dispense, institutions);
        return new Result(withdrawal, dispense, reversal);
    }
}
