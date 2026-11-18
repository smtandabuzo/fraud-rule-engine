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

    private static final String SHARED_SECRET = "test-only-actor-assertion-key-at-least-32-bytes";
    private final CurrentActorContext context =
            new CurrentActorContext(new TrustedActorAssertionVerifier(SHARED_SECRET));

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
        request.setMethod("POST");
        request.setRequestURI("/api/v1/rules/AMOUNT_THRESHOLD/proposals");
        String ts = Long.toString(java.time.Instant.now().getEpochSecond());
        request.addHeader("X-Actor-Timestamp", ts);
        request.addHeader("X-Actor-Signature", sign(
                ts, "bff-risk-key", "POST", request.getRequestURI(),
                "sso-user-1", "SSO_Editor,SSO_RiskManager"));
        request.addHeader("X-Correlation-ID", "corr-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        CurrentActorContext.Actor actor = context.currentActor();

        assertThat(actor.id()).isEqualTo("sso-user-1");
        assertThat(actor.roles()).containsExactly("SSO_Editor", "SSO_RiskManager");
        assertThat(actor.correlationId()).isEqualTo("corr-1");
    }

    @Test
    void rejectsUnsignedSpoofedActorIdentity() {
        authenticate("risk-client", "RISK_MANAGER");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/proposals/p1/approve");
        request.addHeader("X-Actor-ID", "some-other-approver");
        request.addHeader("X-Actor-Roles", "SSO_RiskManager");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThatThrownBy(context::currentActor).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsStaleAndCrossRouteSignedAssertions() {
        authenticate("risk-client", "RISK_MANAGER");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/proposals/p1/approve");
        String stale = Long.toString(java.time.Instant.now().minusSeconds(100).getEpochSecond());
        request.addHeader("X-Actor-ID", "user-two");
        request.addHeader("X-Actor-Roles", "SSO_RiskManager");
        request.addHeader("X-Actor-Timestamp", stale);
        request.addHeader("X-Actor-Signature", sign(
                stale, "risk-client", "POST", request.getRequestURI(), "user-two", "SSO_RiskManager"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThatThrownBy(context::currentActor).isInstanceOf(AccessDeniedException.class);

        String fresh = Long.toString(java.time.Instant.now().getEpochSecond());
        MockHttpServletRequest crossRoute = new MockHttpServletRequest("POST", "/api/v1/proposals/p2/approve");
        crossRoute.addHeader("X-Actor-ID", "user-two");
        crossRoute.addHeader("X-Actor-Roles", "SSO_RiskManager");
        crossRoute.addHeader("X-Actor-Timestamp", fresh);
        crossRoute.addHeader("X-Actor-Signature", sign(
                fresh, "risk-client", "POST", "/api/v1/proposals/p1/approve", "user-two", "SSO_RiskManager"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(crossRoute));
        assertThatThrownBy(context::currentActor).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void signedEditorCannotUseRiskClientToProposeOrApprove() {
        authenticate("risk-client", "RISK_MANAGER");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/rules/AMOUNT_THRESHOLD/proposals");
        String ts = Long.toString(java.time.Instant.now().getEpochSecond());
        request.addHeader("X-Actor-ID", "editor-sub");
        request.addHeader("X-Actor-Roles", "SSO_Editor");
        request.addHeader("X-Actor-Timestamp", ts);
        request.addHeader("X-Actor-Signature", sign(
                ts, "risk-client", "POST", request.getRequestURI(), "editor-sub", "SSO_Editor"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThatThrownBy(() -> context.requireAnyRole("RISK_MANAGER", "ADMIN"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void signedRiskManagerCanUseAuthorizedBackendRole() {
        authenticate("risk-client", "RISK_MANAGER");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/rules/AMOUNT_THRESHOLD/proposals");
        String ts = Long.toString(java.time.Instant.now().getEpochSecond());
        request.addHeader("X-Actor-ID", "risk-sub");
        request.addHeader("X-Actor-Roles", "SSO_RiskManager");
        request.addHeader("X-Actor-Timestamp", ts);
        request.addHeader("X-Actor-Signature", sign(
                ts, "risk-client", "POST", request.getRequestURI(), "risk-sub", "SSO_RiskManager"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        context.requireAnyRole("RISK_MANAGER", "ADMIN");
        assertThat(context.currentActor().id()).isEqualTo("risk-sub");
    }

    @Test
    void rejectsActorHeadersWhenSigningSecretNotConfigured() {
        authenticate("risk-client", "RISK_MANAGER");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/proposals/p1/approve");
        request.addHeader("X-Actor-ID", "user-two");
        request.addHeader("X-Actor-Roles", "SSO_RiskManager");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        CurrentActorContext noSecret = new CurrentActorContext(new TrustedActorAssertionVerifier(""));
        assertThatThrownBy(noSecret::currentActor).isInstanceOf(AccessDeniedException.class);
    }

    private static String sign(String timestamp, String client, String method, String path,
                               String subject, String roles) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    SHARED_SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            String canonical = String.join("\n", "v1", timestamp, client, method, path, subject, roles);
            return java.util.HexFormat.of().formatHex(mac.doFinal(
                    canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new AssertionError(ex);
        }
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
