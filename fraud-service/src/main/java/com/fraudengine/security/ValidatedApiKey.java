package com.fraudengine.security;

import java.util.Set;

/**
 * Carries the client identity, role, and optional customer scope out of the security layer.
 * allowedCustomerIds is null for unrestricted access (ADMIN, RISK_MANAGER); non-null for
 * clients that may only read evaluations for specific customer IDs.
 */
public record ValidatedApiKey(String clientName, String role, Set<String> allowedCustomerIds) {}
