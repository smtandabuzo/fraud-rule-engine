package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class HeadlessAtmSimulatorCliTest {
    private static String[] args(int withdrawal, int reversal, String mode, int repeats) {
        return new String[]{String.valueOf(withdrawal), String.valueOf(reversal),
                "ATM00001", "SYN000000001", "123456", "1000", "2026-11-15T13:10:25",
                "FAILURE", String.valueOf(repeats), "00000000001", "00000000002", mode};
    }

    private static AtmProfileCodec.Message response(AtmProfileCodec.Message message,
                                                      String mti, String code) {
        var fields = new HashMap<>(message.fields());
        fields.remove(12);
        fields.remove(13);
        fields.put(39, code);
        return new AtmProfileCodec.Message(mti, fields);
    }

    @Test void tc08009CliRunsSyntheticWithdrawalThenReversalWithGuardedExactReplay() throws Exception {
        try (ServerSocket withdrawal = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             ServerSocket reversal = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            AtomicInteger withdrawals = new AtomicInteger();
            AtomicInteger reversals = new AtomicInteger();
            var withdrawalTask = executor.submit(() -> {
                try (Socket peer = withdrawal.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    withdrawals.incrementAndGet();
                    assertEquals("0200", request.mti());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "0210", "00"));
                }
                return true;
            });
            var reversalTask = executor.submit(() -> {
                try (Socket peer = reversal.accept()) {
                    peer.setSoTimeout(2000);
                    var advice = AtmProfileFraming.read(peer.getInputStream());
                    reversals.incrementAndGet();
                    assertEquals("0420", advice.mti());
                    AtmProfileFraming.write(peer.getOutputStream(), response(advice, "0430", "00"));
                }
                return true;
            });
            var captured = new ByteArrayOutputStream();
            assertEquals(0, HeadlessAtmSimulatorCli.run(
                    args(withdrawal.getLocalPort(), reversal.getLocalPort(),
                            "--trusted-synthetic-ready", 3),
                    new PrintStream(captured, true, StandardCharsets.UTF_8)));
            assertTrue(withdrawalTask.get(5, TimeUnit.SECONDS));
            assertTrue(reversalTask.get(5, TimeUnit.SECONDS));
            assertEquals(1, withdrawals.get());
            assertEquals(1, reversals.get());
            var output = captured.toString(StandardCharsets.UTF_8);
            assertTrue(output.contains("submission=1 status=EXECUTED"));
            assertTrue(output.contains("submission=2 status=REPLAYED"));
            assertTrue(output.contains("submission=3 status=REPLAYED"));
            assertTrue(output.contains("reversal=ACKNOWLEDGED_UNVERIFIED"));
            assertFalse(output.contains("SYN000000001"));
            assertFalse(output.contains("00000000001"));
        }
    }

    @Test void tc08004CliWithoutTrustedReadinessMustNotSendReversal() throws Exception {
        try (ServerSocket withdrawal = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             ServerSocket unusedReversal = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var served = executor.submit(() -> {
                try (Socket peer = withdrawal.accept()) {
                    peer.setSoTimeout(2000);
                    var request = AtmProfileFraming.read(peer.getInputStream());
                    AtmProfileFraming.write(peer.getOutputStream(), response(request, "0210", "00"));
                }
                return true;
            });
            var captured = new ByteArrayOutputStream();
            assertEquals(0, HeadlessAtmSimulatorCli.run(
                    args(withdrawal.getLocalPort(), unusedReversal.getLocalPort(), "--unconfirmed", 2),
                    new PrintStream(captured, true, StandardCharsets.UTF_8)));
            assertTrue(served.get(5, TimeUnit.SECONDS));
            var output = captured.toString(StandardCharsets.UTF_8);
            assertTrue(output.contains("dispense=BLOCKED_AWAITING_FINANCIAL_CONFIRMATION"));
            assertTrue(output.contains("reversal=NOT_REQUIRED"));
        }
    }

    @Test void tc08007CliRejectsInvalidArgumentsWithoutEchoingValues() {
        var captured = new ByteArrayOutputStream();
        var output = new PrintStream(captured, true, StandardCharsets.UTF_8);
        assertEquals(2, HeadlessAtmSimulatorCli.run(new String[]{"secret-payload"}, output));
        var invalid = args(5555, 5556, "--unconfirmed", 1);
        invalid[4] = "secret-stan";
        assertEquals(2, HeadlessAtmSimulatorCli.run(invalid, output));
        assertEquals(2, HeadlessAtmSimulatorCli.run(args(5555, 5556, "--unconfirmed", 9), output));
        var text = captured.toString(StandardCharsets.UTF_8);
        assertFalse(text.contains("secret-payload"));
        assertFalse(text.contains("secret-stan"));
    }
}
