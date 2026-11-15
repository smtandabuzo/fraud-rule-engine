package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AtmDispenseFailureReversalClientTest {
    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                123456, 1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static AtmSimulationReversalFactory.SyntheticInstitutionIds institutions() {
        return new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                "00000000001", "00000000002");
    }

    private static AtmDispenseFailureReversalClient client(int port, Duration readTimeout) {
        return new AtmDispenseFailureReversalClient(port, Duration.ofSeconds(2), readTimeout);
    }

    private static AtmProfileCodec.Message acknowledgement(AtmProfileCodec.Message advice, String code) {
        var fields = new HashMap<>(advice.fields());
        fields.put(39, code);
        return new AtmProfileCodec.Message("0430", fields);
    }

    @Test void tc08005DispenseFailureTransmitsCorrelated0420AndAccepts0430ProtocolAck() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var received = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    var advice = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), acknowledgement(advice, "00"));
                    return advice;
                }
            });
            var result = client(server.getLocalPort(), Duration.ofSeconds(2))
                    .handle(scenario(), AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                            institutions());
            assertEquals(AtmDispenseFailureReversalClient.Status.ACKNOWLEDGED_UNVERIFIED, result.status());
            var advice = received.get(5, TimeUnit.SECONDS);
            assertEquals("0420", advice.mti());
            assertEquals("020012345611151310250000000000100000000002", advice.fields().get(90));
        }
    }

    @Test void tc08005ReversalRejectionCannotBeReportedAsSuccess() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    var advice = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), acknowledgement(advice, "94"));
                }
                return true;
            });
            var result = client(server.getLocalPort(), Duration.ofSeconds(2))
                    .handle(scenario(), AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                            institutions());
            assertEquals(AtmDispenseFailureReversalClient.Status.REJECTED, result.status());
            assertTrue(served.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08005Mismatched0430CannotConfirmReversal() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    var advice = AtmProfileFraming.read(peer.getInputStream());
                    var fields = new HashMap<>(acknowledgement(advice, "00").fields());
                    fields.put(11, "999999");
                    AtmProfileFraming.write(peer.getOutputStream(), new AtmProfileCodec.Message("0430", fields));
                }
                return true;
            });
            var result = client(server.getLocalPort(), Duration.ofSeconds(2))
                    .handle(scenario(), AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                            institutions());
            assertEquals(AtmDispenseFailureReversalClient.Status.UNKNOWN, result.status());
            assertTrue(served.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08005TimeoutIsUnknownNotDurableReversalSuccess() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    AtmProfileFraming.read(peer.getInputStream());
                    Thread.sleep(350);
                }
                return true;
            });
            var result = client(server.getLocalPort(), Duration.ofMillis(100))
                    .handle(scenario(), AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                            institutions());
            assertEquals(AtmDispenseFailureReversalClient.Status.UNKNOWN, result.status());
            assertTrue(served.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08003BlockedOrSuccessfulDispenseMustNotTransmitReversal() throws Exception {
        try (ServerSocket unused = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            for (var outcome : AtmDispenseScenarioEngine.Outcome.values()) {
                if (outcome == AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE)
                    continue;
                assertEquals(AtmDispenseFailureReversalClient.Status.NOT_REQUIRED,
                        client(unused.getLocalPort(), Duration.ofSeconds(1))
                                .handle(scenario(), outcome, null).status());
            }
        }
    }
}
