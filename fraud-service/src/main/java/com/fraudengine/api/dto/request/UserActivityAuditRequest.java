package com.fraudengine.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UserActivityAuditRequest(
        @NotNull
        @Pattern(regexp = "USER_SIGNED_IN|USER_SIGNED_OUT")
        String actionType
) {
}
