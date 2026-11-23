package com.fraudengine.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Only a bounded allowlist of audited actions, never free-form UI text. */
public record UserActivityAuditRequest(
        @NotNull
        @Pattern(regexp = "USER_SIGNED_IN|USER_SIGNED_OUT|ATM_PAYMENT_DETAILS_VIEWED|RULE_ACTION_DENIED")
        String actionType,
        // Nullable only for the original two sign-in/out event types.
        @Pattern(regexp = "[0-9a-fA-F-]{36}|RULE_PROPOSAL_CREATE|RULE_PROPOSAL_APPROVE|RULE_PROPOSAL_REJECT")
        String targetResourceId
) {
}
