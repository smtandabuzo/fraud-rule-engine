package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.HeadlessAtmTcpClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real ISO 0200/0210 TCP + authenticated V2 HTTP transport + PostgreSQL.
 * The HTTP endpoint is a controlled local stub, NOT running fraud-service policy.
 */
class AuthenticatedAtmFraudPaymentIntegrationTest {
    @Test void authenticatedHttpFraudOutcomeControlsDurableIsoResponsesAndReplay()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            try(var c=DriverManager.getConnection(
                    pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var s=c.createStatement()) {
                s.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl());
            ds.setUser(pg.getUsername());
            ds.setPassword(pg.getPassword());

            var calls=new AtomicInteger();
            var http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),8);
            http.createContext("/api/v2/atm/assessments",exchange->{
                try(exchange) {
                    if (!"POST".equals(exchange.getRequestMethod())
                            || !"synthetic-system-test".equals(
                                    exchange.getRequestHeaders().getFirst("X-API-Key"))) {
                        exchange.sendResponseHeaders(403,-1);
                        return;
                    }
                    byte[] input=exchange.getRequestBody().readAllBytes();
                    String request=new String(input,StandardCharsets.UTF_8);
                    if (!request.contains("\"terminalId\":\"ATM00001\"")
                            || !request.contains("\"terminalCountryCode\":\"ZA\"")
                            || request.contains("merchantId") || request.contains("merchantCategory")) {
                        exchange.sendResponseHeaders(400,-1);
                        return;
                    }
                    int sequence=calls.incrementAndGet();
                    String verdict=switch(sequence) {
                        case 1 -> "APPROVED";
                        case 2 -> "BLOCKED";
                        default -> "UNAVAILABLE";
                    };
                    byte[] body=("{\"policyVersion\":\"ATM-V1\",\"verdict\":\""
                            +verdict+"\"}").getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type","application/json");
                    exchange.sendResponseHeaders(200,body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            http.start();
            try {
                var client=new AuthenticatedAtmFraudHttpClient(URI.create(
                        "http://127.0.0.1:"+http.getAddress().getPort()
                        +"/api/v2/atm/assessments"),"synthetic-system-test");
                var payments=new SyntheticPaymentCommandService(
                        new JdbcPaymentLifecycleRepository(ds));
                var fraud=new SyntheticPaymentFraudAssessmentService(
                        payments,client,Duration.ofSeconds(2));
                var issuerCalls=new AtomicInteger();
                var authorization=new SyntheticPaymentAuthorizationOrchestrator(
                        fraud,payments,terminal->{
                            issuerCalls.incrementAndGet();
                            return new SyntheticIssuerAuthorization.TrustedFundsFixture(
                                    "fixture-v1",100_000L);
                        },Duration.ZERO,Duration.ofMillis(25),
                        new JdbcPaymentRecoveryRepository(ds),Duration.ofSeconds(10));
                var routes=new JdbcOriginalPaymentRoutingRepository(ds);
                var adapter=new SyntheticAtmPaymentLoopbackListener(
                        authorization,routes,terminal->"ATM00001".equals(terminal)
                        ? new SyntheticAtmPaymentLoopbackListener.TrustedTerminal(
                                new SyntheticAtmFraudGate.TrustedAtmContext(
                                        "synthetic-account","synthetic-customer","ZA","ATM-V1"),
                                new SyntheticIso8583CorrelationVerifier.RoutingContext(
                                        "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100"))
                        : null,Duration.ofSeconds(3));
                try(var server=SyntheticAtmPaymentLoopbackServer.start(0,2,adapter)) {
                    var atm=new HeadlessAtmTcpClient(server.localPort(),
                            Duration.ofSeconds(2),Duration.ofSeconds(4));
                    assertEquals("00",atm.submit(scenario("SYN000000001")).responseCode());
                    assertEquals("00",atm.submit(scenario("SYN000000001")).responseCode(),
                            "Replay must use recorded outcome without new HTTP/issuer effects");
                    assertEquals("05",atm.submit(scenario("SYN000000002")).responseCode());
                    assertEquals("91",atm.submit(scenario("SYN000000003")).responseCode());
                    assertEquals(3,calls.get(),"Replay must not call authenticated fraud again");
                    assertEquals(1,issuerCalls.get(),"Only approved fraud may call issuer");
                    assertStored(ds,"SYN000000001",
                            SyntheticPaymentLifecycle.Authorization.APPROVED,"00");
                    assertStored(ds,"SYN000000002",
                            SyntheticPaymentLifecycle.Authorization.DECLINED,null);
                    assertStored(ds,"SYN000000003",
                            SyntheticPaymentLifecycle.Authorization.UNKNOWN,null);
                }
            } finally {
                http.stop(0);
            }
        }
    }

    private static AtmSimulationRequestFactory.Scenario scenario(String rrn) {
        return new AtmSimulationRequestFactory.Scenario("ATM00001",rrn,123456,
                10_000,LocalDateTime.of(2026,11,16,12,30));
    }

    private static void assertStored(PGSimpleDataSource ds, String rrn,
                                     SyntheticPaymentLifecycle.Authorization auth,
                                     String issuerCode) throws Exception {
        var command=new SyntheticPaymentCommand("ATM00001",rrn,123456,
                "1116123000",10_000,"710","010000");
        var recorded=new JdbcPaymentLifecycleRepository(ds)
                .findRecordedAuthorization(command.paymentId()).orElseThrow();
        assertEquals(auth,recorded.payment().authorization());
        assertEquals(issuerCode,recorded.issuerResponseCode());
    }
}
