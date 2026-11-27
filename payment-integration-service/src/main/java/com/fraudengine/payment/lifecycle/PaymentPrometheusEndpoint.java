package com.fraudengine.payment.lifecycle;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Opt-in, internal-only HTTP exposition of process-local payment metrics.
 * The HTTP server cannot be bound to a wildcard address: operators select
 * a loopback or a specific local Docker bridge interface explicitly.
 */
final class PaymentPrometheusEndpoint implements AutoCloseable {
    private final HttpServer server;

    private PaymentPrometheusEndpoint(HttpServer server) {
        this.server = server;
    }

    static PaymentPrometheusEndpoint start(PrometheusMeterRegistry registry,
                                            String bindAddress, int port) throws IOException {
        Objects.requireNonNull(registry);
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Invalid payment metrics port");
        }
        InetAddress address = InetAddress.getByName(Objects.requireNonNull(bindAddress));
        if (address.isAnyLocalAddress() || address.isMulticastAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress() && !address.isLoopbackAddress()
                   && !address.getHostAddress().startsWith("10.")
                   && !address.getHostAddress().startsWith("172.")
                   && !address.getHostAddress().startsWith("192.168.")) {
            throw new IllegalArgumentException("Metrics endpoint requires a specific loopback or private interface");
        }
        // Scope the endpoint to the explicitly bound interface; no health/API/payment data.
        HttpServer server = HttpServer.create(new InetSocketAddress(address, port), 8);
        server.createContext("/metrics", exchange -> serve(registry, exchange));
        server.start();
        return new PaymentPrometheusEndpoint(server);
    }

    private static void serve(PrometheusMeterRegistry registry, HttpExchange exchange)
            throws IOException {
        try {
            if (!"/metrics".equals(exchange.getRequestURI().getPath())
                    || !"GET".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            byte[] bytes = registry.scrape().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var stream = exchange.getResponseBody()) {
                stream.write(bytes);
            }
        } finally {
            exchange.close();
        }
    }

    int localPort() { return server.getAddress().getPort(); }

    @Override
    public void close() { server.stop(0); }
}
