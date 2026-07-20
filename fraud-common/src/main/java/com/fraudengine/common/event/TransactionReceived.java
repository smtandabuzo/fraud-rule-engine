package com.fraudengine.common.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record TransactionReceived(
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
) {}
