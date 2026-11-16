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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SyntheticPaymentAuthorizationOrchestratorIntegrationTest {
    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001", 123456,
                "1115131025", 10000, "710", "010000");
    }

    private static SyntheticAtmFraudGate.TrustedAtmContext trusted() {
        return new SyntheticAtmFraudGate.TrustedAtmContext(
                "synthetic-account-1", "synthetic-customer-1", "ZA", "trusted-fixture-v1");
    }

    private static SyntheticPaymentCommandService payments(PostgreSQLContainer<?> pg) {
        var ds = new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
    }

    private static void schema(PostgreSQLContainer<?> pg) throws Exception {
        try (var connection=DriverManager.getConnection(pg.getJdbcUrl(),
                pg.getUsername(), pg.getPassword());
             var statement=connection.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    private static SyntheticPaymentAuthorizationOrchestrator orchestrator(
            SyntheticPaymentCommandService payments, SyntheticAtmFraudGate.Client fraud,
            SyntheticPaymentAuthorizationOrchestrator.TrustedFundsResolver funds) {
        return new SyntheticPaymentAuthorizationOrchestrator(
                new SyntheticPaymentFraudAssessmentService(payments, fraud, Duration.ofMillis(250)),
                payments, funds);
    }

    @Test void tc09003IssuerApprovalPersistedBeforeReturningAndReplayDoesNotReinvoke() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            schema(pg);
            var fraudCalls = new AtomicInteger();
            var issuerCalls = new AtomicInteger();
            SyntheticAtmFraudGate.Client approved=(a,d)->{
                fraudCalls.incrementAndGet(); return SyntheticAtmFraudGate.Verdict.APPROVED;
            };
            SyntheticPaymentAuthorizationOrchestrator.TrustedFundsResolver funds=terminal->{
                issuerCalls.incrementAndGet();
                return new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",10000);
            };
            var first=orchestrator(payments(pg),approved,funds);
            var result=first.authorize(command(),trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED,result.status());
            assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,result.payment().authorization());
            assertEquals("00",result.simulatedIssuerResponseCode());
            assertEquals(result.payment(),payments(pg).find(command().paymentId()).orElseThrow(),
                    "Approved response must reflect committed PostgreSQL state");

            var repeat=orchestrator(payments(pg),approved,funds).authorize(command(),trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED,repeat.status());
            assertEquals(result.payment(),repeat.payment());
            assertEquals("00", repeat.simulatedIssuerResponseCode(),
                    "Replay must return the committed original synthetic issuer response");
            assertEquals("00", payments(pg).findRecordedAuthorization(command().paymentId())
                    .orElseThrow().issuerResponseCode());
            assertEquals(1,fraudCalls.get());
            assertEquals(1,issuerCalls.get());
        }
    }

    @Test void tc09003InsufficientFundsDeclinesWithDistinctIssuerCodeAndNoDispense() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            schema(pg);
            var svc=payments(pg);
            var outcome=orchestrator(svc, (a,d)->SyntheticAtmFraudGate.Verdict.APPROVED,
                    terminal->new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",9999))
                    .authorize(command(),trusted());
            assertEquals("51",outcome.simulatedIssuerResponseCode());
            assertEquals(SyntheticPaymentLifecycle.Authorization.DECLINED,outcome.payment().authorization());
            assertEquals(outcome.payment(),payments(pg).find(command().paymentId()).orElseThrow());
            assertEquals("51", payments(pg).findRecordedAuthorization(command().paymentId())
                    .orElseThrow().issuerResponseCode());
            var replay = orchestrator(payments(pg), (a,d) -> {
                fail("Replay must not call fraud again");
                return SyntheticAtmFraudGate.Verdict.APPROVED;
            }, terminal -> {
                fail("Replay must not call simulated issuer again");
                return null;
            }).authorize(command(), trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED, replay.status());
            assertEquals("51", replay.simulatedIssuerResponseCode());
            assertThrows(IllegalStateException.class,
                    () -> svc.beginDispense(command().paymentId(),1));
        }
    }

    @Test void tc09003FraudDeclineOrMissingFixtureNeverInvokesUntrustedIssuer() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        for (var fraudVerdict:new SyntheticAtmFraudGate.Verdict[]{
                SyntheticAtmFraudGate.Verdict.BLOCKED,
                SyntheticAtmFraudGate.Verdict.UNAVAILABLE}) {
            try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
                pg.start(); schema(pg);
                var fundsCalls=new AtomicInteger();
                var outcome=orchestrator(payments(pg),(a,d)->fraudVerdict, terminal->{
                    fundsCalls.incrementAndGet();
                    return new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",100000);
                }).authorize(command(),trusted());
                assertNull(outcome.simulatedIssuerResponseCode());
                assertEquals(0,fundsCalls.get());
                assertEquals(fraudVerdict==SyntheticAtmFraudGate.Verdict.BLOCKED
                        ? SyntheticPaymentLifecycle.Authorization.DECLINED
                        : SyntheticPaymentLifecycle.Authorization.UNKNOWN, outcome.payment().authorization());
                assertEquals(outcome.payment(),payments(pg).find(command().paymentId()).orElseThrow());
            }
        }

        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var outcome=orchestrator(payments(pg),(a,d)->SyntheticAtmFraudGate.Verdict.APPROVED,
                    terminal->null).authorize(command(),trusted());
            assertEquals(SyntheticPaymentLifecycle.Authorization.UNKNOWN,outcome.payment().authorization());
            assertNull(outcome.simulatedIssuerResponseCode());
            assertEquals(outcome.payment(),payments(pg).find(command().paymentId()).orElseThrow());
        }
    }

    @Test void tc09005FraudDeclineNeverMasqueradesAsIssuer51OnReplay() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var first=orchestrator(payments(pg),
                    (a,d)->SyntheticAtmFraudGate.Verdict.BLOCKED,
                    terminal->{ fail("Fraud decline must not contact issuer fixture"); return null; });
            var declined=first.authorize(command(),trusted());
            assertEquals(SyntheticPaymentLifecycle.Authorization.DECLINED,declined.payment().authorization());
            assertNull(declined.simulatedIssuerResponseCode());
            var recorded=payments(pg).findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertNull(recorded.issuerResponseCode());
            var replay=orchestrator(payments(pg),
                    (a,d)->{ fail("Replay must not reassess fraud"); return null; },
                    terminal->{ fail("Replay must not contact issuer fixture"); return null; })
                    .authorize(command(),trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED,replay.status());
            assertNull(replay.simulatedIssuerResponseCode());
            assertEquals(declined.payment(),replay.payment());
        }
    }

    @Test void tc09005StaleIssuerDecisionCannotOverwriteCommittedResponse() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var first=payments(pg);
            var second=payments(pg);
            first.submit(command());
            var approved=new SyntheticIssuerAuthorization.Decision(
                    SyntheticPaymentLifecycle.Authorization.APPROVED,"00");
            var declined=new SyntheticIssuerAuthorization.Decision(
                    SyntheticPaymentLifecycle.Authorization.DECLINED,"51");
            first.saveIssuerDecision(command().paymentId(),0,approved);
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    ()->second.saveIssuerDecision(command().paymentId(),0,declined));
            var recorded=second.findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals("00",recorded.issuerResponseCode());
            assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,recorded.payment().authorization());
            assertEquals(1,recorded.payment().version());
        }
    }

    private static JdbcPaymentRecoveryRepository recovery(PostgreSQLContainer<?> pg) {
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return new JdbcPaymentRecoveryRepository(ds);
    }

    private static SyntheticPaymentAuthorizationOrchestrator ownedOrchestrator(
            PostgreSQLContainer<?> pg, SyntheticPaymentAuthorizationOrchestrator.TrustedFundsResolver funds,
            Duration lease) {
        var svc=payments(pg);
        return new SyntheticPaymentAuthorizationOrchestrator(
                new SyntheticPaymentFraudAssessmentService(svc,
                        (assessment,deadline)->SyntheticAtmFraudGate.Verdict.APPROVED,
                        Duration.ofMillis(250)),
                svc,funds,Duration.ZERO,Duration.ofMillis(25),recovery(pg),lease);
    }

    @Test void tc09009OwnedIssuerCommitIsAtomicAndIdenticalReplayDoesNotReprocess() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var calls=new AtomicInteger();
            var first=ownedOrchestrator(pg,terminal->{
                calls.incrementAndGet();
                return new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",10000);
            },Duration.ofSeconds(3)).authorize(command(),trusted());
            assertEquals("00",first.simulatedIssuerResponseCode());
            assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,first.payment().authorization());
            var again=ownedOrchestrator(pg,terminal->{
                fail("Replay must not resolve issuer fixture"); return null;
            },Duration.ofSeconds(3)).authorize(command(),trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED,again.status());
            assertEquals("00",again.simulatedIssuerResponseCode());
            assertEquals(1,calls.get());
            assertTrue(recovery(pg).reserveOriginalProcessing(command().paymentId(),
                    Duration.ofSeconds(2)).isEmpty(),"Original processing is permanently single-use");
        }
    }

    @Test void tc09009UnfencedLegacyIssuerWriterCannotBypassProcessingReservation() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var svc=payments(pg);
            svc.submit(command());
            var claim=recovery(pg).reserveOriginalProcessing(
                    command().paymentId(),Duration.ofSeconds(3)).orElseThrow();
            var approval=new SyntheticIssuerAuthorization.Decision(
                    SyntheticPaymentLifecycle.Authorization.APPROVED,"00");
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    ()->svc.saveIssuerDecision(command().paymentId(),0,approval));
            var committed=svc.saveIssuerDecisionWithProcessingClaim(
                    command().paymentId(),0,approval,claim);
            assertEquals("00",committed.issuerResponseCode());
            assertThrows(JdbcPaymentLifecycleRepository.StaleProcessingClaimException.class,
                    ()->svc.saveIssuerDecisionWithProcessingClaim(command().paymentId(),1,approval,claim));
        }
    }

    @Test void tc09009ExpiredOriginalProcessingCannotCommitIssuerApproval() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var attempt=ownedOrchestrator(pg,terminal->{
                try {Thread.sleep(230);} catch(InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted synthetic fixture");
                }
                return new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1",10000);
            },Duration.ofMillis(120));
            assertThrows(JdbcPaymentLifecycleRepository.StaleProcessingClaimException.class,
                    ()->attempt.authorize(command(),trusted()));
            var recorded=payments(pg).findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
            assertTrue(recovery(pg).reserveOriginalProcessing(command().paymentId(),
                    Duration.ofSeconds(2)).isEmpty());
            assertEquals(command().paymentId(),recovery(pg).claimNext(Duration.ofSeconds(2))
                    .orElseThrow().paymentId(),"Only inspection may resume after expiry");
        }
    }

}
