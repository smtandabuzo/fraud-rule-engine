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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class JdbcPaymentRecoveryRepositoryIntegrationTest {
    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001", 123456,
                "1115131025", 10000, "710", "010000");
    }

    private static PGSimpleDataSource source(PostgreSQLContainer<?> pg) {
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return ds;
    }

    private static void initialize(PostgreSQLContainer<?> pg) throws Exception {
        try(var c=DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(),pg.getPassword());
            var ps=c.createStatement()) {
            ps.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    private static void initialPayment(PostgreSQLContainer<?> pg) throws Exception {
        new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)))
                .submit(command());
    }

    @Test void tc09009CompetingWorkersCannotClaimOneUnexpiredLeaseTwice() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            assertFalse(recovery.registerAuthorization(command().paymentId()), "Recovery work is already registered atomically with payment");
            assertFalse(recovery.registerAuthorization(command().paymentId()));
            var pool=Executors.newFixedThreadPool(2);
            try {
                var start=new CountDownLatch(1);
                var first=pool.submit(() -> { start.await(); return new JdbcPaymentRecoveryRepository(source(pg))
                        .claimNext(Duration.ofSeconds(3)); });
                var second=pool.submit(() -> { start.await(); return new JdbcPaymentRecoveryRepository(source(pg))
                        .claimNext(Duration.ofSeconds(3)); });
                start.countDown();
                var a=first.get(10, TimeUnit.SECONDS);
                var b=second.get(10, TimeUnit.SECONDS);
                assertEquals(1,(a.isPresent()?1:0)+(b.isPresent()?1:0));
                var claim=a.or(()->b).orElseThrow();
                assertEquals(1,claim.attempts());
                assertEquals(JdbcPaymentRecoveryRepository.Phase.AUTHORIZATION,claim.phase());
                assertEquals(JdbcPaymentRecoveryRepository.Status.LEASED,
                        recovery.status(command().paymentId()).orElseThrow());
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test void tc09009ExpiredLeaseCanBeReclaimedButStaleTokenIsFenced() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var workerA=new JdbcPaymentRecoveryRepository(source(pg));
            var workerB=new JdbcPaymentRecoveryRepository(source(pg));
            assertFalse(workerA.registerAuthorization(command().paymentId()), "Recovery work is already registered atomically with payment");
            var old=workerA.claimNext(Duration.ofMillis(120)).orElseThrow();
            Thread.sleep(190);
            var current=workerB.claimNext(Duration.ofSeconds(2)).orElseThrow();
            assertNotEquals(old.token(),current.token());
            assertEquals(2,current.attempts());
            assertFalse(workerA.flagForReview(old,"synthetic-source-ref","OUTCOME_UNCONFIRMED"));
            assertEquals(JdbcPaymentRecoveryRepository.Status.LEASED,
                    workerA.status(command().paymentId()).orElseThrow());
            assertTrue(workerB.flagForReview(current,"synthetic-source-ref","OUTCOME_UNCONFIRMED"));
            assertEquals(JdbcPaymentRecoveryRepository.Status.REVIEW,
                    workerA.status(command().paymentId()).orElseThrow());
            assertTrue(workerA.claimNext(Duration.ofSeconds(1)).isEmpty());
        }
    }

    @Test void tc09009CompletedAuthorizationCannotBeClaimedOrReopened() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)));
            assertFalse(recovery.registerAuthorization(command().paymentId()), "Recovery work is already registered atomically with payment");
            var claim=recovery.claimNext(Duration.ofSeconds(2)).orElseThrow();
            payments.saveIssuerDecision(command().paymentId(),0,
                    new SyntheticIssuerAuthorization.Decision(
                            SyntheticPaymentLifecycle.Authorization.APPROVED,"00"));
            assertFalse(recovery.flagForReview(claim,"synthetic-ref","OUTCOME_UNCONFIRMED"));
            assertTrue(recovery.claimNext(Duration.ofSeconds(1)).isEmpty());
            assertFalse(recovery.registerAuthorization(command().paymentId()));
            assertEquals("00",payments.findRecordedAuthorization(command().paymentId())
                    .orElseThrow().issuerResponseCode());
        }
    }

    @Test void tc09009RecoveryNeverReauthorizesAnUnknownPayment() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)));
            var unknown=payments.resolveAuthorization(command().paymentId(),0,
                    SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            assertFalse(recovery.registerAuthorization(command().paymentId()), "Recovery work is already registered atomically with payment");
            var lease=recovery.claimNext(Duration.ofSeconds(2)).orElseThrow();
            assertTrue(recovery.flagForReview(lease,null,"SOURCE_UNAVAILABLE"));
            assertEquals(JdbcPaymentRecoveryRepository.Status.REVIEW,
                    recovery.status(command().paymentId()).orElseThrow());
            assertEquals(unknown, payments.find(command().paymentId()).orElseThrow());
            assertThrows(IllegalStateException.class,
                    ()->payments.beginDispense(command().paymentId(),1));
        }
    }
}
