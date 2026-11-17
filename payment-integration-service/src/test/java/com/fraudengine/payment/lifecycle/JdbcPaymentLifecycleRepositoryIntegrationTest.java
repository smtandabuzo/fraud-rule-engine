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

import static org.junit.jupiter.api.Assertions.*;

class JdbcPaymentLifecycleRepositoryIntegrationTest {
    private static final String FINGERPRINT = "a".repeat(64);
    private static final String OTHER_FINGERPRINT = "b".repeat(64);

    private static SyntheticPaymentLifecycle payment(UUID id) {
        return SyntheticPaymentLifecycle.pending(id, "ATM00001",
                "SYN000000001", 123456, "1115131025", 10000);
    }

    private static JdbcPaymentLifecycleRepository repository(PostgreSQLContainer<?> postgres) {
        var dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        return new JdbcPaymentLifecycleRepository(dataSource);
    }

    private static void initialize(PostgreSQLContainer<?> postgres) throws Exception {
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                postgres.getUsername(), postgres.getPassword());
             var statement = connection.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    @Test void tc09005CreateReplaysStoredOutcomeAcrossRepositoryInstances() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var first = repository(postgres);
            var pending = payment(UUID.randomUUID());
            var created = first.createOrReplay(pending, FINGERPRINT);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED, created.status());
            var authorized = first.saveTransition(pending,
                    pending.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED));
            assertEquals(1, authorized.version());
            // A fresh JDBC repository/connection replays the *persisted* status.
            var restartedRepository = repository(postgres);
            var replay = restartedRepository.createOrReplay(pending, FINGERPRINT);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED, replay.status());
            assertEquals(authorized, replay.payment());
            assertEquals(authorized, restartedRepository.findById(pending.paymentId()).orElseThrow());
        }
    }

    @Test void tc09005ConflictingIdentityOrFingerprintNeverOverridesExistingPayment() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var repository = repository(postgres);
            var original = payment(UUID.randomUUID());
            repository.createOrReplay(original, FINGERPRINT);
            assertThrows(JdbcPaymentLifecycleRepository.ConflictingRequestException.class,
                    () -> repository.createOrReplay(original, OTHER_FINGERPRINT));
            assertThrows(JdbcPaymentLifecycleRepository.ConflictingRequestException.class,
                    () -> repository.createOrReplay(payment(UUID.randomUUID()), FINGERPRINT));
            assertEquals(original, repository.findById(original.paymentId()).orElseThrow());
        }
    }

    @Test void tc09001ForgedStateJumpIsRejectedBeforeDatabaseWrite() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var repository = repository(postgres);
            var pending = payment(UUID.randomUUID());
            repository.createOrReplay(pending, FINGERPRINT);
            var forged = new SyntheticPaymentLifecycle(pending.paymentId(), pending.terminalId(),
                    pending.rrn(), pending.stan(), pending.originalTransmissionTimestamp(),
                    pending.amountMinorUnits(), pending.currency(), pending.processingCode(), 1,
                    SyntheticPaymentLifecycle.Authorization.APPROVED,
                    SyntheticPaymentLifecycle.Dispense.SUCCEEDED,
                    SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED);
            assertThrows(IllegalArgumentException.class,
                    () -> repository.saveTransition(pending, forged));
            assertEquals(pending, repository.findById(pending.paymentId()).orElseThrow());
        }
    }

    @Test void tc09001StaleVersionCannotOverwriteCommittedTransition() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var first = repository(postgres);
            var competing = repository(postgres);
            var original = payment(UUID.randomUUID());
            first.createOrReplay(original, FINGERPRINT);
            var approved = first.saveTransition(original,
                    original.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED));
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    () -> competing.saveTransition(original,
                            original.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.DECLINED)));
            assertEquals(approved, competing.findById(original.paymentId()).orElseThrow());
            assertThrows(IllegalArgumentException.class,
                    () -> first.saveTransition(original, payment(UUID.randomUUID())
                            .resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED)));
        }
    }

    @Test void tc09009CreationCommitsPaymentAndRecoveryWorkTogether() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            var repository=repository(pg);
            var created=repository.createOrReplay(pending,FINGERPRINT);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED, created.status());
            var recoverySource=new PGSimpleDataSource();
            recoverySource.setURL(pg.getJdbcUrl());
            recoverySource.setUser(pg.getUsername());
            recoverySource.setPassword(pg.getPassword());
            var work=new JdbcPaymentRecoveryRepository(recoverySource);
            assertEquals(JdbcPaymentRecoveryRepository.Status.READY,
                    work.status(pending.paymentId()).orElseThrow());
            assertFalse(work.registerAuthorization(pending.paymentId()),
                    "Replay/manual registration cannot overwrite already committed work");
            var replay=repository.createOrReplay(pending,FINGERPRINT);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED,replay.status());
            assertEquals(JdbcPaymentRecoveryRepository.Status.READY,
                    work.status(pending.paymentId()).orElseThrow());
        }
    }

    @Test void tc09009FailedRecoveryRegistrationRollsBackNewPaymentCreation() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            try (var connection=DriverManager.getConnection(pg.getJdbcUrl(),
                    pg.getUsername(),pg.getPassword());
                 var statement=connection.createStatement()) {
                statement.execute("DROP TABLE payment_recovery_work");
            }
            var repository=repository(pg);
            assertThrows(java.sql.SQLException.class,
                    ()->repository.createOrReplay(pending,FINGERPRINT));
            assertTrue(repository.findById(pending.paymentId()).isEmpty(),
                    "Payment INSERT must not survive failed recovery registration");
            try(var connection=DriverManager.getConnection(pg.getJdbcUrl(),
                    pg.getUsername(),pg.getPassword());
                var statement=connection.createStatement()) {
                statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED,
                    repository.createOrReplay(pending,FINGERPRINT).status(),
                    "Same request can safely retry once dependent schema is restored");
        }
    }
    @Test void tc09009RecoveryLeaseFencesUnknownWriteAfterReclaim() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            var lifecycle=repository(pg);
            lifecycle.createOrReplay(pending,FINGERPRINT);
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl()); ds.setUser(pg.getUsername()); ds.setPassword(pg.getPassword());
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var old=recovery.claimNext(java.time.Duration.ofMillis(120)).orElseThrow();
            Thread.sleep(190);
            var current=recovery.claimNext(java.time.Duration.ofSeconds(3)).orElseThrow();
            assertNotEquals(old.token(),current.token());
            assertThrows(JdbcPaymentLifecycleRepository.StaleRecoveryLeaseException.class,
                    ()->lifecycle.markAuthorizationUnknownWithRecoveryLease(old,0));
            assertEquals(pending,lifecycle.findById(pending.paymentId()).orElseThrow());
            var unknown=lifecycle.markAuthorizationUnknownWithRecoveryLease(current,0);
            assertEquals(SyntheticPaymentLifecycle.Authorization.UNKNOWN,unknown.authorization());
            assertEquals(1,unknown.version());
            assertThrows(JdbcPaymentLifecycleRepository.StaleRecoveryLeaseException.class,
                    ()->lifecycle.markAuthorizationUnknownWithRecoveryLease(current,0));
            assertEquals(unknown,lifecycle.findById(pending.paymentId()).orElseThrow());
        }
    }

    @Test void tc09009RecoveryLeaseCannotOverwriteCommittedIssuerOutcome() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            var lifecycle=repository(pg);
            lifecycle.createOrReplay(pending,FINGERPRINT);
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl()); ds.setUser(pg.getUsername()); ds.setPassword(pg.getPassword());
            var claim=new JdbcPaymentRecoveryRepository(ds).claimNext(
                    java.time.Duration.ofSeconds(3)).orElseThrow();
            var committed=lifecycle.saveIssuerDecision(pending,new SyntheticIssuerAuthorization.Decision(
                    SyntheticPaymentLifecycle.Authorization.APPROVED,"00"));
            assertThrows(JdbcPaymentLifecycleRepository.StaleRecoveryLeaseException.class,
                    ()->lifecycle.markAuthorizationUnknownWithRecoveryLease(claim,0));
            var observed=lifecycle.findRecordedAuthorization(pending.paymentId()).orElseThrow();
            assertEquals(committed,observed);
            assertEquals("00",observed.issuerResponseCode());
        }
    }

    @Test void tc09009IssuerCompletesBeforeRecoveryUnknownCannotBeRewritten() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            var lifecycle=repository(pg);
            lifecycle.createOrReplay(pending,FINGERPRINT);
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl()); ds.setUser(pg.getUsername()); ds.setPassword(pg.getPassword());
            var claim=new JdbcPaymentRecoveryRepository(ds).claimNext(
                    java.time.Duration.ofSeconds(4)).orElseThrow();
            var committed=lifecycle.saveIssuerDecision(pending,new SyntheticIssuerAuthorization.Decision(
                    SyntheticPaymentLifecycle.Authorization.DECLINED,"51"));
            assertThrows(JdbcPaymentLifecycleRepository.StaleRecoveryLeaseException.class,
                    ()->lifecycle.markAuthorizationUnknownWithRecoveryLease(claim,0));
            assertEquals(committed,lifecycle.findRecordedAuthorization(pending.paymentId()).orElseThrow());
            assertEquals("51",lifecycle.findRecordedAuthorization(pending.paymentId())
                    .orElseThrow().issuerResponseCode());
        }
    }

    @Test void tc09009RecoveryUnknownWinsThenLateIssuerCannotApprove() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            var lifecycle=repository(pg);
            lifecycle.createOrReplay(pending,FINGERPRINT);
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl()); ds.setUser(pg.getUsername()); ds.setPassword(pg.getPassword());
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(java.time.Duration.ofSeconds(4)).orElseThrow();
            var unknown=lifecycle.markAuthorizationUnknownWithRecoveryLease(claim,0);
            assertEquals(SyntheticPaymentLifecycle.Authorization.UNKNOWN,unknown.authorization());
            assertThrows(IllegalStateException.class,
                    ()->lifecycle.saveIssuerDecision(unknown,new SyntheticIssuerAuthorization.Decision(
                            SyntheticPaymentLifecycle.Authorization.APPROVED,"00")));
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    ()->lifecycle.saveIssuerDecision(pending,new SyntheticIssuerAuthorization.Decision(
                            SyntheticPaymentLifecycle.Authorization.APPROVED,"00")));
            var stored=lifecycle.findRecordedAuthorization(pending.paymentId()).orElseThrow();
            assertEquals(unknown,stored.payment());
            assertNull(stored.issuerResponseCode());
            assertTrue(recovery.flagForReview(claim,"late-issuer-synthetic","OUTCOME_UNCONFIRMED"));
            assertEquals(JdbcPaymentRecoveryRepository.Status.REVIEW,
                    recovery.status(pending.paymentId()).orElseThrow());
        }
    }

    @Test void tc09009GenericTransitionCannotBypassStartedProcessingOwnership() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); initialize(pg);
            var pending=payment(UUID.randomUUID());
            var lifecycle=repository(pg);
            lifecycle.createOrReplay(pending,FINGERPRINT);
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl());
            ds.setUser(pg.getUsername());
            ds.setPassword(pg.getPassword());
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var owner=recovery.reserveOriginalProcessing(
                    pending.paymentId(),java.time.Duration.ofSeconds(3)).orElseThrow();
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    ()->lifecycle.saveTransition(pending,
                            pending.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED)));
            assertTrue(recovery.releaseOriginalProcessing(owner));
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    ()->lifecycle.saveTransition(pending,
                            pending.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.DECLINED)),
                    "Released reservation cannot reopen generic authorization writer");
            assertEquals(pending,lifecycle.findById(pending.paymentId()).orElseThrow());
            assertNull(lifecycle.findRecordedAuthorization(pending.paymentId())
                    .orElseThrow().issuerResponseCode());
        }
    }

}
