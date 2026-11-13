package com.fraudengine.authorization;

import java.util.Objects;

/**
 * Synthetic ISO 8583 field subset. This is a domain representation, not an ISO 8583 wire codec.
 * Monetary amount (DE4) is expressed as twelve decimal digits in minor units.
 */
public record IsoAuthorizationRequest(
        String mti, String processingCode, String amountMinorUnits,
        String stan, String retrievalReferenceNumber, String terminalId, String currencyCode) {

    public IsoAuthorizationRequest {
        requirePattern("MTI", mti, "0100");
        requirePattern("DE3 processing code", processingCode, "[0-9]{6}");
        requirePattern("DE4 amount", amountMinorUnits, "[0-9]{12}");
        if (Long.parseLong(amountMinorUnits) <= 0) {
            throw new IllegalArgumentException("DE4 amount must be positive");
        }
        requirePattern("DE11 STAN", stan, "[0-9]{6}");
        requirePattern("DE37 RRN", retrievalReferenceNumber, "[A-Za-z0-9]{12}");
        requirePattern("DE41 terminal ID", terminalId, "[A-Za-z0-9]{8}");
        requirePattern("DE49 currency code", currencyCode, "[0-9]{3}");
    }

    private static void requirePattern(String field, String value, String pattern) {
        if (value == null || !value.matches(pattern)) {
            throw new IllegalArgumentException(field + " has invalid format");
        }
    }

    public long amountInMinorUnits() {
        return Long.parseLong(amountMinorUnits);
    }

    /** Scoped synthetic replay key, not a certified issuer transaction identity. */
    public String replayKey() {
        return terminalId + ":" + stan + ":" + retrievalReferenceNumber;
    }
}
