package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class JdbcOriginalPaymentRoutingRepositoryIntegrationTest {
    private static final SyntheticIso8583CorrelationVerifier.RoutingContext ROUTE =
            new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");

    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                "1115131025",10000,"710","010000");
    }

    private static PGSimpleDataSource source(PostgreSQLContainer<?> pg) {
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return ds;
    }

    private static void initialize(PostgreSQLContainer<?> pg) throws Exception {
        try(var conn=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var statement=conn.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
        new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)))
                .submit(command());
    }

    private static SyntheticIso8583CorrelationVerifier.Observation observation(
            SyntheticIso8583CorrelationVerifier.RoutingContext routing) {
        var c=command();
        return new SyntheticIso8583CorrelationVerifier.Observation(
                c.paymentId(),c.terminalId(),c.rrn(),c.stan(),c.de7(),c.amountMinorUnits(),
                c.currency(),c.processingCode(),routing,c.requestFingerprint());
    }

    @Test void tc09009OriginalRouteCapturedOnceAndExactReplayAccepted() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var store=new JdbcOriginalPaymentRoutingRepository(source(pg));
            var id=command().paymentId();
            assertEquals(JdbcOriginalPaymentRoutingRepository.Registration.CREATED,
                    store.captureBeforeProcessing(id,ROUTE));
            assertEquals(JdbcOriginalPaymentRoutingRepository.Registration.IDENTICAL_REPLAY,
                    store.captureBeforeProcessing(id,ROUTE));
            assertEquals(ROUTE,store.find(id).orElseThrow());
            new SyntheticIso8583CorrelationVerifier(source(pg))
                    .requirePersistedCorrelated(observation(ROUTE));
            var payment=new JdbcPaymentLifecycleRepository(source(pg))
                    .findRecordedAuthorization(id).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    payment.payment().authorization());
            assertNull(payment.issuerResponseCode());
        }
    }

    @Test void tc09009ConflictCannotOverwriteOriginalRouting() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var store=new JdbcOriginalPaymentRoutingRepository(source(pg));
            var id=command().paymentId();
            store.captureBeforeProcessing(id,ROUTE);
            var different=new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "OTHERACQ","FORWARDER1","SYN_NODE_A","0100");
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->store.captureBeforeProcessing(id,different));
            assertEquals(ROUTE,store.find(id).orElseThrow());
            var verifier=new SyntheticIso8583CorrelationVerifier(source(pg));
            assertThrows(SyntheticIso8583CorrelationVerifier.CorrelationMismatchException.class,
                    ()->verifier.requirePersistedCorrelated(observation(different)));
            verifier.requirePersistedCorrelated(observation(ROUTE));
        }
    }

    @Test void tc09009MissingRoutingFailsClosedEvenWhenIsoFieldsMatch() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var store=new JdbcOriginalPaymentRoutingRepository(source(pg));
            assertTrue(store.find(command().paymentId()).isEmpty());
            assertThrows(SyntheticIso8583CorrelationVerifier.CorrelationMismatchException.class,
                    ()->new SyntheticIso8583CorrelationVerifier(source(pg))
                            .requirePersistedCorrelated(observation(ROUTE)));
        }
    }

    @Test void tc09009CannotRegisterOrChangeRouteOnceOriginalProcessingStarted() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var store=new JdbcOriginalPaymentRoutingRepository(source(pg));
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var id=command().paymentId();
            store.captureBeforeProcessing(id,ROUTE);
            var claim=recovery.reserveOriginalProcessing(id,Duration.ofSeconds(4)).orElseThrow();
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->store.captureBeforeProcessing(id,ROUTE));
            assertTrue(recovery.releaseOriginalProcessing(claim));
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->store.captureBeforeProcessing(id,ROUTE));
            assertEquals(ROUTE,store.find(id).orElseThrow());
        }
    }

    @Test void tc09009OriginalProcessingBeforeRoutingCaptureCannotBeBackfilled() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var store=new JdbcOriginalPaymentRoutingRepository(source(pg));
            var id=command().paymentId();
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var claim=recovery.reserveOriginalProcessing(id,Duration.ofSeconds(4)).orElseThrow();
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->store.captureBeforeProcessing(id,ROUTE));
            assertTrue(store.find(id).isEmpty());
            assertTrue(recovery.releaseOriginalProcessing(claim));
            assertThrows(JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException.class,
                    ()->store.captureBeforeProcessing(id,ROUTE));
            assertTrue(store.find(id).isEmpty());
        }
    }
}
