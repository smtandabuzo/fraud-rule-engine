package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.HeadlessAtmTcpClient;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Real framed loopback TCP + PostgreSQL authorization, never a real payment switch. */
class SyntheticAtmPaymentLoopbackListenerIntegrationTest {
    private static final SyntheticIso8583CorrelationVerifier.RoutingContext ROUTE =
            new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");

    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001","SYN000000001",123456,
                10000,LocalDateTime.of(2026,11,16,12,30,0));
    }

    private static DataSource source(PostgreSQLContainer<?> pg) {
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return ds;
    }

    private static void schema(PostgreSQLContainer<?> pg) throws Exception {
        try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var s=c.createStatement()) {
            s.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    private static SyntheticAtmPaymentLoopbackListener listener(DataSource ds,
            SyntheticAtmFraudGate.Verdict fraudVerdict, long fundsMinor,
            AtomicInteger fraudCalls, AtomicInteger issuerCalls,
            boolean missingTerminal) {
        var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        var fraud=new SyntheticPaymentFraudAssessmentService(payments,(assessment,deadline)->{
            fraudCalls.incrementAndGet();
            return fraudVerdict;
        },Duration.ofMillis(250));
        var orchestrator=new SyntheticPaymentAuthorizationOrchestrator(fraud,payments,
                terminal->{
                    issuerCalls.incrementAndGet();
                    return new SyntheticIssuerAuthorization.TrustedFundsFixture(
                            "fixture-v1",fundsMinor);
                },Duration.ZERO,Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds),Duration.ofSeconds(10));
        return new SyntheticAtmPaymentLoopbackListener(orchestrator,
                new JdbcOriginalPaymentRoutingRepository(ds),
                terminal->missingTerminal?null:
                        new SyntheticAtmPaymentLoopbackListener.TrustedTerminal(
                                new SyntheticAtmFraudGate.TrustedAtmContext(
                                        "synthetic-account","synthetic-customer","ZA","fixture-v1"),
                                ROUTE),
                Duration.ofSeconds(2));
    }

    private static HeadlessAtmTcpClient.Result roundtrip(
            SyntheticAtmPaymentLoopbackListener server) throws Exception {
        try(var socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
            var executor=Executors.newVirtualThreadPerTaskExecutor()) {
            var future=executor.submit(()->{server.handleNext(socket);return true;});
            var client=new HeadlessAtmTcpClient(socket.getLocalPort(),
                    Duration.ofSeconds(2),Duration.ofSeconds(2));
            var result=client.submit(scenario());
            assertTrue(future.get(5,TimeUnit.SECONDS));
            return result;
        }
    }

    @Test void tcRelease0200ApprovalIsCommittedAndReplayedWithoutDuplicateEffects()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var server=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,
                    10000,fraudCalls,issuerCalls,false);
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    roundtrip(server).status());
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    roundtrip(server).status());
            assertEquals(1,fraudCalls.get(),"Replay must not reassess fraud");
            assertEquals(1,issuerCalls.get(),"Replay must not reissue synthetic decision");
            var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                    "1116123000",10000,"710","010000");
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command.paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,
                    recorded.payment().authorization());
            assertEquals("00",recorded.issuerResponseCode());
        }
    }

    @Test void tcRelease0200FraudDeclineNeverInvokesIssuer() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var server=listener(ds,SyntheticAtmFraudGate.Verdict.BLOCKED,
                    10000,fraudCalls,issuerCalls,false);
            var result=roundtrip(server);
            assertEquals(HeadlessAtmTcpClient.Status.DECLINED,result.status());
            assertEquals("05",result.responseCode());
            assertEquals(1,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
        }
    }

    @Test void tcRelease0200UnavailableOrMissingTrustedTerminalIsNeverApproval()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var missing=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,
                    10000,fraudCalls,issuerCalls,true);
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN,roundtrip(missing).status());
            assertEquals(0,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
            var unavailable=listener(ds,SyntheticAtmFraudGate.Verdict.UNAVAILABLE,
                    10000,fraudCalls,issuerCalls,false);
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN,roundtrip(unavailable).status());
            assertEquals(1,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
        }
    }
}
