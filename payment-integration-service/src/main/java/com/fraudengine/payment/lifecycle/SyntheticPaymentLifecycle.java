package com.fraudengine.payment.lifecycle;

import java.util.Objects;
import java.util.UUID;

/**
 * Pure, immutable synthetic-payment transition rules.
 *
 * No persistence, issuer/fraud call, financial posting or actual cash dispensing.
 * A future transactional repository must check version and uniqueness atomically.
 */
public record SyntheticPaymentLifecycle(
        UUID paymentId, String terminalId, String rrn, int stan,
        String originalTransmissionTimestamp, long amountMinorUnits,
        String currency, String processingCode, long version,
        Authorization authorization, Dispense dispense, Reversal reversal) {

    public enum Authorization { PENDING, APPROVED, DECLINED, UNKNOWN }
    public enum Dispense { NOT_STARTED, PENDING, SUCCEEDED, FAILED, UNKNOWN }
    public enum Reversal { NOT_REQUIRED, PENDING, CONFIRMED, FAILED, UNKNOWN }

    public SyntheticPaymentLifecycle {
        Objects.requireNonNull(paymentId, "paymentId");
        if (terminalId == null || !terminalId.matches("[A-Z0-9]{8}")
                || rrn == null || !rrn.matches("[A-Z0-9]{12}")
                || stan < 0 || stan > 999999
                || originalTransmissionTimestamp == null
                || !originalTransmissionTimestamp.matches("[0-9]{10}")
                || amountMinorUnits <= 0 || amountMinorUnits > 999999999999L
                || !"710".equals(currency)
                || !"010000".equals(processingCode)
                || version < 0)
            throw new IllegalArgumentException("Invalid synthetic payment identity/profile");
        Objects.requireNonNull(authorization);
        Objects.requireNonNull(dispense);
        Objects.requireNonNull(reversal);
        if (authorization != Authorization.APPROVED && dispense != Dispense.NOT_STARTED)
            throw new IllegalArgumentException("Dispense requires approved authorization");
        if (dispense != Dispense.FAILED && reversal != Reversal.NOT_REQUIRED)
            throw new IllegalArgumentException("Reversal requires recorded dispense failure");
    }

    public static SyntheticPaymentLifecycle pending(UUID paymentId, String terminalId, String rrn,
                                                    int stan, String de7, long amountMinorUnits) {
        return new SyntheticPaymentLifecycle(paymentId, terminalId, rrn, stan, de7,
                amountMinorUnits, "710", "010000", 0,
                Authorization.PENDING, Dispense.NOT_STARTED, Reversal.NOT_REQUIRED);
    }

    public SyntheticPaymentLifecycle resolveAuthorization(Authorization outcome) {
        Objects.requireNonNull(outcome, "outcome");
        if (authorization != Authorization.PENDING && authorization != Authorization.UNKNOWN)
            throw new IllegalStateException("Authorization already final");
        if (outcome == Authorization.PENDING)
            throw new IllegalArgumentException("Pending is not a resolution");
        if (authorization == Authorization.UNKNOWN && outcome == Authorization.APPROVED)
            throw new IllegalStateException("Unknown authorization must be reconciled by trusted evidence");
        return changed(outcome, dispense, reversal);
    }

    public SyntheticPaymentLifecycle beginDispense() {
        if (authorization != Authorization.APPROVED || dispense != Dispense.NOT_STARTED)
            throw new IllegalStateException("Cannot start dispense without approved authorization");
        return changed(authorization, Dispense.PENDING, reversal);
    }

    public SyntheticPaymentLifecycle resolveDispense(Dispense outcome) {
        Objects.requireNonNull(outcome, "outcome");
        if (authorization != Authorization.APPROVED || dispense != Dispense.PENDING)
            throw new IllegalStateException("Dispense is not pending");
        if (outcome != Dispense.SUCCEEDED && outcome != Dispense.FAILED && outcome != Dispense.UNKNOWN)
            throw new IllegalArgumentException("Invalid dispense resolution");
        return changed(authorization, outcome, reversal);
    }

    public SyntheticPaymentLifecycle beginReversal() {
        if (dispense != Dispense.FAILED || reversal != Reversal.NOT_REQUIRED)
            throw new IllegalStateException("Reversal requires failed dispense and no prior reversal");
        return changed(authorization, dispense, Reversal.PENDING);
    }

    public SyntheticPaymentLifecycle resolveReversal(Reversal outcome) {
        Objects.requireNonNull(outcome, "outcome");
        if (dispense != Dispense.FAILED || reversal != Reversal.PENDING)
            throw new IllegalStateException("Reversal is not pending");
        if (outcome != Reversal.CONFIRMED && outcome != Reversal.FAILED && outcome != Reversal.UNKNOWN)
            throw new IllegalArgumentException("Invalid reversal resolution");
        return changed(authorization, dispense, outcome);
    }

    private SyntheticPaymentLifecycle changed(Authorization authorization, Dispense dispense,
                                              Reversal reversal) {
        return new SyntheticPaymentLifecycle(paymentId, terminalId, rrn, stan,
                originalTransmissionTimestamp, amountMinorUnits, currency, processingCode,
                Math.addExact(version, 1), authorization, dispense, reversal);
    }
}
