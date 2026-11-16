package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Signed full synthetic ISO identity + persisted original routing. Not issuer authority. */
class VerifiedCorrelatedAuthorizationEvidenceIntegrationTest {
    private static final Instant NOW=Instant.parse("2026-11-16T09:00:00Z");
    private static final String SOURCE="SYNTHETIC_SOURCE";
    private static final String KEY="test-key-v2";
    private static final byte[] SECRET="synthetic-correlated-evidence-key-not-for-production"
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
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

    private static void setup(PostgreSQLContainer<?> pg, boolean captureRoute) throws Exception {
        try(var conn=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var statement=conn.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
        var ds=source(pg);
        new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds)).submit(command());
        if (captureRoute) new JdbcOriginalPaymentRoutingRepository(ds)
                .captureBeforeProcessing(command().paymentId(),ROUTE);
    }

    private static SyntheticIso8583CorrelationVerifier.Observation original(
            UUID id,String rrn,int stan,long amount,
            SyntheticIso8583CorrelationVerifier.RoutingContext routing) {
        var c=command();
        return new SyntheticIso8583CorrelationVerifier.Observation(id,c.terminalId(),rrn,
                stan,c.de7(),amount,c.currency(),c.processingCode(),routing,c.requestFingerprint());
    }

    private static VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation signed(
            SyntheticIso8583CorrelationVerifier.Observation original) throws Exception {
        var e=new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                original.paymentId(),SOURCE,KEY,"source-reference-v2",
                original.requestFingerprint(),"a".repeat(64),
                SyntheticPaymentLifecycle.Authorization.APPROVED,NOW,"");
        var unsigned=new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(e,original,"");
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET,"HmacSHA256"));
        return new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(e,original,
                Base64.getEncoder().encodeToString(
                        mac.doFinal(VerifiedAuthorizationEvidenceGateway.canonicalCorrelatedBytes(unsigned))));
    }

    private static VerifiedAuthorizationEvidenceGateway strict(PGSimpleDataSource ds,
            JdbcPaymentRecoveryRepository repository) {
        return new VerifiedAuthorizationEvidenceGateway(repository,
                (system,key)->SOURCE.equals(system)&&KEY.equals(key)
                        ? new SecretKeySpec(SECRET,"HmacSHA256") : null,
                Clock.fixed(NOW,ZoneOffset.UTC),
                new SyntheticIso8583CorrelationVerifier(ds));
    }

    @Test void tc09009V2SignedOriginalTransactionAndStoredRouteRecordOnlyEvidence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var v2=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    gateway.verifyAndRecordCorrelated(claim,v2));
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.IDENTICAL_REPLAY,
                    gateway.verifyAndRecordCorrelated(claim,v2));
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode(),"Signed observation is not issuer authority");
        }
    }

    @Test void tc09009V2ValidSignatureForWrongAcquirerOrRrnFailsCorrelation() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var gateway=strict(ds,recovery);
            var differentRoute=new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER2","FORWARDER1","SYN_NODE_A","0100");
            var wrongRoute=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),differentRoute));
            var wrongRrn=signed(original(command().paymentId(),"SYN000000002",
                    command().stan(),command().amountMinorUnits(),ROUTE));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,wrongRoute));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,wrongRrn));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
        }
    }

    @Test void tc09009V2TamperedBoundIsoFieldsAndDifferentPaymentRejected() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var gateway=strict(ds,recovery);
            var good=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var changed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits()+1,ROUTE));
            var forged=new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(
                    good.evidence(),changed.original(),good.signatureBase64());
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,forged));
            var another=signed(original(UUID.randomUUID(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,another));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
        }
    }

    @Test void tc09009V2MissingOriginalRouteAndUnsignedLegacyPathFailClosed() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,false);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var gateway=strict(ds,recovery);
            var observation=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,observation));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecord(claim,observation.evidence()));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
        }
    }
    @Test void tc09009AtomicV2RejectsExpiredRecoveryLeaseWithoutWriting() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var expired=recovery.claimNext(Duration.ofMillis(150)).orElseThrow();
            Thread.sleep(220);
            var fresh=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            assertThrows(JdbcPaymentRecoveryRepository.StaleRecoveryEvidenceLeaseException.class,
                    ()->gateway.verifyAndRecordCorrelated(expired,signed));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    gateway.verifyAndRecordCorrelated(fresh,signed));
        }
    }

    @Test void tc09009AtomicV2RejectsPreviouslyChangedRoute()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var observation=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            // Mutate the route in a separate committed transaction to model an
            // unauthorized/privileged DB writer. A stale signed original must fail.
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_original_routing SET acquiring_institution='OTHERACQ'
                     WHERE payment_id=?
                    """)) {
                ps.setObject(1,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->strict(ds,recovery).verifyAndRecordCorrelated(claim,observation));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
        }
    }

    /**
     * Genuine two-session PostgreSQL race: a test-only BEFORE INSERT trigger
     * pauses the signed-evidence transaction AFTER its payment/route row locks
     * have been taken. A different JDBC session must time out trying to modify
     * either locked original. The advisory-lock rendezvous avoids timing guesses.
     */
    @Test void tc09009AtomicV2BlocksConcurrentRoutingAndPaymentUpdates() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(20)).orElseThrow();
            var v2=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));

            // Trigger is installed only inside this disposable Testcontainers DB.
            try(var admin=DriverManager.getConnection(pg.getJdbcUrl(),
                    pg.getUsername(),pg.getPassword());
                var statement=admin.createStatement()) {
                statement.execute("""
                        CREATE FUNCTION spec09_wait_before_insert() RETURNS trigger
                        LANGUAGE plpgsql AS '
                        BEGIN
                            PERFORM pg_advisory_xact_lock(9762301);
                            RETURN NEW;
                        END;
                        '
                        """);
                statement.execute("""
                        CREATE TRIGGER spec09_wait_before_insert
                        BEFORE INSERT ON payment_reconciliation_evidence
                        FOR EACH ROW EXECUTE FUNCTION spec09_wait_before_insert()
                        """);
            }

            try(var coordinator=DriverManager.getConnection(pg.getJdbcUrl(),
                    pg.getUsername(),pg.getPassword());
                var coordination=coordinator.createStatement();
                var worker=java.util.concurrent.Executors.newSingleThreadExecutor()) {
                coordination.execute("SELECT pg_advisory_lock(9762301)");
                boolean unlocked=false;
                try {
                    var future=worker.submit(() -> strict(ds,recovery)
                            .verifyAndRecordCorrelated(claim,v2));

                    // Observe the actual INSERT suspended by the test trigger;
                    // V2 has already locked recovery work, payment and original route.
                    boolean paused=false;
                    long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
                    while(System.nanoTime()<deadline && !paused) {
                        try(var check=coordinator.createStatement();
                            var rows=check.executeQuery("""
                                    SELECT 1 FROM pg_stat_activity
                                     WHERE datname=current_database()
                                       AND wait_event_type='Lock'
                                       AND wait_event='advisory'
                                       AND query LIKE '%INSERT INTO payment_reconciliation_evidence%'
                                     LIMIT 1
                                    """)) {
                            paused=rows.next();
                        }
                        if (!paused) Thread.sleep(35);
                    }
                    assertTrue(paused,"V2 insert must be observed waiting inside test trigger");

                    try(var competing=DriverManager.getConnection(pg.getJdbcUrl(),
                            pg.getUsername(),pg.getPassword());
                        var st=competing.createStatement()) {
                        st.execute("SET lock_timeout='350ms'");
                        try(var change=competing.prepareStatement("""
                                UPDATE payment_original_routing
                                   SET acquiring_institution='OTHERACQ'
                                 WHERE payment_id=?
                                """)) {
                            change.setObject(1,command().paymentId());
                            var ex=assertThrows(java.sql.SQLException.class,change::executeUpdate);
                            assertEquals("55P03",ex.getSQLState(),
                                    "A concurrent routing writer must block on V2 row lock");
                        }
                        try(var change=competing.prepareStatement("""
                                UPDATE payment_lifecycle SET amount_minor=amount_minor+1
                                 WHERE payment_id=?
                                """)) {
                            change.setObject(1,command().paymentId());
                            var ex=assertThrows(java.sql.SQLException.class,change::executeUpdate);
                            assertEquals("55P03",ex.getSQLState(),
                                    "A concurrent payment writer must block on V2 row lock");
                        }
                    }

                    coordination.execute("SELECT pg_advisory_unlock(9762301)");
                    unlocked=true;
                    assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                            future.get(12,java.util.concurrent.TimeUnit.SECONDS));
                } finally {
                    if (!unlocked) coordination.execute("SELECT pg_advisory_unlock(9762301)");
                }
            }

            assertEquals(ROUTE,new JdbcOriginalPaymentRoutingRepository(ds)
                    .find(command().paymentId()).orElseThrow());
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isPresent());
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(command().amountMinorUnits(),recorded.payment().amountMinorUnits());
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
        }
    }

    @Test void tc09009V2AuditPersistsCanonicalBytesAndReverifiesAcrossInstances() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var original=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    strict(ds,recovery).verifyAndRecordCorrelated(claim,original));
            var audit=recovery.findSignedAuthorizationAudit(command().paymentId()).orElseThrow();
            assertEquals(SOURCE,audit.sourceSystem());
            assertEquals(KEY,audit.keyId());
            assertEquals(NOW,audit.observedAt());
            assertArrayEquals(VerifiedAuthorizationEvidenceGateway.canonicalCorrelatedBytes(original),
                    audit.canonicalPayload());
            assertArrayEquals(Base64.getDecoder().decode(original.signatureBase64()),
                    audit.signature());
            assertTrue(strict(ds,new JdbcPaymentRecoveryRepository(ds))
                    .verifyRetainedCorrelatedAudit(command().paymentId()));
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.IDENTICAL_REPLAY,
                    strict(ds,recovery).verifyAndRecordCorrelated(claim,original));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    SELECT count(*) FROM payment_signed_evidence_v2 WHERE payment_id=?
                    """)) {
                ps.setObject(1,command().paymentId());
                try(var rs=ps.executeQuery()) { assertTrue(rs.next());assertEquals(1,rs.getInt(1)); }
            }
        }
    }

    @Test void tc09009V2AuditRejectsReSignedReplayAndDetectsDbTampering() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            gateway.verifyAndRecordCorrelated(claim,signed);
            var alteredBase=new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                    signed.evidence().paymentId(),SOURCE,KEY,signed.evidence().sourceReference(),
                    signed.evidence().requestFingerprint(),signed.evidence().evidenceDigest(),
                    signed.evidence().observedOutcome(),NOW.minusSeconds(1),"");
            var unsigned=new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(
                    alteredBase,signed.original(),"");
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET,"HmacSHA256"));
            var distinct=new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(
                    alteredBase,signed.original(),Base64.getEncoder().encodeToString(
                            mac.doFinal(VerifiedAuthorizationEvidenceGateway.canonicalCorrelatedBytes(unsigned))));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,distinct));
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                        UPDATE payment_signed_evidence_v2 SET signature=decode(repeat('00',32),'hex')
                         WHERE payment_id=?
                        """)) {
                ps.setObject(1,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
        }
    }

    @Test void tc09009V2AuditDetectsPersistedEvidenceAndRouteDivergence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            gateway.verifyAndRecordCorrelated(claim,signed);
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_reconciliation_evidence SET source_reference='FORGED'
                     WHERE payment_id=?
                    """)) {
                ps.setObject(1,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()),
                    "Authentic retained bytes must not validate divergent evidence");
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_reconciliation_evidence SET source_reference=?
                     WHERE payment_id=?
                    """)) {
                ps.setString(1,signed.evidence().sourceReference());
                ps.setObject(2,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_original_routing SET acquiring_institution='OTHERACQ'
                     WHERE payment_id=?
                    """)) {
                ps.setObject(1,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()),
                    "Authentic signed bytes must not validate altered original route");
        }
    }

    @Test void tc09009V2AuditDetectsPersistedPaymentIdentityDivergence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            gateway.verifyAndRecordCorrelated(claim,signed);
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_lifecycle SET amount_minor=amount_minor+1 WHERE payment_id=?
                    """)) {
                ps.setObject(1,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
        }
    }

    @Test void tc09009V2RejectsSubMicrosecondObservationTime() throws Exception {
        var original=original(command().paymentId(),command().rrn(),
                command().stan(),command().amountMinorUnits(),ROUTE);
        var evidence=new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                original.paymentId(),SOURCE,KEY,"source-reference-v2",
                original.requestFingerprint(),"a".repeat(64),
                SyntheticPaymentLifecycle.Authorization.APPROVED,
                Instant.parse("2026-11-16T09:00:00.123456789Z"),"");
        assertThrows(IllegalArgumentException.class,
                () -> new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(
                        evidence,original,""));
        var accepted=new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                original.paymentId(),SOURCE,KEY,"source-reference-v2",
                original.requestFingerprint(),"a".repeat(64),
                SyntheticPaymentLifecycle.Authorization.APPROVED,
                Instant.parse("2026-11-16T09:00:00.123456Z"),"");
        assertDoesNotThrow(() ->
                new VerifiedAuthorizationEvidenceGateway.SignedCorrelatedObservation(
                        accepted,original,""));
    }

    @Test void tc09009V2AuditRejectsValidlyResignedIncorrectPaymentAmount() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var accepted=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            gateway.verifyAndRecordCorrelated(claim,accepted);
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));

            // A privileged writer possessing the *test* signing key re-signs
            // a different synthetic amount. The HMAC is mathematically valid;
            // reconciliation must still fail against the stored original payment.
            var forged=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits()+1,ROUTE));
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_signed_evidence_v2
                       SET canonical_payload=?,signature=?
                     WHERE payment_id=?
                    """)) {
                ps.setBytes(1,VerifiedAuthorizationEvidenceGateway.canonicalCorrelatedBytes(forged));
                ps.setBytes(2,Base64.getDecoder().decode(forged.signatureBase64()));
                ps.setObject(3,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            var storedAudit=recovery.findSignedAuthorizationAudit(command().paymentId()).orElseThrow();
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET,"HmacSHA256"));
            assertArrayEquals(mac.doFinal(storedAudit.canonicalPayload()),storedAudit.signature(),
                    "Test must exercise a valid HMAC, not an invalid signature shortcut");
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()),
                    "Valid HMAC must not override persisted original payment identity");
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(command().amountMinorUnits(),recorded.payment().amountMinorUnits());
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
        }
    }

    @Test void tc09009V2AuditRejectsResignedWrongDomain() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            gateway.verifyAndRecordCorrelated(claim,signed);
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));

            // The forged synthetic protocol domain has the SAME byte length as V2.
            // Recompute a valid HMAC to prove rejection is due to domain separation
            // rather than signature failure. This is a disposable DB-only fixture.
            byte[] forged=VerifiedAuthorizationEvidenceGateway
                    .canonicalCorrelatedBytes(signed).clone();
            byte[] domain="SPEC09-SYNTHETIC-CORRELATED-EVIDENCE-V2"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            byte[] wrong="SPEC09-SYNTHETIC-CORRELATED-EVIDENCE-V3"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(domain.length,wrong.length);
            assertArrayEquals(domain,java.util.Arrays.copyOfRange(forged,4,4+domain.length));
            System.arraycopy(wrong,0,forged,4,wrong.length);
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET,"HmacSHA256"));
            byte[] validSignature=mac.doFinal(forged);
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_signed_evidence_v2
                       SET canonical_payload=?,signature=?
                     WHERE payment_id=?
                    """)) {
                ps.setBytes(1,forged);
                ps.setBytes(2,validSignature);
                ps.setObject(3,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            var stored=recovery.findSignedAuthorizationAudit(command().paymentId()).orElseThrow();
            assertArrayEquals(mac.doFinal(stored.canonicalPayload()),stored.signature(),
                    "Retained invalid-domain fixture must have a valid HMAC");
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()),
                    "A re-signed incompatible signing domain must fail closed");
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
        }
    }

    @Test void tc09009V2AuditMalformedRetainedPayloadFailsClosed() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            gateway.verifyAndRecordCorrelated(claim,signed);
            assertTrue(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            // A privileged writer corrupts the signed bytes without dropping the
            // row or violating bytea-length constraints. Forensic verification
            // must fail closed, not claim that the record is authenticated.
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var ps=c.prepareStatement("""
                    UPDATE payment_signed_evidence_v2
                       SET canonical_payload=decode(repeat('00',64),'hex')
                     WHERE payment_id=?
                    """)) {
                ps.setObject(1,command().paymentId());
                assertEquals(1,ps.executeUpdate());
            }
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    recorded.payment().authorization());
            assertNull(recorded.issuerResponseCode());
        }
    }

    @Test void tc09009V2AuditMissingKeyAndLegacyEvidenceAreNotReverified() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();setup(pg,true);
            var ds=source(pg);
            var recovery=new JdbcPaymentRecoveryRepository(ds);
            var claim=recovery.claimNext(Duration.ofSeconds(8)).orElseThrow();
            var signed=signed(original(command().paymentId(),command().rrn(),
                    command().stan(),command().amountMinorUnits(),ROUTE));
            var gateway=strict(ds,recovery);
            assertFalse(gateway.verifyRetainedCorrelatedAudit(command().paymentId()));
            recovery.recordAuthorizationEvidence(claim,
                    new JdbcPaymentRecoveryRepository.ReconciliationEvidence(
                            SOURCE,signed.evidence().sourceReference(),command().requestFingerprint(),
                            signed.evidence().evidenceDigest(),signed.evidence().observedOutcome()));
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecordCorrelated(claim,signed));
            assertTrue(recovery.findSignedAuthorizationAudit(command().paymentId()).isEmpty());
            var noKeys=new VerifiedAuthorizationEvidenceGateway(recovery,
                    (source,key)->null,Clock.fixed(NOW,ZoneOffset.UTC),
                    new SyntheticIso8583CorrelationVerifier(ds));
            assertFalse(noKeys.verifyRetainedCorrelatedAudit(command().paymentId()));
        }
    }

}
