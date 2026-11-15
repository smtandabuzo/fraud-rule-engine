package com.fraudengine.transaction.iso8583;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Demonstration-only, process-local replay guard.
 *
 * Serializes requests and retains a single result per synthetic terminal/RRN/STAN
 * identity so a replay cannot trigger a second network withdrawal/dispense/reversal
 * within this process. NOT durable, distributed or financially exactly-once.
 *
 * Any exception after reserving an identity permanently marks it UNRESOLVED
 * for this guard instance. It must not silently retry uncertain side effects.
 */
public final class InMemoryAtmScenarioReplayGuard {
    public enum Status { EXECUTED, REPLAYED, CONFLICT, UNRESOLVED }
    public record Outcome(Status status, HeadlessAtmScenarioRunner.Result result) {
        public Outcome {
            Objects.requireNonNull(status);
            if ((status == Status.EXECUTED || status == Status.REPLAYED) != (result != null))
                throw new IllegalArgumentException("Result must exist only for completed scenarios");
        }
    }
    private record Identity(String terminalId, String rrn, int stan) {}
    private record Inputs(
            AtmSimulationRequestFactory.Scenario scenario,
            AtmDispenseScenarioEngine.TrustedFinancialReadiness readiness,
            AtmDispenseScenarioEngine.DispenseFixture fixture,
            AtmSimulationReversalFactory.SyntheticInstitutionIds institutions) {}
    private record Entry(Inputs inputs, HeadlessAtmScenarioRunner.Result result) {}

    private final HeadlessAtmScenarioRunner runner;
    private final Map<Identity, Entry> entries = new HashMap<>();

    public InMemoryAtmScenarioReplayGuard(HeadlessAtmScenarioRunner runner) {
        this.runner = Objects.requireNonNull(runner);
    }

    public synchronized Outcome execute(
            AtmSimulationRequestFactory.Scenario scenario,
            AtmDispenseScenarioEngine.TrustedFinancialReadiness readiness,
            AtmDispenseScenarioEngine.DispenseFixture fixture,
            AtmSimulationReversalFactory.SyntheticInstitutionIds institutions) {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(fixture, "fixture");
        Identity identity = new Identity(scenario.terminalId(), scenario.rrn(), scenario.stan());
        Inputs inputs = new Inputs(scenario, readiness, fixture, institutions);
        Entry existing = entries.get(identity);
        if (existing != null) {
            if (!existing.inputs().equals(inputs))
                return new Outcome(Status.CONFLICT, null);
            return existing.result() == null
                    ? new Outcome(Status.UNRESOLVED, null)
                    : new Outcome(Status.REPLAYED, existing.result());
        }
        // Reserve BEFORE external I/O. If an unexpected failure occurs,
        // remain unresolved rather than starting a second attempt.
        entries.put(identity, new Entry(inputs, null));
        try {
            var result = runner.run(scenario, readiness, fixture, institutions);
            entries.put(identity, new Entry(inputs, result));
            return new Outcome(Status.EXECUTED, result);
        } catch (RuntimeException unexpectedFailure) {
            // Do not surface potentially sensitive context from nested exceptions.
            return new Outcome(Status.UNRESOLVED, null);
        }
    }
}
