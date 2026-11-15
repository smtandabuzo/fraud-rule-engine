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

class HeadlessAtmScenarioRunnerTest {
    private static final InetAddress LOOPBACK;
    static {
        try { LOOPBACK = InetAddress.getByName("127.0.0.1"); }
        catch (java.net.UnknownHostException ex) { throw new ExceptionInInitializerError(ex); }
    }

    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                123456, 1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static AtmDispenseScenarioEngine.TrustedFinancialReadiness readiness() {
        return new AtmDispenseScenarioEngine.TrustedFinancialReadiness(
                "ATM00001", "SYN000000001", 123456, 1000, true);
    }

    private static AtmSimulationReversalFactory.SyntheticInstitutionIds institutions() {
        return new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                "00000000001", "00000000002");
    }

    private static HeadlessAtmScenarioRunner runner(int withdrawalPort, int reversalPort) {
        return new HeadlessAtmScenarioRunner(
                new HeadlessAtmTcpClient(withdrawalPort, Duration.ofSeconds(2), Duration.ofSeconds(2)),
                new AtmDispenseFailureReversalClient(reversalPort, Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static AtmProfileCodec.Message response(AtmProfileCodec.Message request,
                                                      String mti, String code) {
        var fields = new HashMap<>(request.fields());
        fields.remove(12);
        fields.remove(13);
        fields.put(39, code);
        return new AtmProfileCodec.Message(mti, fields);
    }

    @Test void tc08009OrchestratesApprovedSyntheticWithdrawalFailureAndCorrelatedReversal() throws Exception {
        try (ServerSocket withdrawal = new ServerSocket(0, 1, LOOPBACK);
             ServerSocket reversal = new ServerSocket(0, 1, LOOPBACK);
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var withdrawalObserved = executor.submit(() -> {
                try (Socket peer = withdrawal.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "0210", "00"));
                    return request;
                }
            });
            var reversalObserved = executor.submit(() -> {
                try (Socket peer = reversal.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "0430", "00"));
                    return request;
                }
            });
            var result = runner(withdrawal.getLocalPort(), reversal.getLocalPort()).run(
                    scenario(), readiness(), AtmDispenseScenarioEngine.DispenseFixture.FAILURE,
                    institutions());
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    result.withdrawal().status());
            assertEquals(AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE,
                    result.dispense());
            assertEquals(AtmDispenseFailureReversalClient.Status.ACKNOWLEDGED_UNVERIFIED,
                    result.reversal().status());
            assertEquals("0200", withdrawalObserved.get(5, TimeUnit.SECONDS).mti());
            var advice = reversalObserved.get(5, TimeUnit.SECONDS);
            assertEquals("0420", advice.mti());
            assertEquals("020012345611151310250000000000100000000002", advice.fields().get(90));
        }
    }

    @Test void tc08003DeclinedWithdrawalNeverTriggersReversalOrDispense() throws Exception {
        try (ServerSocket withdrawal = new ServerSocket(0, 1, LOOPBACK);
             ServerSocket reversal = new ServerSocket(0, 1, LOOPBACK);
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var observed = executor.submit(() -> {
                try (Socket peer = withdrawal.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "0210", "05"));
                }
                return true;
            });
            var result = runner(withdrawal.getLocalPort(), reversal.getLocalPort()).run(
                    scenario(), readiness(), AtmDispenseScenarioEngine.DispenseFixture.FAILURE,
                    institutions());
            assertEquals(AtmDispenseScenarioEngine.Outcome.BLOCKED_DECLINED, result.dispense());
            assertEquals(AtmDispenseFailureReversalClient.Status.NOT_REQUIRED,
                    result.reversal().status());
            assertTrue(observed.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc08004UnverifiedReadinessBlocksDispenseAndReversal() throws Exception {
        try (ServerSocket withdrawal = new ServerSocket(0, 1, LOOPBACK);
             ServerSocket reversal = new ServerSocket(0, 1, LOOPBACK);
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var observed = executor.submit(() -> {
                try (Socket peer = withdrawal.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "0210", "00"));
                }
                return true;
            });
            var result = runner(withdrawal.getLocalPort(), reversal.getLocalPort()).run(
                    scenario(), null, AtmDispenseScenarioEngine.DispenseFixture.FAILURE,
                    institutions());
            assertEquals(AtmDispenseScenarioEngine.Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION,
                    result.dispense());
            assertEquals(AtmDispenseFailureReversalClient.Status.NOT_REQUIRED,
                    result.reversal().status());
            assertTrue(observed.get(5, TimeUnit.SECONDS));
        }
    }
}
