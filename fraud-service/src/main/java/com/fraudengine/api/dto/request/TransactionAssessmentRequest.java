package com.fraudengine.api.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionAssessmentRequest(
        @NotBlank String transactionId,
        @NotBlank String externalRef,
        @NotBlank String customerId,
        @NotBlank String accountId,
        @NotBlank String merchantId,
        @NotBlank @Size(min = 4, max = 4) String merchantCategory,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotBlank @Size(min = 2, max = 2) String countryCode,
        String ipAddress,
        @NotNull Instant occurredAt
) {}
