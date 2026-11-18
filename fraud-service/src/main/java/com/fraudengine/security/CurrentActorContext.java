package com.fraudengine.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Component
public class CurrentActorContext {
    private final TrustedActorAssertionVerifier actorAssertionVerifier;

    public CurrentActorContext(TrustedActorAssertionVerifier actorAssertionVerifier) {
        this.actorAssertionVerifier = actorAssertionVerifier;
    }


    public Actor currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof ValidatedApiKey apiKey)) {
            throw new AccessDeniedException("A validated API key is required for system changes");
        }

        HttpServletRequest request = currentRequest();
        String actorId = header(request, "X-Actor-ID");
        String actorRoles = request == null ? null : request.getHeader("X-Actor-Roles");
        actorAssertionVerifier.verify(request, apiKey, actorId, actorRoles);
        List<String> roles = actorRoles == null
                ? List.of(apiKey.role())
                : Arrays.stream(actorRoles.split(","))
                .map(String::trim)
                .filter(role -> !role.isEmpty())
                .distinct()
                .toList();
        String correlationId = header(request, "X-Correlation-ID");

        return new Actor(
                actorId == null ? apiKey.clientName() : actorId,
                roles,
                correlationId == null ? UUID.randomUUID().toString() : correlationId);
    }

    public void requireAnyRole(String... roles) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        ValidatedApiKey apiKey = authentication != null && authentication.getPrincipal() instanceof ValidatedApiKey key
                ? key
                : null;
        if (authentication == null || !authentication.isAuthenticated()
                || apiKey == null
                || apiKey.allowedCustomerIds() != null
                || Arrays.stream(roles).noneMatch(role -> authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role)))) {
            throw new AccessDeniedException("Insufficient role for this system change");
        }
        // A shared API key can authorize a server-to-server client, but must
        // not elevate an SSO Editor just because the trusted BFF holds that key.
        // Any forwarded subject has already been signature-verified here.
        HttpServletRequest request = currentRequest();
        if (request != null && request.getHeader("X-Actor-ID") != null) {
            Actor actor = currentActor();
            if (!actor.roles().contains("SSO_Admin") && !actor.roles().contains("SSO_RiskManager")) {
                throw new AccessDeniedException("SSO actor lacks rule-management permission");
            }
        }
    }

    private HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servletAttributes
                ? servletAttributes.getRequest()
                : null;
    }

    private String header(HttpServletRequest request, String name) {
        if (request == null) return null;
        String value = request.getHeader(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Actor(String id, List<String> roles, String correlationId) {
        public Actor {
            roles = List.copyOf(roles);
        }
    }
}
