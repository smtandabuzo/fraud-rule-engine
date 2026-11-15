package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.HashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AtmSyntheticScenarioCatalogTest {
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();

    @Test void tc08009SameSeedAndCaseProduceIdenticalFixturesAndIsoBytes() {
        for (var scenarioCase : AtmSyntheticScenarioCatalog.Case.values()) {
            var first = AtmSyntheticScenarioCatalog.fromSeed(42, scenarioCase);
            var second = AtmSyntheticScenarioCatalog.fromSeed(42, scenarioCase);
            assertEquals(first, second);
            assertArrayEquals(AtmSimulationRequestFactory.framedWithdrawal(first.scenario()),
                    AtmSimulationRequestFactory.framedWithdrawal(second.scenario()));
            assertEquals(first.expectedDispense(), second.expectedDispense());
        }
        assertNotEquals(AtmSyntheticScenarioCatalog.fromSeed(42, AtmSyntheticScenarioCatalog.Case.DECLINED).scenario(),
                AtmSyntheticScenarioCatalog.fromSeed(43, AtmSyntheticScenarioCatalog.Case.DECLINED).scenario());
    }

    @Test void tc08009RejectsSeedOutOfRange() {
        assertThrows(IllegalArgumentException.class, () ->
                AtmSyntheticScenarioCatalog.fromSeed(-1, AtmSyntheticScenarioCatalog.Case.DECLINED));
        assertThrows(IllegalArgumentException.class, () ->
                AtmSyntheticScenarioCatalog.fromSeed(1000000, AtmSyntheticScenarioCatalog.Case.DECLINED));
        assertThrows(NullPointerException.class, () -> AtmSyntheticScenarioCatalog.fromSeed(1, null));
    }

    @Test void tc08009BoundarySeedsMaintainValidDistinctWireCorrelation() {
        var lowest = AtmSyntheticScenarioCatalog.fromSeed(
                0, AtmSyntheticScenarioCatalog.Case.APPROVED_DISPENSE_SUCCESS);
        var highest = AtmSyntheticScenarioCatalog.fromSeed(
                999999, AtmSyntheticScenarioCatalog.Case.APPROVED_DISPENSE_SUCCESS);
        assertEquals("SYN000000000", lowest.scenario().rrn());
        assertEquals("SYN000999999", highest.scenario().rrn());
        assertEquals("000000", AtmSimulationRequestFactory.withdrawal(lowest.scenario()).fields().get(11));
        assertEquals("999999", AtmSimulationRequestFactory.withdrawal(highest.scenario()).fields().get(11));
        assertNotEquals(AtmSimulationRequestFactory.withdrawal(lowest.scenario()).fields().get(37),
                AtmSimulationRequestFactory.withdrawal(highest.scenario()).fields().get(37));
        assertEquals("710", AtmSimulationRequestFactory.withdrawal(lowest.scenario()).fields().get(49));
        assertEquals("710", AtmSimulationRequestFactory.withdrawal(highest.scenario()).fields().get(49));
        assertArrayEquals(AtmSimulationRequestFactory.framedWithdrawal(lowest.scenario()),
                AtmSimulationRequestFactory.framedWithdrawal(
                        AtmSyntheticScenarioCatalog.fromSeed(
                                0, AtmSyntheticScenarioCatalog.Case.APPROVED_DISPENSE_SUCCESS).scenario()));
    }

    @Test void tc08009EverySeededOutcomeRunsAgainstRealLoopbackProtocolStubs() throws Exception {
        for (var scenarioCase : AtmSyntheticScenarioCatalog.Case.values()) {
            var fixture = AtmSyntheticScenarioCatalog.fromSeed(271828, scenarioCase);
            try (ServerSocket withdrawal = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
                 ServerSocket reversal = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
                 var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var withdrawTask = executor.submit(() -> {
                    try (Socket peer = withdrawal.accept()) {
                        peer.setSoTimeout(2000);
                        var request = AtmProfileFraming.read(peer.getInputStream());
                        assertEquals("0200", request.mti());
                        assertEquals(fixture.scenario().rrn(), request.fields().get(37));
                        if (fixture.stubWithdrawalCode() != null) {
                            var fields = new HashMap<>(request.fields());
                            fields.remove(12);
                            fields.remove(13);
                            fields.put(39, fixture.stubWithdrawalCode());
                            AtmProfileFraming.write(peer.getOutputStream(),
                                    new AtmProfileCodec.Message("0210", fields));
                        }
                        // UNKNOWN_RESPONSE: disconnect without any 0210.
                    }
                    return true;
                });
                java.util.concurrent.Future<Boolean> reversalTask = null;
                if (scenarioCase == AtmSyntheticScenarioCatalog.Case.APPROVED_DISPENSE_FAILURE) {
                    reversalTask = executor.submit(() -> {
                        try (Socket peer = reversal.accept()) {
                            peer.setSoTimeout(2000);
                            var advice = AtmProfileFraming.read(peer.getInputStream());
                            assertEquals("0420", advice.mti());
                            var fields = new HashMap<>(advice.fields());
                            fields.put(39, "00");
                            AtmProfileFraming.write(peer.getOutputStream(),
                                    new AtmProfileCodec.Message("0430", fields));
                        }
                        return true;
                    });
                }
                var runner = new HeadlessAtmScenarioRunner(
                        new HeadlessAtmTcpClient(withdrawal.getLocalPort(),
                                Duration.ofSeconds(2), Duration.ofSeconds(2)),
                        new AtmDispenseFailureReversalClient(reversal.getLocalPort(),
                                Duration.ofSeconds(2), Duration.ofSeconds(2)));
                var result = runner.run(fixture.scenario(), fixture.readiness(),
                        fixture.dispense(), fixture.institutions());
                assertTrue(withdrawTask.get(5, TimeUnit.SECONDS));
                if (reversalTask != null) assertTrue(reversalTask.get(5, TimeUnit.SECONDS));
                assertEquals(fixture.expectedDispense(), result.dispense(), scenarioCase.name());
                assertEquals(fixture.expectedReversal(), result.reversal().status(), scenarioCase.name());
                if (scenarioCase == AtmSyntheticScenarioCatalog.Case.UNKNOWN_RESPONSE)
                    assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN, result.withdrawal().status());
            }
        }
    }
}
