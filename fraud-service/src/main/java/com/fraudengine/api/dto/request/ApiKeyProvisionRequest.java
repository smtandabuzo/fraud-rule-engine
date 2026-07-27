package com.fraudengine.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record ApiKeyProvisionRequest(
        @NotBlank @Size(max = 100) String clientName,
        @NotBlank @Pattern(regexp = "ADMIN|RISK_MANAGER|FRAUD_ANALYST|AUDITOR|SYSTEM",
                message = "role must be one of ADMIN, RISK_MANAGER, FRAUD_ANALYST, AUDITOR, SYSTEM")
        String role,
        Set<@Size(max = 64) String> allowedCustomerIds) {}
