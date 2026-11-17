package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AuthenticatedAtmFraudHttpClientTest {
    private static SyntheticAtmFraudGate.Assessment assessment() {
        return new SyntheticAtmFraudGate.Assessment(
                new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                        "1116123000",10000,"710","010000"),
                new SyntheticAtmFraudGate.TrustedAtmContext(
                        "synthetic-account","synthetic-customer","ZA","ATM-V1"));
    }

    @Test void sendsTrustedAtmContextToDedicatedEndpointWithSystemKey() throws Exception {
        var requests=new AtomicInteger();
        var correlation=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),2);
        server.createContext("/api/v2/atm/assessments",exchange->{
            try(exchange) {
                assertEquals("POST",exchange.getRequestMethod());
                assertEquals("local-test-system-key",
                        exchange.getRequestHeaders().getFirst("X-API-Key"));
                correlation.set(exchange.getRequestHeaders().getFirst("X-Correlation-ID"));
                var json=new ObjectMapper().readTree(exchange.getRequestBody());
                assertEquals("ATM00001",json.path("terminalId").asText());
                assertEquals("synthetic-account",json.path("accountId").asText());
                assertEquals(10000,json.path("amountMinor").asLong());
                assertFalse(json.has("merchantId"));
                assertFalse(json.has("merchantCategory"));
                requests.incrementAndGet();
                byte[] body="{\"policyVersion\":\"ATM-V1\",\"verdict\":\"APPROVED\"}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var client=new AuthenticatedAtmFraudHttpClient(
                    URI.create("http://127.0.0.1:"+server.getAddress().getPort()
                            +"/api/v2/atm/assessments"),"local-test-system-key");
            assertEquals(SyntheticAtmFraudGate.Verdict.APPROVED,
                    client.assess(assessment(),Duration.ofSeconds(2)));
            assertEquals(1,requests.get());
            assertNotNull(correlation.get());
            assertEquals(correlation.get(),UUID.fromString(correlation.get()).toString(),
                    "Correlation ID must be a canonical UUID, not sensitive transaction data");
        } finally {
            server.stop(0);
        }
    }

    @Test void rejectsMerchantEndpointAndInsecureNonlocalHttp() {
        assertThrows(IllegalArgumentException.class,()->new AuthenticatedAtmFraudHttpClient(
                URI.create("http://127.0.0.1:8080/api/v1/evaluations/assess"),"k"));
        assertThrows(IllegalArgumentException.class,()->new AuthenticatedAtmFraudHttpClient(
                URI.create("http://fraud-service:8080/api/v2/atm/assessments"),"k"));
        assertThrows(IllegalArgumentException.class,()->new AuthenticatedAtmFraudHttpClient(
                URI.create("https://fraud.example/api/v2/atm/assessments"),""));
    }

    @Test void unavailableEndpointNeverReturnsApproval() throws Exception {
        var client=new AuthenticatedAtmFraudHttpClient(
                URI.create("http://127.0.0.1:1/api/v2/atm/assessments"),
                "local-test-system-key");
        assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN,
                SyntheticAtmFraudGate.evaluate(assessment(),client,
                        Duration.ofMillis(200)));
    }

    @Test void sec10UntrustedHttpErrorBodyDoesNotAppearInOperationalLog()
            throws Exception {
        var serviceKey="SYNTH_DEMO_MARKER_KEY_01";
        var accountMarker="SYNTH_DEMO_MARKER_ACCOUNT_02";
        var responseMarker="SYNTH_DEMO_MARKER_REMOTE_03";
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),1);
        server.createContext("/api/v2/atm/assessments",exchange->{
            try(exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] body=responseMarker.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(503,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        var logger=Logger.getLogger(AuthenticatedAtmFraudHttpClient.class.getName());
        List<String> messages=new ArrayList<>();
        Handler collector=new Handler() {
            @Override public void publish(LogRecord record) {
                if (record!=null) messages.add(record.getMessage());
            }
            @Override public void flush() {}
            @Override public void close() {}
        };
        logger.addHandler(collector);
        server.start();
        try {
            var client=new AuthenticatedAtmFraudHttpClient(
                    URI.create("http://127.0.0.1:"+server.getAddress().getPort()
                            +"/api/v2/atm/assessments"),serviceKey);
            var assessment=new SyntheticAtmFraudGate.Assessment(
                    assessment().command(),
                    new SyntheticAtmFraudGate.TrustedAtmContext(
                            accountMarker,"SYNTH_DEMO_CUSTOMER_04","ZA","ATM-V1"));
            assertEquals(SyntheticAtmFraudGate.Verdict.UNAVAILABLE,
                    client.assess(assessment,Duration.ofSeconds(2)));
            assertFalse(messages.isEmpty());
            var output=String.join("\n",messages);
            for (var marker : List.of(serviceKey,accountMarker,responseMarker,
                    "SYNTH_DEMO_CUSTOMER_04","SYN000000001")) {
                assertFalse(output.contains(marker),
                        "Operational logs may not contain synthetic boundary identifiers");
            }
            assertTrue(output.contains("UNAVAILABLE"));
        } finally {
            server.stop(0);
            logger.removeHandler(collector);
        }
    }
}
