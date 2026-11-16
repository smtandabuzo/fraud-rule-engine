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

class SyntheticPaymentFraudAssessmentServiceIntegrationTest {
    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001", 123456,
                "1115131025", 10000, "710", "010000");
    }

    private static SyntheticAtmFraudGate.TrustedAtmContext trusted() {
        return new SyntheticAtmFraudGate.TrustedAtmContext(
                "synthetic-account-1", "synthetic-customer-1", "ZA", "trusted-fixture-v1");
    }

    private static SyntheticPaymentCommandService payments(PostgreSQLContainer<?> postgres) {
        var source = new PGSimpleDataSource();
        source.setURL(postgres.getJdbcUrl());
        source.setUser(postgres.getUsername());
        source.setPassword(postgres.getPassword());
        return new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source));
    }

    private static void schema(PostgreSQLContainer<?> postgres) throws Exception {
        try(var connection=DriverManager.getConnection(postgres.getJdbcUrl(),
                postgres.getUsername(),postgres.getPassword());
            var statement=connection.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    @Test void tc09002FraudApprovalLeavesDurableIssuerAuthorizationPendingAndReplayDoesNotReassess()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var postgres=new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            schema(postgres);
            var calls=new AtomicInteger();
            SyntheticAtmFraudGate.Client approved=(assessment,deadline)->{
                calls.incrementAndGet();
                assertNotNull(assessment.context());
                return SyntheticAtmFraudGate.Verdict.APPROVED;
            };
            var first = new SyntheticPaymentFraudAssessmentService(
                    payments(postgres), approved, Duration.ofMillis(200));
            var result = first.submitAndAssess(command(),trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED, result.submissionStatus());
            assertEquals(SyntheticAtmFraudGate.Outcome.CONTINUE_TO_SIMULATED_ISSUER, result.fraudOutcome());
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING, result.payment().authorization());
            var second = new SyntheticPaymentFraudAssessmentService(
                    payments(postgres), approved, Duration.ofMillis(200));
            var replay = second.submitAndAssess(command(), trusted());
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED, replay.submissionStatus());
            assertEquals(result.payment(), replay.payment());
            assertNull(replay.fraudOutcome(), "Replay must not invent a fresh fraud result");
            assertEquals(1,calls.get(), "Same transaction must not trigger a second fraud assessment");
        }
    }

    @Test void tc09002FraudBlockedDeclinesAndUnknownIsPersistedWithoutDispense() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        for(var verdict:new SyntheticAtmFraudGate.Verdict[]{
                SyntheticAtmFraudGate.Verdict.BLOCKED, SyntheticAtmFraudGate.Verdict.FLAGGED,
                SyntheticAtmFraudGate.Verdict.UNAVAILABLE}) {
            try(var postgres=new PostgreSQLContainer<>("postgres:16-alpine")) {
                postgres.start();
                schema(postgres);
                var paymentService=payments(postgres);
                var assessmentService=new SyntheticPaymentFraudAssessmentService(paymentService,
                        (assessment,deadline)->verdict,Duration.ofMillis(200));
                var outcome=assessmentService.submitAndAssess(command(),trusted());
                var expected=verdict==SyntheticAtmFraudGate.Verdict.UNAVAILABLE
                        ? SyntheticPaymentLifecycle.Authorization.UNKNOWN
                        : SyntheticPaymentLifecycle.Authorization.DECLINED;
                assertEquals(expected,outcome.payment().authorization());
                assertEquals(1,outcome.payment().version());
                assertThrows(IllegalStateException.class,
                        ()->paymentService.beginDispense(command().paymentId(),1));
                assertEquals(outcome.payment(),payments(postgres).find(command().paymentId()).orElseThrow());
            }
        }
    }

    @Test void tc09002MissingTrustedContextNeverCallsFraudClientAndPersistsUnknown() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var postgres=new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            schema(postgres);
            var calls=new AtomicInteger();
            var service=new SyntheticPaymentFraudAssessmentService(payments(postgres),
                    (assessment,deadline)->{
                        calls.incrementAndGet();
                        return SyntheticAtmFraudGate.Verdict.APPROVED;
                    },Duration.ofMillis(200));
            var result=service.submitAndAssess(command(),null);
            assertEquals(SyntheticPaymentLifecycle.Authorization.UNKNOWN,result.payment().authorization());
            assertEquals(0,calls.get());
        }
    }
    private static JdbcPaymentRecoveryRepository recovery(PostgreSQLContainer<?> pg) {
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return new JdbcPaymentRecoveryRepository(ds);
    }

    @Test void tc09009OwnedFraudStartsBeforeClientAndReplayNeverReassesses() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var owners=recovery(pg);
            var calls=new AtomicInteger();
            var service=new SyntheticPaymentFraudAssessmentService(payments(pg),(a,d)->{
                calls.incrementAndGet();
                assertTrue(owners.claimNext(Duration.ofSeconds(1)).isEmpty(),
                        "Recovery must not claim during active fraud assessment");
                assertTrue(owners.reserveOriginalProcessing(a.command().paymentId(),
                        Duration.ofSeconds(2)).isEmpty(),"Fraud already holds original owner");
                return SyntheticAtmFraudGate.Verdict.APPROVED;
            },Duration.ofMillis(250));
            var original=service.submitAndAssessOwned(command(),trusted(),owners,Duration.ofSeconds(3));
            assertEquals(SyntheticAtmFraudGate.Outcome.CONTINUE_TO_SIMULATED_ISSUER,
                    original.assessment().fraudOutcome());
            assertNotNull(original.claim());
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    original.assessment().payment().authorization());
            var replay=service.submitAndAssessOwned(command(),trusted(),owners,Duration.ofSeconds(3));
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED,
                    replay.assessment().submissionStatus());
            assertNull(replay.claim());
            assertEquals(1,calls.get());
        }
    }

    @Test void tc09009OwnedFraudTerminalResultsReleaseOnlyTheirOwnClaim() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        for(var verdict:new SyntheticAtmFraudGate.Verdict[]{
                SyntheticAtmFraudGate.Verdict.BLOCKED,SyntheticAtmFraudGate.Verdict.UNAVAILABLE}) {
            try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
                pg.start();schema(pg);
                var owners=recovery(pg);
                var service=new SyntheticPaymentFraudAssessmentService(payments(pg),
                        (a,d)->verdict,Duration.ofMillis(250));
                var result=service.submitAndAssessOwned(command(),trusted(),owners,Duration.ofSeconds(3));
                assertNull(result.claim());
                var expected=verdict==SyntheticAtmFraudGate.Verdict.BLOCKED
                        ? SyntheticPaymentLifecycle.Authorization.DECLINED
                        : SyntheticPaymentLifecycle.Authorization.UNKNOWN;
                assertEquals(expected,result.assessment().payment().authorization());
                assertEquals(expected,payments(pg).find(command().paymentId())
                        .orElseThrow().authorization());
                assertNull(payments(pg).findRecordedAuthorization(command().paymentId())
                        .orElseThrow().issuerResponseCode());
                assertTrue(owners.reserveOriginalProcessing(command().paymentId(),
                        Duration.ofSeconds(3)).isEmpty(),"Terminal fraud outcome is single-use");
            }
        }
    }

    @Test void tc09009ExpiredFraudWorkerCannotWriteAfterLeaseAndRecoveryOnlyInspects() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var owners=recovery(pg);
            var service=new SyntheticPaymentFraudAssessmentService(payments(pg),(a,d)->{
                Thread.sleep(250);
                return SyntheticAtmFraudGate.Verdict.BLOCKED;
            },Duration.ofSeconds(1));
            assertThrows(JdbcPaymentLifecycleRepository.StaleProcessingClaimException.class,
                    ()->service.submitAndAssessOwned(command(),trusted(),owners,Duration.ofMillis(120)));
            var recorded=payments(pg).findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
            assertTrue(owners.reserveOriginalProcessing(command().paymentId(),
                    Duration.ofSeconds(2)).isEmpty());
            assertEquals(command().paymentId(),owners.claimNext(Duration.ofSeconds(2))
                    .orElseThrow().paymentId());
        }
    }

}
