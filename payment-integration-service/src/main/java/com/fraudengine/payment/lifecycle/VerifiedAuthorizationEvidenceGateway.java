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
    private final SyntheticIso8583CorrelationVerifier correlationVerifier;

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
        this.correlationVerifier = null; // Legacy synthetic-only evidence v1 fixture path.
    }

    /**
     * Opt-in stronger ingestion path: signed V2 original ISO identity + persisted route.
     * V1 evidence is refused on this instance, even when its HMAC is valid.
     */
    public VerifiedAuthorizationEvidenceGateway(JdbcPaymentRecoveryRepository repository,
                                                 SourceKeyResolver resolver, Clock clock,
                                                 SyntheticIso8583CorrelationVerifier verifier) {
        this.repository = Objects.requireNonNull(repository);
        this.resolver = Objects.requireNonNull(resolver);
        this.clock = Objects.requireNonNull(clock);
        this.correlationVerifier = Objects.requireNonNull(verifier);
    }

    /** V2 domain separation prevents a valid V1 HMAC from signing an ISO identity. */
    public record SignedCorrelatedObservation(SignedObservation evidence,
             SyntheticIso8583CorrelationVerifier.Observation original,
             String signatureBase64) {
        public SignedCorrelatedObservation {
            Objects.requireNonNull(evidence);
            Objects.requireNonNull(original);
            if (signatureBase64 == null || signatureBase64.length() > 64)
                throw new IllegalArgumentException("Malformed correlated signature");
            // The V1 signature field is deliberately unused; only the V2 signature
            // covers the entire evidence AND the complete original ISO/routing tuple.
            if (!evidence.signatureBase64().isEmpty())
                throw new IllegalArgumentException("V1 signature must be absent in V2 envelope");
            // PostgreSQL TIMESTAMPTZ persists microseconds. Refuse sub-microsecond
            // signed V2 input rather than losing precision and later rejecting an
            // otherwise authentic historical record on an impossible exact replay.
            if (evidence.observedAt().getNano() % 1_000 != 0)
                throw new IllegalArgumentException("V2 observation time must use microsecond precision");
        }
    }

    public JdbcPaymentRecoveryRepository.EvidenceWrite verifyAndRecordCorrelated(
            JdbcPaymentRecoveryRepository.Claim claim, SignedCorrelatedObservation signed)
            throws SQLException {
        if (correlationVerifier == null)
            throw new IllegalStateException("Correlated evidence gateway is not configured");
        Objects.requireNonNull(signed);
        var evidence=signed.evidence();
        var original=signed.original();
        if (!evidence.paymentId().equals(original.paymentId())
                || !evidence.requestFingerprint().equals(original.requestFingerprint()))
            throw new UntrustedObservationException();
        byte[] canonical = canonicalCorrelatedBytes(signed);
        byte[] signature;
        try {
            signature = Base64.getDecoder().decode(signed.signatureBase64());
        } catch (IllegalArgumentException ex) {
            throw new UntrustedObservationException();
        }
        verifySignatureAndClaim(claim,evidence,signed.signatureBase64(),canonical);
        // Verify identity, held routing and recovery lease in ONE JDBC transaction.
        // No separate read-then-write gap: the repository locks work, payment and
        // original route until evidence insertion and commit.
        try {
            return repository.recordCorrelatedAuthorizationEvidence(claim,
                    new JdbcPaymentRecoveryRepository.ReconciliationEvidence(
                            evidence.sourceSystem(), evidence.sourceReference(),
                            evidence.requestFingerprint(), evidence.evidenceDigest(),
                            evidence.observedOutcome()), original,
                    new JdbcPaymentRecoveryRepository.SignedEvidenceAudit(
                            evidence.sourceSystem(),evidence.keyId(),
                            evidence.observedAt(),canonical,signature));
        } catch (JdbcPaymentRecoveryRepository.ConflictingReconciliationEvidenceException ex) {
            // An authenticated but uncorrelated ISO observation must never be
            // accepted or exposed as an ordinary persistence conflict. Preserve
            // StaleRecoveryEvidenceLeaseException for ownership fencing failures.
            throw new UntrustedObservationException();
        }
    }

    /**
     * Historical HMAC integrity check using the retained canonical V2 bytes and
     * configured (source,keyId) resolver. Does not reapply age/freshness, since
     * historical observations must not age out of audit. Does NOT prove that the
     * historic issuer observation was financially authoritative or that the
     * database has not been changed by a privileged owner.
     */
    public boolean verifyRetainedCorrelatedAudit(UUID paymentId) throws SQLException {
        if (correlationVerifier == null)
            throw new IllegalStateException("Correlated evidence gateway is not configured");
        // Corrupted persisted audit bytes or metadata must fail closed rather
        // than escape as a constructor validation exception.
        java.util.Optional<JdbcPaymentRecoveryRepository.SignedEvidenceAudit> audit;
        try {
            audit=repository.findSignedAuthorizationAudit(Objects.requireNonNull(paymentId));
        } catch (IllegalArgumentException invalidStoredAudit) {
            return false;
        }
        if (audit.isEmpty()) return false;
        var entry=audit.orElseThrow();
        SecretKey key;
        try {
            key=resolver.resolve(entry.sourceSystem(),entry.keyId());
        } catch (RuntimeException ex) {
            return false;
        }
        if (key==null || !"HmacSHA256".equals(key.getAlgorithm())) return false;
        try {
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(key);
            if (!MessageDigest.isEqual(mac.doFinal(entry.canonicalPayload()),
                    entry.signature())) return false;
            String[] fields=decodeRetainedV2Fields(entry.canonicalPayload());
            if (fields==null
                    || !"SPEC09-SYNTHETIC-CORRELATED-EVIDENCE-V2".equals(fields[0])
                    || !entry.sourceSystem().equals(fields[3])
                    || !entry.keyId().equals(fields[4])
                    || !entry.observedAt().toString().equals(fields[9])
                    || !fields[6].equals(fields[18])) return false;
            return repository.matchesRetainedCorrelatedFields(paymentId,fields);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            return false;
        }
    }

    public JdbcPaymentRecoveryRepository.EvidenceWrite verifyAndRecord(
            JdbcPaymentRecoveryRepository.Claim claim, SignedObservation observation)
            throws SQLException {
        // Legacy V1 fixture path cannot write through the route-bound gateway.
        if (correlationVerifier != null) throw new UntrustedObservationException();
        verifySignatureAndClaim(claim,observation,observation.signatureBase64(),
                canonicalBytes(observation));
        return writeEvidence(claim,observation);
    }

    private void verifySignatureAndClaim(JdbcPaymentRecoveryRepository.Claim claim,
            SignedObservation observation, String signature, byte[] canonical) {
        Objects.requireNonNull(claim);
        Objects.requireNonNull(observation);
        if (claim.phase() != JdbcPaymentRecoveryRepository.Phase.AUTHORIZATION
                || !claim.paymentId().equals(observation.paymentId()))
            throw new UntrustedObservationException();
        Instant now = clock.instant();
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
            supplied = Base64.getDecoder().decode(signature);
        } catch (IllegalArgumentException ex) {
            throw new UntrustedObservationException();
        }
        if (supplied.length != MAX_SIGNATURE_BYTES)
            throw new UntrustedObservationException();
        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            expected = mac.doFinal(canonical);
        } catch (GeneralSecurityException ex) {
            throw new UntrustedObservationException();
        }
        if (!MessageDigest.isEqual(expected, supplied))
            throw new UntrustedObservationException();
    }

    private JdbcPaymentRecoveryRepository.EvidenceWrite writeEvidence(
            JdbcPaymentRecoveryRepository.Claim claim, SignedObservation observation)
            throws SQLException {
        return repository.recordAuthorizationEvidence(claim,
                new JdbcPaymentRecoveryRepository.ReconciliationEvidence(
                        observation.sourceSystem(), observation.sourceReference(),
                        observation.requestFingerprint(), observation.evidenceDigest(),
                        observation.observedOutcome()));
    }

    /**
     * V2 uniquely signs all original synthetic transaction attributes and routing.
     * The internal binary evidence format is NOT an ISO 8583 interchange message.
     */
    static byte[] canonicalCorrelatedBytes(SignedCorrelatedObservation value) {
        var e=value.evidence();
        var o=value.original();
        var route=o.routing();
        return encodeFields("SPEC09-SYNTHETIC-CORRELATED-EVIDENCE-V2",
                e.paymentId().toString(), "AUTHORIZATION", e.sourceSystem(), e.keyId(),
                e.sourceReference(), e.requestFingerprint(), e.evidenceDigest(),
                e.observedOutcome().name(), e.observedAt().toString(),
                o.paymentId().toString(), o.terminalId(), o.rrn(),
                Integer.toString(o.stan()), o.originalDe7(),
                Long.toString(o.amountMinor()), o.currency(), o.processingCode(),
                o.requestFingerprint(), route.acquiringInstitution(),
                route.forwardingInstitution(), route.sourceNode(), route.originalMti());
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
        return encodeFields("SPEC09-SYNTHETIC-EVIDENCE-V1", value.paymentId().toString(),
                "AUTHORIZATION", value.sourceSystem(), value.keyId(),
                value.sourceReference(), value.requestFingerprint(),
                value.evidenceDigest(), value.observedOutcome().name(),
                value.observedAt().toString());
    }

    /**
     * Strict bounded decoder for the versioned internal V2 signing format.
     * No ISO 8583 parsing, raw packet handling or financial decision.
     * Malformed/overlong encodings fail closed even with a valid HMAC.
     */
    private static String[] decodeRetainedV2Fields(byte[] bytes) {
        if (bytes == null || bytes.length < 23 * 4 || bytes.length > 4096) return null;
        var buffer = ByteBuffer.wrap(bytes);
        String[] fields = new String[23];
        for (int i=0;i<fields.length;i++) {
            if (buffer.remaining()<4) return null;
            int size=buffer.getInt();
            if (size<0 || size>buffer.remaining()) return null;
            byte[] value=new byte[size];
            buffer.get(value);
            try {
                fields[i]=StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(value)).toString();
            } catch (java.nio.charset.CharacterCodingException ex) {
                return null;
            }
        }
        return buffer.hasRemaining() ? null : fields;
    }

    private static byte[] encodeFields(String... fields) {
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
