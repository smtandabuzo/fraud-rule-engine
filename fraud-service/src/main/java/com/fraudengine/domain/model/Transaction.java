package com.fraudengine.domain.model;

import com.fraudengine.common.event.TransactionReceived;

import java.math.BigDecimal;
import java.time.Instant;

public record Transaction(
        String transactionId,
        String externalRef,
        String customerId,
        String accountId,
        String merchantId,
        String merchantCategory,
        BigDecimal amount,
        String currency,
        String countryCode,
        String ipAddress,
        Instant occurredAt
) {
    public static Transaction from(TransactionReceived event) {
        return new Transaction(
                event.transactionId(), event.externalRef(), event.customerId(),
                event.accountId(), event.merchantId(), event.merchantCategory(),
                event.amount(), event.currency(), event.countryCode(),
                event.ipAddress(), event.occurredAt()
        );
    }
}
