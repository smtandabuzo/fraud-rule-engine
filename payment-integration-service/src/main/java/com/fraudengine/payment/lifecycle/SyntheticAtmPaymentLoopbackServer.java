package com.fraudengine.payment.lifecycle;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded, loopback-only runtime for the synthetic ISO 0200/0210 adapter.
 * Intended for locally controlled demonstration; it is NOT an internet-facing
 * payment service, a TLS endpoint, or an authenticated financial switch.
 *
 * At most `maxWorkers` peers can be processed concurrently. The server socket
 * has a small bounded listen backlog, and every connection is limited by the
 * adapter's configured read timeout. Closing the server terminates acceptance.
 */
public final class SyntheticAtmPaymentLoopbackServer implements AutoCloseable {
    private static final int BACKLOG = 16;
    private final ServerSocket socket;
    private final ExecutorService workers;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private SyntheticAtmPaymentLoopbackServer(ServerSocket socket,
                                               ExecutorService workers) {
        this.socket = socket;
        this.workers = workers;
    }

    /** Port 0 is supported for disposable integration tests. */
    public static SyntheticAtmPaymentLoopbackServer start(
            int port, int maxWorkers, SyntheticAtmPaymentLoopbackListener adapter)
            throws IOException {
        Objects.requireNonNull(adapter);
        if (port < 0 || port > 65535 || maxWorkers < 1 || maxWorkers > 32)
            throw new IllegalArgumentException("Invalid loopback port or worker count");
        ServerSocket server = new ServerSocket(
                port, BACKLOG, InetAddress.getByName("127.0.0.1"));
        ExecutorService pool = Executors.newFixedThreadPool(maxWorkers,
                Thread.ofVirtual().name("synthetic-atm-loopback-", 0).factory());
        var runtime = new SyntheticAtmPaymentLoopbackServer(server, pool);
        try {
            for (int i = 0; i < maxWorkers; i++) {
                pool.execute(() -> {
                    while (!runtime.closed.get()) {
                        try {
                            adapter.handleNext(server);
                        } catch (SocketException closedSocket) {
                            // Normal on shutdown. Unexpected socket failures terminate
                            // this worker rather than spin and overwhelm the process.
                            return;
                        } catch (IOException peerOrProtocolFailure) {
                            if (runtime.closed.get()) return;
                            // Malformed/truncated peer data is isolated to this connection;
                            // never log raw frames or identifiers.
                        } catch (RuntimeException implementationFailure) {
                            // Unexpected runtime defects require an operator restart.
                            // Do not silently restart business processing after failure.
                            return;
                        }
                    }
                });
            }
            return runtime;
        } catch (RuntimeException startupError) {
            runtime.close();
            throw startupError;
        }
    }

    public int localPort() {
        return socket.getLocalPort();
    }

    public boolean isRunning() {
        return !closed.get() && !socket.isClosed();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Shutdown is best-effort; no financial state is changed here.
        }
        workers.shutdownNow();
        try {
            if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
                // In-flight database calls may still be blocked; state is not
                // presumed complete. Operational monitoring remains required.
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
