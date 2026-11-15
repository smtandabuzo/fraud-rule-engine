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

class HeadlessAtmTcpClientTest {
    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001", 123456,
                1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static AtmProfileCodec.Message response(AtmProfileCodec.Message request, String code) {
        var fields = new HashMap<>(request.fields());
        fields.remove(12);
        fields.remove(13);
        fields.put(39, code);
        return new AtmProfileCodec.Message("0210", fields);
    }

    @Test void tc08002SendsRealFramed0200AndValidatesCorrelated0210() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var observed = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "05"));
                    return request;
                }
            });
            var client = new HeadlessAtmTcpClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofSeconds(2));
            assertEquals(HeadlessAtmTcpClient.Status.DECLINED, client.submit(scenario()).status());
            var received = observed.get(5, TimeUnit.SECONDS);
            assertEquals("0200", received.mti());
            assertEquals("000000001000", received.fields().get(4));
        }
    }

    @Test void tc08003UncorrelatedApprovalCannotAuthorizeDispensing() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var handled = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    var fields = new HashMap<>(response(request, "00").fields());
                    fields.put(11, "999999"); // forged/mismatched approval
                    AtmProfileFraming.write(peer.getOutputStream(),
                            new AtmProfileCodec.Message("0210", fields));
                }
                return true;
            });
            var client = new HeadlessAtmTcpClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofSeconds(2));
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN, client.submit(scenario()).status());
            assertTrue(handled.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08003TimeoutOrDisconnectedSessionCannotBecomeApproval() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var handled = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    AtmProfileFraming.read(peer.getInputStream());
                    Thread.sleep(350);
                }
                return true;
            });
            var client = new HeadlessAtmTcpClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofMillis(100));
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN, client.submit(scenario()).status());
            assertTrue(handled.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08002ApprovalRemainsUnverifiedFinancialOutcome() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var handled = executor.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "00"));
                }
                return true;
            });
            var client = new HeadlessAtmTcpClient(server.getLocalPort(),
                    Duration.ofSeconds(2), Duration.ofSeconds(2));
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    client.submit(scenario()).status());
            assertTrue(handled.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08002RejectsUnboundedOrInvalidNetworkConfiguration() {
        assertThrows(IllegalArgumentException.class, () ->
                new HeadlessAtmTcpClient(0, Duration.ofSeconds(1), Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () ->
                new HeadlessAtmTcpClient(1234, Duration.ZERO, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () ->
                new HeadlessAtmTcpClient(1234, Duration.ofSeconds(1), Duration.ZERO));
    }
}
