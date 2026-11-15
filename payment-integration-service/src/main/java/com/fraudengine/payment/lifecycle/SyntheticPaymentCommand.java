package com.fraudengine.payment.lifecycle;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Validated synthetic ATM payment command; no PAN, PIN, bank/customer identity or credentials.
 * Identity is derived from the unique external transaction tuple. Amount/profile are included
 * in the request fingerprint so a conflicting replay cannot silently reuse a prior result.
 */
public record SyntheticPaymentCommand(String terminalId, String rrn, int stan, String de7,
                                      long amountMinorUnits, String currency, String processingCode) {
    private static final String ID_DOMAIN = "spec09:synthetic-payment:identity:v1";
    private static final String DIGEST_DOMAIN = "spec09:synthetic-payment:request:v1";

    public SyntheticPaymentCommand {
        // Reuse the domain's constructor validation: one canonical set of rules.
        SyntheticPaymentLifecycle.pending(new UUID(0, 0), terminalId, rrn, stan, de7, amountMinorUnits);
        if (!"710".equals(currency) || !"010000".equals(processingCode))
            throw new IllegalArgumentException("Unsupported synthetic currency/processing code");
    }

    public UUID paymentId() {
        return UUID.nameUUIDFromBytes(bytes(ID_DOMAIN, terminalId, rrn,
                Integer.toString(stan), de7));
    }

    public String requestFingerprint() {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes(DIGEST_DOMAIN, terminalId, rrn,
                    Integer.toString(stan), de7, Long.toString(amountMinorUnits),
                    currency, processingCode)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    public SyntheticPaymentLifecycle pendingLifecycle() {
        return SyntheticPaymentLifecycle.pending(paymentId(), terminalId, rrn, stan, de7, amountMinorUnits);
    }

    private static byte[] bytes(String... parts) {
        Objects.requireNonNull(parts);
        int size = 0;
        byte[][] encoded = new byte[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            encoded[i] = Objects.requireNonNull(parts[i]).getBytes(StandardCharsets.US_ASCII);
            size = Math.addExact(size, 4 + encoded[i].length);
        }
        var buffer = ByteBuffer.allocate(size);
        for (byte[] part : encoded) buffer.putInt(part.length).put(part);
        return buffer.array();
    }
}
