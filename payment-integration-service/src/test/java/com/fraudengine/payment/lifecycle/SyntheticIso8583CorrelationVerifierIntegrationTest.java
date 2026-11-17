package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/** Inspects immutable synthetic ISO 8583 identity; never authorizes an issuer retry. */
class SyntheticIso8583CorrelationVerifierIntegrationTest {
    private static final SyntheticIso8583CorrelationVerifier.RoutingContext EXPECTED =
            new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");

    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                "1115131025",10000,"710","010000");
    }

    private static SyntheticIso8583CorrelationVerifier.Observation observation() {
        var c=command();
        return new SyntheticIso8583CorrelationVerifier.Observation(
                c.paymentId(),c.terminalId(),c.rrn(),c.stan(),c.de7(),c.amountMinorUnits(),
                c.currency(),c.processingCode(),EXPECTED,c.requestFingerprint());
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

    @Test void tc09009ExactIsoOriginalIdentityAndIndependentRouteMatch() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            new SyntheticIso8583CorrelationVerifier(source(pg)).requireCorrelated(observation(),EXPECTED);
            var recorded=new JdbcPaymentLifecycleRepository(source(pg))
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
        }
    }

    @Test void tc09009WrongAcquirerSourceNodeAndOriginalMtiFailClosed() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var verifier=new SyntheticIso8583CorrelationVerifier(source(pg));
            var valid=observation();
            for(var route:new SyntheticIso8583CorrelationVerifier.RoutingContext[]{
                    new SyntheticIso8583CorrelationVerifier.RoutingContext(
                            "ACQUIRER2","FORWARDER1","SYN_NODE_A","0100"),
                    new SyntheticIso8583CorrelationVerifier.RoutingContext(
                            "ACQUIRER1","FORWARDER1","SYN_NODE_B","0100")}) {
                var wrong=new SyntheticIso8583CorrelationVerifier.Observation(
                        valid.paymentId(),valid.terminalId(),valid.rrn(),valid.stan(),
                        valid.originalDe7(),valid.amountMinor(),valid.currency(),
                        valid.processingCode(),route,valid.requestFingerprint());
                assertThrows(SyntheticIso8583CorrelationVerifier.CorrelationMismatchException.class,
                        ()->verifier.requireCorrelated(wrong,EXPECTED));
            }
            assertThrows(IllegalArgumentException.class,
                    ()->new SyntheticIso8583CorrelationVerifier.RoutingContext(
                            "ACQUIRER1","FORWARDER1","SYN_NODE_A","0200"));
        }
    }

    @Test void tc09009WrongAmountRrnStanDe7OrFingerprintFailClosed() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var verifier=new SyntheticIso8583CorrelationVerifier(source(pg));
            var v=observation();
            var mismatches=new SyntheticIso8583CorrelationVerifier.Observation[]{
                    new SyntheticIso8583CorrelationVerifier.Observation(v.paymentId(),
                            v.terminalId(),v.rrn(),v.stan(),v.originalDe7(),
                            v.amountMinor()+1,v.currency(),v.processingCode(),EXPECTED,
                            v.requestFingerprint()),
                    new SyntheticIso8583CorrelationVerifier.Observation(v.paymentId(),
                            v.terminalId(),"SYN000000002",v.stan(),v.originalDe7(),
                            v.amountMinor(),v.currency(),v.processingCode(),EXPECTED,
                            v.requestFingerprint()),
                    new SyntheticIso8583CorrelationVerifier.Observation(v.paymentId(),
                            v.terminalId(),v.rrn(),654321,v.originalDe7(),
                            v.amountMinor(),v.currency(),v.processingCode(),EXPECTED,
                            v.requestFingerprint()),
                    new SyntheticIso8583CorrelationVerifier.Observation(v.paymentId(),
                            v.terminalId(),v.rrn(),v.stan(),"1115131026",
                            v.amountMinor(),v.currency(),v.processingCode(),EXPECTED,
                            v.requestFingerprint()),
                    new SyntheticIso8583CorrelationVerifier.Observation(v.paymentId(),
                            v.terminalId(),v.rrn(),v.stan(),v.originalDe7(),
                            v.amountMinor(),v.currency(),v.processingCode(),EXPECTED,
                            "f".repeat(64))
            };
            for(var candidate:mismatches) {
                assertThrows(SyntheticIso8583CorrelationVerifier.CorrelationMismatchException.class,
                        ()->verifier.requireCorrelated(candidate,EXPECTED));
            }
        }
    }

    @Test void tc09009AbsentPaymentAndUntrustedExpectationAreNotCorrelated() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var verifier=new SyntheticIso8583CorrelationVerifier(source(pg));
            var v=observation();
            var missing=new SyntheticIso8583CorrelationVerifier.Observation(
                    UUID.randomUUID(),v.terminalId(),v.rrn(),v.stan(),v.originalDe7(),
                    v.amountMinor(),v.currency(),v.processingCode(),EXPECTED,v.requestFingerprint());
            assertThrows(SyntheticIso8583CorrelationVerifier.CorrelationMismatchException.class,
                    ()->verifier.requireCorrelated(missing,EXPECTED));
            var unrelatedExpected=new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "OTHERACQ","FORWARDER1","SYN_NODE_A","0100");
            assertThrows(SyntheticIso8583CorrelationVerifier.CorrelationMismatchException.class,
                    ()->verifier.requireCorrelated(v,unrelatedExpected));
        }
    }
}
