package com.fraudengine.transaction.iso8583;

import java.util.Objects;

/**
 * Internal decision boundary for a synthetic ATM financial request.
 * This is NOT a 0200-to-0100 ISO message translation or a financial posting.
 * A later integration adapter may invoke Spec 06's durable authorization capability.
 */
public final class AtmFinancialAuthorizationBoundary {
    private AtmFinancialAuthorizationBoundary() {}

    public record AuthorizationIntent(String processingCode, String amountMinorUnits,
                                      String stan, String rrn, String terminalId, String currencyCode) {
        public AuthorizationIntent {
            Objects.requireNonNull(processingCode);
            Objects.requireNonNull(amountMinorUnits);
            Objects.requireNonNull(stan);
            Objects.requireNonNull(rrn);
            Objects.requireNonNull(terminalId);
            Objects.requireNonNull(currencyCode);
        }
    }

    /** Does not supply or infer account/customer context from wire data. */
    public static AuthorizationIntent extract(AtmProfileCodec.Message financialRequest) {
        Objects.requireNonNull(financialRequest, "financialRequest");
        if (!"0200".equals(financialRequest.mti())) {
            throw new IllegalArgumentException("Expected ATM financial request MTI 0200");
        }
        var fields = financialRequest.fields();
        if (!"010000".equals(fields.get(3)) || !"710".equals(fields.get(49))) {
            throw new IllegalArgumentException("Unsupported synthetic ATM financial profile");
        }
        return new AuthorizationIntent(fields.get(3), fields.get(4), fields.get(11),
                fields.get(37), fields.get(41), fields.get(49));
    }
}
