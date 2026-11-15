package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AtmScenarioTelemetryTest {
    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                123456, 1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static HeadlessAtmScenarioRunner.Result completed() {
        return new HeadlessAtmScenarioRunner.Result(
                new HeadlessAtmTcpClient.Result(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED, "00"),
                AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                new AtmDispenseFailureReversalClient.Result(
                        AtmDispenseFailureReversalClient.Status.ACKNOWLEDGED_UNVERIFIED, "00"));
    }

    @Test void tc08008EmitsStructuredOutcomeAndTimingWithoutRawTransactionData() {
        var events = new ArrayList<AtmScenarioTelemetry.Event>();
        var telemetry = new AtmScenarioTelemetry("test-only-salt", events::add);
        var result = new InMemoryAtmScenarioReplayGuard.Outcome(
                InMemoryAtmScenarioReplayGuard.Status.EXECUTED, completed());
        telemetry.record(scenario(), result, 42_999_999);
        assertEquals(1, events.size());
        var event = events.getFirst();
        assertEquals("atm.synthetic.scenario.completed", event.event());
        assertEquals("EXECUTED", event.replayStatus());
        assertEquals("SIMULATED_DISPENSE_FAILURE", event.dispenseStatus());
        assertEquals("ACKNOWLEDGED_UNVERIFIED", event.reversalStatus());
        assertEquals(42, event.durationMillis());
        assertTrue(event.correlationRef().matches("[0-9a-f]{24}"));
        var json = event.json();
        for (String sensitive : new String[]{"ATM00001", "SYN000000001",
                "123456", "000000001000", "010000", "00000000001", "synthetic-sensitive"}) {
            assertFalse(json.contains(sensitive));
        }
        var second = new ArrayList<AtmScenarioTelemetry.Event>();
        new AtmScenarioTelemetry("test-only-salt", second::add).record(scenario(), result, 0);
        assertEquals(event.correlationRef(), second.getFirst().correlationRef());
    }

    @Test void tc08008GuardReportsExecutedReplayAndConflictWithoutSecondExecution() {
        var events = new ArrayList<AtmScenarioTelemetry.Event>();
        var runner = mock(HeadlessAtmScenarioRunner.class);
        when(runner.run(any(), isNull(), any(), isNull())).thenReturn(completed());
        var guard = new InMemoryAtmScenarioReplayGuard(runner,
                new AtmScenarioTelemetry("unit-test-salt", events::add));
        var first = guard.execute(scenario(), null,
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, null);
        var replay = guard.execute(scenario(), null,
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, null);
        var conflict = guard.execute(scenario(), null,
                AtmDispenseScenarioEngine.DispenseFixture.SUCCESS, null);
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.EXECUTED, first.status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.REPLAYED, replay.status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.CONFLICT, conflict.status());
        assertEquals(3, events.size());
        assertEquals(java.util.List.of("EXECUTED", "REPLAYED", "CONFLICT"),
                events.stream().map(AtmScenarioTelemetry.Event::replayStatus).toList());
        assertEquals(events.get(0).correlationRef(), events.get(1).correlationRef());
        assertEquals(events.get(0).correlationRef(), events.get(2).correlationRef());
        assertEquals("NOT_OBSERVED", events.get(2).withdrawalStatus());
        verify(runner, times(1)).run(any(), isNull(), any(), isNull());
    }

    @Test void tc08008ErrorAndFailedTelemetrySinkDoNotLeakOrRepeatSideEffects() {
        var events = new ArrayList<AtmScenarioTelemetry.Event>();
        var failingRunner = mock(HeadlessAtmScenarioRunner.class);
        when(failingRunner.run(any(), isNull(), any(), isNull()))
                .thenThrow(new IllegalStateException("synthetic-sensitive-secret"));
        var guard = new InMemoryAtmScenarioReplayGuard(failingRunner,
                new AtmScenarioTelemetry("unit-test-salt", events::add));
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.UNRESOLVED,
                guard.execute(scenario(), null,
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, null).status());
        assertEquals("UNRESOLVED", events.getFirst().replayStatus());
        assertEquals("NOT_OBSERVED", events.getFirst().reversalStatus());
        assertFalse(events.getFirst().json().contains("synthetic-sensitive-secret"));

        var validRunner = mock(HeadlessAtmScenarioRunner.class);
        when(validRunner.run(any(), isNull(), any(), isNull())).thenReturn(completed());
        var failedSink = new InMemoryAtmScenarioReplayGuard(validRunner,
                new AtmScenarioTelemetry("unit-test-salt", event -> {
                    throw new IllegalStateException("event-sink-unavailable");
                }));
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.EXECUTED,
                failedSink.execute(scenario(), null,
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, null).status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.REPLAYED,
                failedSink.execute(scenario(), null,
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, null).status());
        verify(validRunner, times(1)).run(any(), isNull(), any(), isNull());
    }

    @Test void tc08008RejectsUnallowlistedFieldsAndInvalidTiming() {
        assertThrows(IllegalArgumentException.class, () ->
                new AtmScenarioTelemetry.Event("raw-request", "0123456789abcdef01234567",
                        "EXECUTED", "NOT_OBSERVED", "NOT_OBSERVED", "NOT_OBSERVED", 1));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmScenarioTelemetry.Event("atm.synthetic.scenario.completed", "0123456789abcdef01234567",
                        "EXECUTED", "NOT_OBSERVED", "NOT_OBSERVED", "NOT_OBSERVED", -1));
    }
}
