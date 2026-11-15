package com.fraudengine.transaction.iso8583;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real loopback HTTP transport against a synthetic stub of the Spec 06 contract.
 * Does not start fraud-service or assert durable authorization/replay behavior.
 */
class AtmFinancialHttpIntegrationTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static AtmProfileCodec.Message request() {
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    private static AtmAuthorizationDecisionPort.TrustedSimulationContext context() {
        return new AtmAuthorizationDecisionPort.TrustedSimulationContext(
                "SYNTH-CUSTOMER", "SYNTH-ACCOUNT", "ZAR", "ZA",
                Instant.parse("2025-11-14T20:30:45Z"), 100000);
    }

    @Test void tc07007RealHttpTransportUsesTrustedContextAndSeparateAuthorizationMti() throws Exception {
        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        AtomicInteger requests = new AtomicInteger();
        server.createContext("/api/v1/simulated-authorizations", exchange -> {
            try {
                requests.incrementAndGet();
                assertEquals("SYNTHETIC-KEY", exchange.getRequestHeaders().getFirst("X-API-Key"));
                assertEquals("POST", exchange.getRequestMethod());
                var json = MAPPER.readTree(exchange.getRequestBody());
                assertEquals("0100", json.path("request").path("mti").asText());
                assertEquals("123456", json.path("request").path("stan").asText());
                assertEquals("SYNTH-ACCOUNT", json.path("context").path("syntheticAccountId").asText());
                byte[] body = MAPPER.writeValueAsBytes(Map.of(
                        "mti", "0110", "stan", "123456",
                        "retrievalReferenceNumber", "ABC123456789",
                        "terminalId", "ATM00001", "responseCode", "05"));
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            URI endpoint = URI.create("http://localhost:" + server.getAddress().getPort()
                    + "/api/v1/simulated-authorizations");
            var adapter = new AtmAuthorizationHttpAdapter(
                    HttpClient.newHttpClient(), MAPPER, endpoint, "SYNTHETIC-KEY", Duration.ofSeconds(2));
            var handler = new AtmFinancialDecisionHandler(
                    new ConfiguredAtmTrustedContextResolver(Map.of("ATM00001", context())), adapter);
            var result = handler.evaluate(request());
            assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.DECLINED, result.status());
            assertEquals("0200", request().mti());
            assertEquals(1, requests.get());
        } finally {
            server.stop(0);
        }
    }
}
