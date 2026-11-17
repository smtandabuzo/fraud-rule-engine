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

    @Test void tc09009BackfillFindsOnlyOldOrphanedPendingPaymentsAndIsIdempotent() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var orphan=command().paymentId();
            // Simulate a legacy payment created without recovery registration.
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("DELETE FROM payment_recovery_work WHERE payment_id=?")) {
                ps.setObject(1,orphan);
                assertEquals(1,ps.executeUpdate());
            }
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            assertTrue(recovery.status(orphan).isEmpty());
            assertEquals(0,recovery.registerOrphanedAuthorizations(Duration.ofDays(1),10));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("UPDATE payment_lifecycle SET updated_at=now() - INTERVAL '2 days' WHERE payment_id=?")) {
                ps.setObject(1,orphan);
                assertEquals(1,ps.executeUpdate());
            }
            assertEquals(1,recovery.registerOrphanedAuthorizations(Duration.ofDays(1),10));
            assertEquals(0,recovery.registerOrphanedAuthorizations(Duration.ofDays(1),10));
            assertEquals(JdbcPaymentRecoveryRepository.Status.READY,recovery.status(orphan).orElseThrow());
            assertEquals(orphan,recovery.claimNext(Duration.ofSeconds(2)).orElseThrow().paymentId());
        }
    }

    @Test void tc09009BackfillExcludesCompletedIssuerAndPreservesExistingReview() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var id=command().paymentId();
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var claim=recovery.claimNext(Duration.ofSeconds(2)).orElseThrow();
            assertTrue(recovery.flagForReview(claim,"synthetic-evidence","OUTCOME_UNCONFIRMED"));
            assertEquals(0,recovery.registerOrphanedAuthorizations(Duration.ZERO,10));
            assertEquals(JdbcPaymentRecoveryRepository.Status.REVIEW,recovery.status(id).orElseThrow());

            // Remove recovery row to emulate a legacy orphan that already completed issuer authorization.
            var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)));
            payments.saveIssuerDecision(id,0,new SyntheticIssuerAuthorization.Decision(
                    SyntheticPaymentLifecycle.Authorization.APPROVED,"00"));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("DELETE FROM payment_recovery_work WHERE payment_id=?")) {
                ps.setObject(1,id); assertEquals(1,ps.executeUpdate());
            }
            assertEquals(0,recovery.registerOrphanedAuthorizations(Duration.ZERO,10));
            assertTrue(recovery.status(id).isEmpty());
            assertEquals("00",payments.findRecordedAuthorization(id).orElseThrow().issuerResponseCode());
        }
    }

    @Test void tc09009ConcurrentBackfillScannersCannotDoubleRegisterOrphan() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var id=command().paymentId();
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("DELETE FROM payment_recovery_work WHERE payment_id=?")) {
                ps.setObject(1,id); assertEquals(1,ps.executeUpdate());
            }
            var pool=Executors.newFixedThreadPool(2);
            try {
                var start=new CountDownLatch(1);
                var first=pool.submit(()->{start.await(); return new JdbcPaymentRecoveryRepository(source(pg))
                        .registerOrphanedAuthorizations(Duration.ZERO,1);});
                var second=pool.submit(()->{start.await(); return new JdbcPaymentRecoveryRepository(source(pg))
                        .registerOrphanedAuthorizations(Duration.ZERO,1);});
                start.countDown();
                assertEquals(1,first.get(15,TimeUnit.SECONDS)+second.get(15,TimeUnit.SECONDS));
                assertEquals(JdbcPaymentRecoveryRepository.Status.READY,
                        new JdbcPaymentRecoveryRepository(source(pg)).status(id).orElseThrow());
            } finally {
                pool.shutdownNow();
            }
        }
    }
    @Test void tc09009ActiveProcessingReservationDefersRecoveryInspection() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var id=command().paymentId();
            var live=recovery.reserveOriginalProcessing(id,Duration.ofSeconds(3)).orElseThrow();
            assertTrue(recovery.reserveOriginalProcessing(id,Duration.ofSeconds(3)).isEmpty(),
                    "Second worker cannot own the same original processing");
            assertTrue(recovery.claimNext(Duration.ofSeconds(1)).isEmpty(),
                    "Recovery cannot inspect while processing reservation is active");
            assertTrue(recovery.releaseOriginalProcessing(live));
            assertFalse(recovery.releaseOriginalProcessing(live));
            assertTrue(recovery.reserveOriginalProcessing(id,Duration.ofSeconds(2)).isEmpty(),
                    "Original processing reservation may not be reacquired after release");
            assertEquals(id,recovery.claimNext(Duration.ofSeconds(2)).orElseThrow().paymentId());
        }
    }

    @Test void tc09009ExpiredProcessingReservationPermitsInspectionButNotProcessingTakeover() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg); initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var id=command().paymentId();
            var old=recovery.reserveOriginalProcessing(id,Duration.ofMillis(150)).orElseThrow();
            assertTrue(recovery.claimNext(Duration.ofSeconds(1)).isEmpty());
            Thread.sleep(250);
            assertTrue(recovery.reserveOriginalProcessing(id,Duration.ofSeconds(2)).isEmpty(),
                    "Expired processing ownership is never automatically reassigned");
            var inspector=recovery.claimNext(Duration.ofSeconds(3)).orElseThrow();
            assertEquals(id,inspector.paymentId());
            assertNotEquals(old.token(),inspector.token());
            assertTrue(recovery.flagForReview(inspector,"original-unknown","OUTCOME_UNCONFIRMED"));
            assertEquals(JdbcPaymentRecoveryRepository.Status.REVIEW,recovery.status(id).orElseThrow());
        }
    }

    private static JdbcPaymentRecoveryRepository.ReconciliationEvidence evidence(
            String reference, String digest, SyntheticPaymentLifecycle.Authorization outcome) {
        return new JdbcPaymentRecoveryRepository.ReconciliationEvidence(
                "SYNTHETIC_SOURCE",reference,command().requestFingerprint(),digest,outcome);
    }

    @Test void tc09009InspectionEvidenceIsImmutableAndIdenticalReplaySafe() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var lease=recovery.claimNext(Duration.ofSeconds(3)).orElseThrow();
            var first=evidence("correlated-synthetic-1","a".repeat(64),
                    SyntheticPaymentLifecycle.Authorization.APPROVED);
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    recovery.recordAuthorizationEvidence(lease,first));
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.IDENTICAL_REPLAY,
                    recovery.recordAuthorizationEvidence(lease,first));
            assertEquals(first,recovery.findAuthorizationEvidence(command().paymentId()).orElseThrow());
            var payment=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)))
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,payment.payment().authorization());
            assertNull(payment.issuerResponseCode(),"Evidence must never approve or issue a DE39");
            assertTrue(recovery.flagForReview(lease,"correlated-synthetic-1","OUTCOME_UNCONFIRMED"));
            assertThrows(JdbcPaymentRecoveryRepository.StaleRecoveryEvidenceLeaseException.class,
                    ()->recovery.recordAuthorizationEvidence(lease,first),
                    "REVIEW status revokes inspection lease");
        }
    }

    @Test void tc09009ConflictingEvidenceAndWrongFingerprintAreRejected() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var lease=recovery.claimNext(Duration.ofSeconds(3)).orElseThrow();
            var valid=evidence("synthetic-ref-2","b".repeat(64),
                    SyntheticPaymentLifecycle.Authorization.DECLINED);
            var wrong=new JdbcPaymentRecoveryRepository.ReconciliationEvidence(
                    "SYNTHETIC_SOURCE","synthetic-ref-2","f".repeat(64),"b".repeat(64),
                    SyntheticPaymentLifecycle.Authorization.DECLINED);
            assertThrows(JdbcPaymentRecoveryRepository.ConflictingReconciliationEvidenceException.class,
                    ()->recovery.recordAuthorizationEvidence(lease,wrong));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    recovery.recordAuthorizationEvidence(lease,valid));
            assertThrows(JdbcPaymentRecoveryRepository.ConflictingReconciliationEvidenceException.class,
                    ()->recovery.recordAuthorizationEvidence(lease,evidence("synthetic-ref-2",
                            "c".repeat(64),SyntheticPaymentLifecycle.Authorization.APPROVED)));
            assertEquals(valid,recovery.findAuthorizationEvidence(command().paymentId()).orElseThrow());
        }
    }

    @Test void tc09009ExpiredOrReplacedInspectorCannotRecordEvidence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);initialPayment(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var stale=recovery.claimNext(Duration.ofMillis(120)).orElseThrow();
            Thread.sleep(200);
            var latest=recovery.claimNext(Duration.ofSeconds(3)).orElseThrow();
            var candidate=evidence("synthetic-ref-3","d".repeat(64),
                    SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            assertThrows(JdbcPaymentRecoveryRepository.StaleRecoveryEvidenceLeaseException.class,
                    ()->recovery.recordAuthorizationEvidence(stale,candidate));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    recovery.recordAuthorizationEvidence(latest,candidate));
            assertEquals(candidate,recovery.findAuthorizationEvidence(command().paymentId()).orElseThrow());
        }
    }

}
