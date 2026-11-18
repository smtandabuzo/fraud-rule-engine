package com.fraudengine.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Authenticates BFF-supplied SSO identity independently of the API key.
 * A valid API key alone must never authorize a caller to invent maker/checker IDs.
 * Only the trusted server-side BFF holds ACTOR_ASSERTION_SECRET; never ship it to browsers.
 *
 * v1 canonical form: version, timestamp, authenticated API client name,
 * method, path, OIDC subject, OIDC role list; each field separated by LF.
 * Transport must be private/TLS. This is short-lived authentication, not a
 * full distributed anti-replay store or a substitute for OIDC session validation.
 */
@Component
public final class TrustedActorAssertionVerifier {
    private static final String VERSION = "v1";
    private static final long MAX_AGE_SECONDS = 30L;
    private final byte[] secret;

    public TrustedActorAssertionVerifier(@Value("${ACTOR_ASSERTION_SECRET:}") String configuredSecret) {
        this.secret = configuredSecret == null ? new byte[0] : configuredSecret.getBytes(StandardCharsets.UTF_8);
    }

    public void verify(HttpServletRequest request, ValidatedApiKey apiKey,
                       String actorId, String actorRoles) {
        if (request == null) return;
        String timestamp = request.getHeader("X-Actor-Timestamp");
        String signature = request.getHeader("X-Actor-Signature");
        boolean supplied = actorId != null || actorRoles != null
                || timestamp != null || signature != null;
        if (!supplied) return; // Direct API keys retain only their own client identity.
        if (secret.length < 32 || actorId == null || actorRoles == null
                || timestamp == null || signature == null
                || !actorId.matches("[A-Za-z0-9._:@-]{1,128}")
                || !actorRoles.matches("(?:(?:SSO_Admin|SSO_RiskManager|SSO_Auditor|SSO_Editor|User)(?:,(?:SSO_Admin|SSO_RiskManager|SSO_Auditor|SSO_Editor|User))*)?")
                || !timestamp.matches("[0-9]{10,11}")
                || !signature.matches("[0-9a-f]{64}")) {
            deny();
        }
        try {
            long epochSeconds = Long.parseLong(timestamp);
            if (Math.abs(Instant.now().getEpochSecond() - epochSeconds) > MAX_AGE_SECONDS) deny();
            String message = VERSION + "\n" + timestamp + "\n" + apiKey.clientName()
                    + "\n" + request.getMethod() + "\n" + request.getRequestURI()
                    + "\n" + actorId + "\n" + actorRoles;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] expected = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            byte[] suppliedMac = HexFormat.of().parseHex(signature);
            if (!MessageDigest.isEqual(expected, suppliedMac)) deny();
        } catch (AccessDeniedException ex) {
            throw ex;
        } catch (Exception invalid) {
            deny();
        }
    }

    private static void deny() {
        throw new AccessDeniedException("Untrusted actor assertion");
    }
}
