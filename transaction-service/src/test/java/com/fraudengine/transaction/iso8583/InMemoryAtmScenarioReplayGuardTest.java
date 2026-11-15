package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InMemoryAtmScenarioReplayGuardTest {
    private static AtmSimulationRequestFactory.Scenario scenario(long amount) {
        return new AtmSimulationRequestFactory.Scenario(
                "ATM00001", "SYN000000001", 123456, amount,
                LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static AtmDispenseScenarioEngine.TrustedFinancialReadiness readiness() {
        return new AtmDispenseScenarioEngine.TrustedFinancialReadiness(
                "ATM00001", "SYN000000001", 123456, 1000, true);
    }

    private static AtmSimulationReversalFactory.SyntheticInstitutionIds institutions() {
        return new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                "00000000001", "00000000002");
    }

    private static HeadlessAtmScenarioRunner.Result completed() {
        return new HeadlessAtmScenarioRunner.Result(
                new HeadlessAtmTcpClient.Result(
                        HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED, "00"),
                AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                new AtmDispenseFailureReversalClient.Result(
                        AtmDispenseFailureReversalClient.Status.ACKNOWLEDGED_UNVERIFIED, "00"));
    }

    @Test void tc08006ExactReplayReturnsStoredOutcomeWithoutSecondSideEffect() {
        var runner = mock(HeadlessAtmScenarioRunner.class);
        when(runner.run(scenario(1000), readiness(),
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions()))
                .thenReturn(completed());
        var guard = new InMemoryAtmScenarioReplayGuard(runner);
        var first = guard.execute(scenario(1000), readiness(),
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions());
        var second = guard.execute(scenario(1000), readiness(),
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.EXECUTED, first.status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.REPLAYED, second.status());
        assertEquals(first.result(), second.result());
        verify(runner, times(1)).run(any(), any(), any(), any());
    }

    @Test void tc08006ConflictingIdentityCannotExecuteAnotherScenario() {
        var runner = mock(HeadlessAtmScenarioRunner.class);
        when(runner.run(any(), any(), any(), any())).thenReturn(completed());
        var guard = new InMemoryAtmScenarioReplayGuard(runner);
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.EXECUTED,
                guard.execute(scenario(1000), readiness(),
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions()).status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.CONFLICT,
                guard.execute(scenario(2000), readiness(),
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions()).status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.CONFLICT,
                guard.execute(scenario(1000), readiness(),
                        AtmDispenseScenarioEngine.DispenseFixture.SUCCESS, institutions()).status());
        verify(runner, times(1)).run(any(), any(), any(), any());
    }

    @Test void tc08006UnexpectedFailureRemainsUnresolvedWithoutAutomaticRetry() {
        var runner = mock(HeadlessAtmScenarioRunner.class);
        when(runner.run(any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("synthetic-sensitive-fixture"));
        var guard = new InMemoryAtmScenarioReplayGuard(runner);
        var first = guard.execute(scenario(1000), readiness(),
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions());
        var second = guard.execute(scenario(1000), readiness(),
                AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.UNRESOLVED, first.status());
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.UNRESOLVED, second.status());
        assertNull(second.result());
        verify(runner, times(1)).run(any(), any(), any(), any());
    }

    @Test void tc08006NewGuardInstanceDoesNotRetainReplayStateAcrossRestart() {
        var runner = mock(HeadlessAtmScenarioRunner.class);
        when(runner.run(any(), any(), any(), any())).thenReturn(completed());

        var originalProcess = new InMemoryAtmScenarioReplayGuard(runner);
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.EXECUTED,
                originalProcess.execute(scenario(1000), readiness(),
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions()).status());

        // A fresh instance models loss of process-local memory on restart.
        var restartedProcess = new InMemoryAtmScenarioReplayGuard(runner);
        assertEquals(InMemoryAtmScenarioReplayGuard.Status.EXECUTED,
                restartedProcess.execute(scenario(1000), readiness(),
                        AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions()).status());

        verify(runner, times(2)).run(any(), any(), any(), any());
        // Explicitly demonstrates the unsafe cross-restart gap; this is NOT a
        // passing durable-idempotency or safe-retry acceptance test.
    }

    @Test void tc08006ConcurrentIdenticalRequestsExecuteOnlyOnceInSingleProcess() throws Exception {
        var runner = mock(HeadlessAtmScenarioRunner.class);
        AtomicInteger invoked = new AtomicInteger();
        when(runner.run(any(), any(), any(), any())).thenAnswer(call -> {
            invoked.incrementAndGet();
            Thread.sleep(100);
            return completed();
        });
        var guard = new InMemoryAtmScenarioReplayGuard(runner);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            int workers = 8;
            CountDownLatch start = new CountDownLatch(1);
            var futures = new java.util.ArrayList<java.util.concurrent.Future<InMemoryAtmScenarioReplayGuard.Outcome>>();
            for (int i = 0; i < workers; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return guard.execute(scenario(1000), readiness(),
                            AtmDispenseScenarioEngine.DispenseFixture.FAILURE, institutions());
                }));
            }
            start.countDown();
            int executed = 0;
            int replayed = 0;
            for (var future : futures) {
                var outcome = future.get(5, TimeUnit.SECONDS);
                if (outcome.status() == InMemoryAtmScenarioReplayGuard.Status.EXECUTED) executed++;
                if (outcome.status() == InMemoryAtmScenarioReplayGuard.Status.REPLAYED) replayed++;
            }
            assertEquals(1, executed);
            assertEquals(workers - 1, replayed);
            assertEquals(1, invoked.get());
        }
    }
}
