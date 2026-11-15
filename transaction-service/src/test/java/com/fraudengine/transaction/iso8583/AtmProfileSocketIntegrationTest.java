package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Actual loopback TCP tests of the existing framing contract.
 * These do not represent a production ATM listener or payment processing.
 */
class AtmProfileSocketIntegrationTest {
    private static AtmProfileCodec.Message request() {
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    @Test void tc07003ActualLoopbackSocketAcceptsFragmentedAndCoalescedFrames() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var received = executor.submit(() -> {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(2000);
                    var first = AtmProfileFraming.read(socket.getInputStream());
                    var second = AtmProfileFraming.read(socket.getInputStream());
                    return first.equals(request()) && second.equals(request());
                }
            });
            try (Socket client = new Socket(java.net.InetAddress.getLoopbackAddress(), server.getLocalPort())) {
                byte[] frame = AtmProfileCodec.frame(request());
                client.getOutputStream().write(frame, 0, 1);
                client.getOutputStream().flush();
                client.getOutputStream().write(frame, 1, frame.length - 1);
                client.getOutputStream().write(frame);
                client.getOutputStream().flush();
            }
            assertTrue(received.get(5, TimeUnit.SECONDS));
        }
    }

    @Test void tc07003ActualLoopbackSocketEnforcesReadTimeoutOnIncompleteFrame() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var timedOut = executor.submit(() -> {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(150);
                    assertThrows(SocketTimeoutException.class,
                            () -> AtmProfileFraming.read(socket.getInputStream()));
                    return true;
                }
            });
            try (Socket client = new Socket(java.net.InetAddress.getLoopbackAddress(), server.getLocalPort())) {
                client.getOutputStream().write(0);
                client.getOutputStream().flush();
                assertTrue(timedOut.get(5, TimeUnit.SECONDS));
            }
        }
    }
}
