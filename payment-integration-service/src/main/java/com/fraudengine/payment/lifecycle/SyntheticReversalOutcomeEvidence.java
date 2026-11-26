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

    /** Independently signed v2 receipt; never converted to a locally signed HMAC. */
    public record AuthorityReceipt(UUID operationId, UUID paymentId, String digest,
            String source, Instant observedAt, String signature, Outcome outcome) {}

    public static final class AuthorityVerifier {
        private final java.security.PublicKey key;
        public AuthorityVerifier(java.security.PublicKey key) { this.key=Objects.requireNonNull(key); }
        public Verified verify(JdbcPaymentReversalAttemptRepository.Attempt attempt,
                SyntheticPaymentCommand command, AuthorityReceipt receipt) {
            Objects.requireNonNull(attempt); Objects.requireNonNull(command);
            try {
                if (!attempt.paymentId().equals(command.paymentId())
                        || !attempt.fingerprint().equals(command.requestFingerprint())
                        || !attempt.token().equals(receipt.operationId())
                        || !attempt.paymentId().equals(receipt.paymentId())
                        || !commandDigest(attempt,command).equals(receipt.digest())
                        || receipt.outcome()==null || receipt.observedAt()==null
                        || !receipt.source().matches("[A-Za-z0-9_-]{8,64}"))
                    throw new InvalidEvidenceException();
                byte[] payload=canonical("spec09:compensation-receipt:v2",
                        receipt.operationId().toString(),receipt.paymentId().toString(),
                        receipt.digest(),receipt.source(),receipt.outcome().name(),receipt.observedAt().toString());
                byte[] signature=java.util.Base64.getDecoder().decode(receipt.signature());
                var verifier=java.security.Signature.getInstance("Ed25519");
                verifier.initVerify(key); verifier.update(payload);
                if(!verifier.verify(signature))throw new InvalidEvidenceException();
                // Existing evidence column stores a 64-hex digest. Domain-separate v2 proof.
                var hash=MessageDigest.getInstance("SHA-256");
                hash.update(canonical("spec09:verified-authority:v2"));
                hash.update(payload); hash.update(signature);
                var observation=new Observation(attempt.paymentId(),attempt.token(),attempt.fingerprint(),
                        attempt.originalDe90(),receipt.source().toUpperCase(java.util.Locale.ROOT),
                        receipt.outcome(),receipt.observedAt(),new byte[32]);
                return new Verified(observation,HexFormat.of().formatHex(hash.digest()),receipt);
            } catch (GeneralSecurityException | IllegalArgumentException | NullPointerException e) {
                throw new InvalidEvidenceException();
            }
        }
    }

    static String commandDigest(JdbcPaymentReversalAttemptRepository.Attempt a,SyntheticPaymentCommand c) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical(
                    "spec09:compensation-command:v2",a.token().toString(),a.paymentId().toString(),
                    a.fingerprint(),a.originalDe90(),Long.toString(c.amountMinorUnits()),c.currency())));
        } catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    static byte[] canonical(String... fields) {
        var bytes=new java.io.ByteArrayOutputStream();
        try(var out=new java.io.DataOutputStream(bytes)){
            for(var field:fields){byte[] b=field.getBytes(StandardCharsets.US_ASCII);out.writeInt(b.length);out.write(b);}
        } catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        return bytes.toByteArray();
    }

    /** Proof issued only after configured-key verification. */
    public static final class Verified {
        private final Observation observation;
        private final String digest;
        private final AuthorityReceipt authorityReceipt;
        private Verified(Observation observation, String digest) { this(observation,digest,null); }
        private Verified(Observation observation, String digest, AuthorityReceipt receipt) {
            this.observation = observation;
            this.digest = digest;
            this.authorityReceipt=receipt;
        }
        public AuthorityReceipt authorityReceipt(){return authorityReceipt;}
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
