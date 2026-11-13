package com.fraudengine.authorization;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Synthetic request identity and canonical fingerprint for a future durable replay store.
 * Never use a replay key alone to accept a different request as a duplicate.
 */
public final class AuthorizationReplayIdentity {
    private AuthorizationReplayIdentity() {}

    public static String key(IsoAuthorizationRequest request) {
        return Objects.requireNonNull(request, "request").replayKey();
    }

    public static String fingerprint(IsoAuthorizationRequest request) {
        Objects.requireNonNull(request, "request");
        // Length-prefix fields to avoid ambiguous concatenations. No PAN/PIN or customer data.
        StringBuilder canonical = new StringBuilder();
        for (String value : new String[] {request.mti(), request.processingCode(),
                request.amountMinorUnits(), request.stan(), request.retrievalReferenceNumber(),
                request.terminalId(), request.currencyCode()}) {
            canonical.append(value.length()).append(':').append(value);
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static void requireSameRequest(IsoAuthorizationRequest original,
                                          IsoAuthorizationRequest replay) {
        if (!key(original).equals(key(replay))) {
            throw new IllegalArgumentException("Different synthetic authorization replay keys");
        }
        if (!MessageDigest.isEqual(fingerprint(original).getBytes(StandardCharsets.US_ASCII),
                fingerprint(replay).getBytes(StandardCharsets.US_ASCII))) {
            throw new IllegalStateException("Replay key collision: request content differs");
        }
    }
}
