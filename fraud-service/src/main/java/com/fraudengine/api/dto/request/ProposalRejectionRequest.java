package com.fraudengine.api.dto.request;

import jakarta.validation.constraints.Size;

public record ProposalRejectionRequest(@Size(max = 500) String reason) {
}
