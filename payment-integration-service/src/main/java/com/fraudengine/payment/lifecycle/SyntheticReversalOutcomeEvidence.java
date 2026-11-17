package com.fraudengine.payment.lifecycle;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Versioned signed synthetic reconciliation observation, NOT ISO 8583, real
 * issuer evidence, cash dispense evidence or a financial transaction.
 *
 * Trust key is provisioned independently of the request. This class verifies
 * provenance of demo fixture bytes; it does not prove an issuer posted a reversal.
 */
public final class SyntheticReversalOutcomeEvidence {
    private static final byte[] DOMAIN =
            "spec09:synthetic-reversal:authoritative-observation:v1"
                    .getBytes(StandardCharsets.US_ASCII);
    private SyntheticReversalOutcomeEvidence() {}

    public enum Outcome { CONFIRMED, FAILED }

    public record Observation(UUID paymentId, UUID attemptToken, String fingerprint,
                              String originalDe90, String sourceReference,
                              Outcome outcome, Instant observedAt, byte[] signature) {
        public Observation {
            Objects.requireNonNull(paymentId);
            Objects.requireNonNull(attemptToken);
            Objects.requireNonNull(outcome);
            Objects.requireNonNull(observedAt);
            if (fingerprint == null || !fingerprint.matches("[0-9a-f]{64}")
                    || originalDe90 == null || !originalDe90.matches("[0-9]{42}")
                    || sourceReference == null
                    || !sourceReference.matches("[A-Z0-9_-]{8,64}")
                    || signature == null || signature.length != 32)
                throw new IllegalArgumentException("Invalid synthetic reversal observation");
            signature = signature.clone();
        }
        @Override public byte[] signature() { return signature.clone(); }
    }

    /** Trusted verifier: the key must come from the local fixture's secret store. */
    public static final class Verifier {
        private final byte[] key;
        public Verifier(byte[] configuredSecret) {
            if (configuredSecret == null || configuredSecret.length < 32)
                throw new IllegalArgumentException("Synthetic evidence key must be at least 32 bytes");
            key = configuredSecret.clone();
        }

        public Verified verify(Observation observation) {
            Objects.requireNonNull(observation);
            byte[] expected = signBytes(key, observation);
            if (!MessageDigest.isEqual(expected, observation.signature()))
                throw new InvalidEvidenceException();
            return new Verified(observation, HexFormat.of().formatHex(expected));
        }
    }

    /** Proof issued only after configured-key verification. */
    public static final class Verified {
        private final Observation observation;
        private final String digest;
        private Verified(Observation observation, String digest) {
            this.observation = observation;
            this.digest = digest;
        }
        public Observation observation() { return observation; }
        public String digest() { return digest; }
    }

    public static final class InvalidEvidenceException extends RuntimeException {
        public InvalidEvidenceException() {
            super("Unauthenticated synthetic reversal observation");
        }
    }

    /**
     * Test-fixture signer only. A real integration must instead fetch an
     * independently authenticated issuer/inquiry outcome.
     */
    public static Observation signFixture(UUID paymentId, UUID attemptToken,
            String fingerprint, String originalDe90, String sourceReference,
            Outcome outcome, Instant observedAt, byte[] fixtureKey) {
        var unsigned = new Observation(paymentId, attemptToken, fingerprint, originalDe90,
                sourceReference, outcome, observedAt, new byte[32]);
        return new Observation(paymentId, attemptToken, fingerprint, originalDe90,
                sourceReference, outcome, observedAt, signBytes(fixtureKey,unsigned));
    }

    private static byte[] signBytes(byte[] secret, Observation observation) {
        if (secret == null || secret.length < 32)
            throw new IllegalArgumentException("Missing synthetic evidence signing key");
        byte[][] parts = {
                DOMAIN,
                observation.paymentId().toString().getBytes(StandardCharsets.US_ASCII),
                observation.attemptToken().toString().getBytes(StandardCharsets.US_ASCII),
                observation.fingerprint().getBytes(StandardCharsets.US_ASCII),
                observation.originalDe90().getBytes(StandardCharsets.US_ASCII),
                observation.sourceReference().getBytes(StandardCharsets.US_ASCII),
                observation.outcome().name().getBytes(StandardCharsets.US_ASCII),
                observation.observedAt().toString().getBytes(StandardCharsets.US_ASCII)
        };
        int size = Arrays.stream(parts).mapToInt(p -> p.length + 4).sum();
        var bytes = ByteBuffer.allocate(size);
        for (var part : parts) bytes.putInt(part.length).put(part);
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(bytes.array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Synthetic observation MAC unavailable",ex);
        }
    }
}
