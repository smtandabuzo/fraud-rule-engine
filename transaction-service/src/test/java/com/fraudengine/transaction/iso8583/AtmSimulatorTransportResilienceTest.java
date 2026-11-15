package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Actual loopback transport failures, not financial recovery or production networking.
 * The server-side fixture deliberately sends malformed/truncated responses.
 */
class AtmSimulatorTransportResilienceTest {
    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                123456, 1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static AtmSimulationReversalFactory.SyntheticInstitutionIds institutions() {
        return new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                "00000000001", "00000000002");
    }

    @Test void tc08006WithdrawalDisconnectedAfterRequestIsUnknown() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    assertEquals("0200", AtmProfileFraming.read(peer.getInputStream()).mti());
                    // Close without response: server may have processed request already.
                }
                return true;
            });
            var result = new HeadlessAtmTcpClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofSeconds(2)).submit(scenario());
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN, result.status());
            assertTrue(served.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08006MalformedWithdrawalResponseIsUnknown() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    AtmProfileFraming.read(peer.getInputStream());
                    // Valid prefix length but unsupported MTI, not an authorization approval.
                    byte[] malformed = new byte[]{0, 12, '9', '9', '9', '9',
                            0, 0, 0, 0, 0, 0, 0, 0};
                    peer.getOutputStream().write(malformed);
                    peer.getOutputStream().flush();
                }
                return true;
            });
            var result = new HeadlessAtmTcpClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofSeconds(2)).submit(scenario());
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN, result.status());
            assertTrue(served.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08006ReversalTruncatedFrameAndDisconnectStayUnknown() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    assertEquals("0420", AtmProfileFraming.read(peer.getInputStream()).mti());
                    peer.getOutputStream().write(new byte[]{0, 24, '0', '4'});
                    peer.getOutputStream().flush();
                    // Disconnect partway through a response frame.
                }
                return true;
            });
            var result = new AtmDispenseFailureReversalClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofSeconds(2)).handle(
                    scenario(), AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                    institutions());
            assertEquals(AtmDispenseFailureReversalClient.Status.UNKNOWN, result.status());
            assertTrue(served.get(5, TimeUnit.SECONDS));
        }
    }
}
