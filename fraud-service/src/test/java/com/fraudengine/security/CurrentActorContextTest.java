package com.fraudengine.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurrentActorContextTest {

    private final CurrentActorContext context = new CurrentActorContext();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void resolvesBffActorRolesAndCorrelationIdFromRequest() {
        authenticate("bff-risk-key", "RISK_MANAGER");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Actor-ID", "sso-user-1");
        request.addHeader("X-Actor-Roles", "SSO_Editor,SSO_RiskManager");
        request.addHeader("X-Correlation-ID", "corr-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        CurrentActorContext.Actor actor = context.currentActor();

        assertThat(actor.id()).isEqualTo("sso-user-1");
        assertThat(actor.roles()).containsExactly("SSO_Editor", "SSO_RiskManager");
        assertThat(actor.correlationId()).isEqualTo("corr-1");
    }

    @Test
    void fallsBackToValidatedApiKeyAndGeneratedCorrelationId() {
        authenticate("api-client", "ADMIN");

        CurrentActorContext.Actor actor = context.currentActor();

        assertThat(actor.id()).isEqualTo("api-client");
        assertThat(actor.roles()).containsExactly("ADMIN");
        assertThat(actor.correlationId()).isNotBlank();
    }

    @Test
    void checksRoleAgainstValidatedApiKeyAuthorities() {
        authenticate("risk-key", "RISK_MANAGER");
        context.requireAnyRole("RISK_MANAGER", "ADMIN");

        assertThatThrownBy(() -> context.requireAnyRole("AUDITOR"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void deniesSystemWideActionsForCustomerScopedApiKeys() {
        ValidatedApiKey key = new ValidatedApiKey("scoped-admin", "ADMIN", java.util.Set.of("customer-1"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                key, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        assertThatThrownBy(() -> context.requireAnyRole("ADMIN"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void refusesToCreateAnActorWithoutValidatedApiKey() {
        assertThatThrownBy(context::currentActor).isInstanceOf(AccessDeniedException.class);
    }

    private void authenticate(String clientName, String role) {
        ValidatedApiKey key = new ValidatedApiKey(clientName, role, null);
        var authentication = new UsernamePasswordAuthenticationToken(
                key, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
