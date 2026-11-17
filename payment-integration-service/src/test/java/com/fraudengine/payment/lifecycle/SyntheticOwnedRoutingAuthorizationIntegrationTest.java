package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Strict synthetic route-aware original processing is opt-in until all
 * legacy application entrypoints are migrated to the same trusted boundary.
 */
class SyntheticOwnedRoutingAuthorizationIntegrationTest {
    private static final SyntheticIso8583CorrelationVerifier.RoutingContext ROUTE =
            new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");
    private static final SyntheticIso8583CorrelationVerifier.RoutingContext WRONG_ROUTE =
            new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER2","FORWARDER1","SYN_NODE_A","0100");

    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                "1115131025",10000,"710","010000");
    }

    private static SyntheticAtmFraudGate.TrustedAtmContext trusted() {
        return new SyntheticAtmFraudGate.TrustedAtmContext(
                "synthetic-account-1","synthetic-customer-1","ZA","trusted-fixture-v1");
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
            var statement=c.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    private static SyntheticPaymentAuthorizationOrchestrator owned(
            DataSource ds, AtomicInteger fraudCalls, AtomicInteger issuerCalls) {
        var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        return new SyntheticPaymentAuthorizationOrchestrator(
                new SyntheticPaymentFraudAssessmentService(payments,(a,d)->{
                    fraudCalls.incrementAndGet();
                    return SyntheticAtmFraudGate.Verdict.APPROVED;
                },Duration.ofMillis(250)),
                payments,terminal->{
                    issuerCalls.incrementAndGet();
                    return new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",10000);
                },Duration.ZERO,Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds),Duration.ofSeconds(4));
    }

    @Test void tc09009RouteAwareOwnedAuthorizationCapturesRoutingBeforeFraudAndIssuer()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var original=new JdbcOriginalPaymentRoutingRepository(ds);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var result=owned(ds,fraudCalls,issuerCalls)
                    .authorizeWithRoute(command(),trusted(),original,ROUTE);
            assertEquals("00",result.simulatedIssuerResponseCode());
            assertEquals(ROUTE,original.find(command().paymentId()).orElseThrow());
            assertEquals(1,fraudCalls.get());
            assertEquals(1,issuerCalls.get());
            var repeat=owned(ds,fraudCalls,issuerCalls)
                    .authorizeWithRoute(command(),trusted(),original,ROUTE);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED,repeat.status());
            assertEquals("00",repeat.simulatedIssuerResponseCode());
            assertEquals(1,fraudCalls.get(),"Strict replay must not reassess fraud");
            assertEquals(1,issuerCalls.get(),"Strict replay must not reauthorize");
        }
    }

    @Test void tc09009RouteAwareReplayRejectsConflictingAcquirerWithoutEffects()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var original=new JdbcOriginalPaymentRoutingRepository(ds);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            owned(ds,fraudCalls,issuerCalls).authorizeWithRoute(command(),trusted(),original,ROUTE);
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->owned(ds,fraudCalls,issuerCalls)
                            .authorizeWithRoute(command(),trusted(),original,WRONG_ROUTE));
            assertEquals(ROUTE,original.find(command().paymentId()).orElseThrow());
            assertEquals(1,fraudCalls.get());
            assertEquals(1,issuerCalls.get());
        }
    }

    @Test void tc09009MissingRouteCannotInvokeFraudOrIssuerOnStrictPath()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var original=new JdbcOriginalPaymentRoutingRepository(ds);
            assertThrows(NullPointerException.class,()->owned(ds,fraudCalls,issuerCalls)
                    .authorizeWithRoute(command(),trusted(),original,null));
            assertEquals(0,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
            assertTrue(original.find(command().paymentId()).isEmpty());
        }
    }

    @Test void tc09009PriorUnroutedOwnedStartCannotInventOriginalRouteOnReplay()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var owners=new JdbcPaymentRecoveryRepository(ds);
            var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
            payments.submit(command());
            var live=owners.reserveOriginalProcessing(command().paymentId(),Duration.ofSeconds(3))
                    .orElseThrow();
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var routes=new JdbcOriginalPaymentRoutingRepository(ds);
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->owned(ds,fraudCalls,issuerCalls)
                            .authorizeWithRoute(command(),trusted(),routes,ROUTE));
            assertTrue(routes.find(command().paymentId()).isEmpty());
            assertEquals(0,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
            assertTrue(owners.releaseOriginalProcessing(live));
        }
    }
}
