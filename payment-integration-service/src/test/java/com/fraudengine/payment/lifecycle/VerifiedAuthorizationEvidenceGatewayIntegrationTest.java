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

class VerifiedAuthorizationEvidenceGatewayIntegrationTest {
    private static final String SOURCE="SYNTHETIC_SOURCE";
    private static final String KEY_ID="test-key-v1";
    private static final byte[] SECRET="synthetic-only-hmac-key-not-for-production".getBytes(
            java.nio.charset.StandardCharsets.UTF_8);
    private static final Instant NOW=Instant.parse("2026-11-16T09:00:00Z");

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
        try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var statement=c.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
        new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source(pg)))
                .submit(command());
    }

    private static VerifiedAuthorizationEvidenceGateway gateway(JdbcPaymentRecoveryRepository repository) {
        return new VerifiedAuthorizationEvidenceGateway(repository,
                (system,id)->SOURCE.equals(system) && KEY_ID.equals(id)
                        ? new SecretKeySpec(SECRET,"HmacSHA256") : null,
                Clock.fixed(NOW,ZoneOffset.UTC));
    }

    private static VerifiedAuthorizationEvidenceGateway.SignedObservation sign(
            UUID paymentId, String sourceSystem, String keyId, String fingerprint,
            Instant observedAt, String digest,
            SyntheticPaymentLifecycle.Authorization outcome) throws Exception {
        var unsigned=new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                paymentId,sourceSystem,keyId,"reference-v1",fingerprint,digest,outcome,
                observedAt,"");
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET,"HmacSHA256"));
        return new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                paymentId,sourceSystem,keyId,"reference-v1",fingerprint,digest,outcome,
                observedAt,Base64.getEncoder().encodeToString(
                        mac.doFinal(VerifiedAuthorizationEvidenceGateway.canonicalBytes(unsigned))));
    }

    @Test void tc09009AuthenticatedSyntheticSourceEvidenceRecordedWithoutAuthorizing() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var signed=sign(command().paymentId(),SOURCE,KEY_ID,command().requestFingerprint(),
                    NOW,"a".repeat(64),SyntheticPaymentLifecycle.Authorization.APPROVED);
            var gateway=gateway(recovery);
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    gateway.verifyAndRecord(claim,signed));
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.IDENTICAL_REPLAY,
                    gateway.verifyAndRecord(claim,signed));
            var payment=new SyntheticPaymentCommandService(
                    new JdbcPaymentLifecycleRepository(source(pg)))
                    .findRecordedAuthorization(command().paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,payment.payment().authorization());
            assertNull(payment.issuerResponseCode(),"Verified synthetic source is not an authoritative issuer");
        }
    }

    @Test void tc09009RejectTamperedAndUnknownKeyEvidence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var valid=sign(command().paymentId(),SOURCE,KEY_ID,command().requestFingerprint(),
                    NOW,"b".repeat(64),SyntheticPaymentLifecycle.Authorization.DECLINED);
            var forged=new VerifiedAuthorizationEvidenceGateway.SignedObservation(
                    valid.paymentId(),valid.sourceSystem(),valid.keyId(),valid.sourceReference(),
                    valid.requestFingerprint(),"f".repeat(64),valid.observedOutcome(),
                    valid.observedAt(),valid.signatureBase64());
            var gateway=gateway(recovery);
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecord(claim,forged));
            var unknownKey=sign(command().paymentId(),SOURCE,"unknown-key",
                    command().requestFingerprint(),NOW,"b".repeat(64),
                    SyntheticPaymentLifecycle.Authorization.DECLINED);
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecord(claim,unknownKey));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
        }
    }

    @Test void tc09009RejectStaleFutureAndWrongPaymentEvidence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var claim=recovery.claimNext(Duration.ofSeconds(5)).orElseThrow();
            var gateway=gateway(recovery);
            for(var time:new Instant[]{NOW.minus(Duration.ofMinutes(6)),
                    NOW.plus(Duration.ofMinutes(1))}) {
                var observation=sign(command().paymentId(),SOURCE,KEY_ID,command().requestFingerprint(),
                        time,"c".repeat(64),SyntheticPaymentLifecycle.Authorization.UNKNOWN);
                assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                        ()->gateway.verifyAndRecord(claim,observation));
            }
            var wrongPayment=sign(UUID.randomUUID(),SOURCE,KEY_ID,command().requestFingerprint(),
                    NOW,"c".repeat(64),SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            assertThrows(VerifiedAuthorizationEvidenceGateway.UntrustedObservationException.class,
                    ()->gateway.verifyAndRecord(claim,wrongPayment));
            var wrongFingerprint=sign(command().paymentId(),SOURCE,KEY_ID,"f".repeat(64),
                    NOW,"c".repeat(64),SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            assertThrows(JdbcPaymentRecoveryRepository.ConflictingReconciliationEvidenceException.class,
                    ()->gateway.verifyAndRecord(claim,wrongFingerprint));
            assertTrue(recovery.findAuthorizationEvidence(command().paymentId()).isEmpty());
        }
    }

    @Test void tc09009SignedEvidenceStillRequiresCurrentRecoveryLease() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();initialize(pg);
            var recovery=new JdbcPaymentRecoveryRepository(source(pg));
            var old=recovery.claimNext(Duration.ofMillis(120)).orElseThrow();
            Thread.sleep(200);
            var live=recovery.claimNext(Duration.ofSeconds(4)).orElseThrow();
            var signed=sign(command().paymentId(),SOURCE,KEY_ID,command().requestFingerprint(),
                    NOW,"d".repeat(64),SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            var gateway=gateway(recovery);
            assertThrows(JdbcPaymentRecoveryRepository.StaleRecoveryEvidenceLeaseException.class,
                    ()->gateway.verifyAndRecord(old,signed));
            assertEquals(JdbcPaymentRecoveryRepository.EvidenceWrite.RECORDED,
                    gateway.verifyAndRecord(live,signed));
        }
    }
    @Test void tc09009UnverifiedEvidencePersistenceIsNotPublicApi() throws Exception {
        var method=JdbcPaymentRecoveryRepository.class.getDeclaredMethod(
                "recordAuthorizationEvidence",
                JdbcPaymentRecoveryRepository.Claim.class,
                JdbcPaymentRecoveryRepository.ReconciliationEvidence.class);
        assertFalse(java.lang.reflect.Modifier.isPublic(method.getModifiers()),
                "External adapters must not directly invoke raw evidence persistence");
        assertFalse(java.lang.reflect.Modifier.isProtected(method.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isPublic(
                VerifiedAuthorizationEvidenceGateway.class.getMethod(
                        "verifyAndRecord",
                        JdbcPaymentRecoveryRepository.Claim.class,
                        VerifiedAuthorizationEvidenceGateway.SignedObservation.class)
                        .getModifiers()),"Verified source gateway remains the public entrypoint");
    }

}
