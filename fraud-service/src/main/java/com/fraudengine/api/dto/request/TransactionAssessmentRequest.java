package com.fraudengine.api.dto.request;

import com.fraudengine.api.validation.ValidIpAddress;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionAssessmentRequest(

        @NotBlank
        @Size(max = 64, message = "transactionId must not exceed 64 characters")
        String transactionId,

        @NotBlank
        @Size(max = 100, message = "externalRef must not exceed 100 characters")
        String externalRef,

        @NotBlank
        @Size(max = 64, message = "customerId must not exceed 64 characters")
        String customerId,

        @NotBlank
        @Size(max = 64, message = "accountId must not exceed 64 characters")
        String accountId,

        @NotBlank
        @Size(max = 64, message = "merchantId must not exceed 64 characters")
        String merchantId,

        @NotBlank
        @Pattern(regexp = "\\d{4}", message = "merchantCategory must be a 4-digit ISO 18245 MCC code")
        String merchantCategory,

        @NotNull
        @DecimalMin(value = "0.01", message = "amount must be greater than zero")
        @DecimalMax(value = "99999999.99", message = "amount cannot exceed 99,999,999.99")
        @Digits(integer = 8, fraction = 2, message = "amount must have at most 8 integer digits and 2 decimal places")
        BigDecimal amount,

        @NotBlank
        @Pattern(regexp = "[A-Z]{3}", message = "currency must be a 3-letter ISO 4217 code in uppercase")
        String currency,

        @NotBlank
        @Pattern(regexp = "[A-Z]{2}", message = "countryCode must be a 2-letter ISO 3166-1 alpha-2 code in uppercase")
        String countryCode,

        @ValidIpAddress
        String ipAddress,

        @NotNull
        @PastOrPresent(message = "occurredAt must not be in the future")
        Instant occurredAt

) {}
