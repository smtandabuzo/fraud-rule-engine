package com.fraudengine.payment.lifecycle;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * Synthetic-only authenticated inspection input boundary. HMAC proves possession of
 * a configured source key, not that an external issuer's financial outcome is true.
 * No payment state transition, issuer call, or automated reconciliation is permitted.
 *
 * An external adapter must authenticate its transport and map only vetted upstream
 * observations into SignedObservation. Key material is NEVER stored in PostgreSQL.
 */
public final class VerifiedAuthorizationEvidenceGateway {
    private static final Duration MAX_AGE = Duration.ofMinutes(5);
    private static final Duration FUTURE_SKEW = Duration.ofSeconds(30);
    private static final int MAX_SIGNATURE_BYTES = 32;
    private final JdbcPaymentRecoveryRepository repository;
    private final SourceKeyResolver resolver;
    private final Clock clock;

    /** Resolver MUST allowlist (sourceSystem,keyId) and return independently managed keys. */
    @FunctionalInterface
    public interface SourceKeyResolver {
        SecretKey resolve(String sourceSystem, String keyId);
    }

    public record SignedObservation(UUID paymentId, String sourceSystem, String keyId,
                                    String sourceReference, String requestFingerprint,
                                    String evidenceDigest,
                                    SyntheticPaymentLifecycle.Authorization observedOutcome,
                                    Instant observedAt, String signatureBase64) {
        public SignedObservation {
            Objects.requireNonNull(paymentId);
            if (sourceSystem == null || !sourceSystem.matches("[A-Z][A-Z0-9_]{2,31}")
                    || keyId == null || !keyId.matches("[A-Za-z0-9_-]{1,48}")
                    || sourceReference == null || sourceReference.isBlank()
                    || sourceReference.length() > 128
                    || requestFingerprint == null || !requestFingerprint.matches("[0-9a-f]{64}")
                    || evidenceDigest == null || !evidenceDigest.matches("[0-9a-f]{64}")
                    || observedOutcome == null
                    || observedOutcome == SyntheticPaymentLifecycle.Authorization.PENDING
                    || observedAt == null || signatureBase64 == null
                    || signatureBase64.length() > 64)
                throw new IllegalArgumentException("Malformed signed inspection observation");
        }
    }

    public static final class UntrustedObservationException extends RuntimeException {
        public UntrustedObservationException() {
            super("Inspection observation signature, source, or freshness invalid");
        }
    }

    public VerifiedAuthorizationEvidenceGateway(JdbcPaymentRecoveryRepository repository,
                                                 SourceKeyResolver resolver, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.resolver = Objects.requireNonNull(resolver);
        this.clock = Objects.requireNonNull(clock);
    }

    public JdbcPaymentRecoveryRepository.EvidenceWrite verifyAndRecord(
            JdbcPaymentRecoveryRepository.Claim claim, SignedObservation observation)
            throws SQLException {
        Objects.requireNonNull(claim);
        Objects.requireNonNull(observation);
        if (claim.phase() != JdbcPaymentRecoveryRepository.Phase.AUTHORIZATION
                || !claim.paymentId().equals(observation.paymentId()))
            throw new UntrustedObservationException();
        Instant now = clock.instant();
        // Clock is injectable for deterministic testing; do not trust sender-side time.
        if (observation.observedAt().isBefore(now.minus(MAX_AGE))
                || observation.observedAt().isAfter(now.plus(FUTURE_SKEW)))
            throw new UntrustedObservationException();
        SecretKey key;
        try {
            key = resolver.resolve(observation.sourceSystem(), observation.keyId());
        } catch (RuntimeException ex) {
            throw new UntrustedObservationException();
        }
        if (key == null || !"HmacSHA256".equals(key.getAlgorithm()))
            throw new UntrustedObservationException();
        byte[] supplied;
        try {
            supplied = Base64.getDecoder().decode(observation.signatureBase64());
        } catch (IllegalArgumentException ex) {
            throw new UntrustedObservationException();
        }
        if (supplied.length != MAX_SIGNATURE_BYTES)
            throw new UntrustedObservationException();
        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            expected = mac.doFinal(canonicalBytes(observation));
        } catch (GeneralSecurityException ex) {
            throw new UntrustedObservationException();
        }
        if (!MessageDigest.isEqual(expected, supplied))
            throw new UntrustedObservationException();
        return repository.recordAuthorizationEvidence(claim,
                new JdbcPaymentRecoveryRepository.ReconciliationEvidence(
                        observation.sourceSystem(), observation.sourceReference(),
                        observation.requestFingerprint(), observation.evidenceDigest(),
                        observation.observedOutcome()));
    }

    /**
     * Canonical binary representation for verifying reconciliation evidence associated
     * with an ISO 8583-based synthetic payment workflow. Domain-separated, versioned
     * and length-prefixed fields ensure unambiguous HMAC-SHA256 verification.
     *
     * This is an internal evidence-signing contract, NOT an ISO 8583 message or a
     * replacement for network message authentication (for example, DE64/DE128).
     * Do not include raw ISO messages or sensitive cardholder data in this payload.
     * Network transaction correlation must be established separately through trusted
     * ISO 8583 identifiers and routing context before accepting authoritative outcomes.
     */
    static byte[] canonicalBytes(SignedObservation value) {
        String[] fields = {"SPEC09-SYNTHETIC-EVIDENCE-V1", value.paymentId().toString(),
                "AUTHORIZATION", value.sourceSystem(), value.keyId(),
                value.sourceReference(), value.requestFingerprint(),
                value.evidenceDigest(), value.observedOutcome().name(),
                value.observedAt().toString()};
        int length = 0;
        for (String field : fields) length = Math.addExact(length,
                Math.addExact(4, field.getBytes(StandardCharsets.UTF_8).length));
        ByteBuffer buffer = ByteBuffer.allocate(length);
        for (String field : fields) {
            byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
            buffer.putInt(bytes.length).put(bytes);
        }
        return buffer.array();
    }
}
