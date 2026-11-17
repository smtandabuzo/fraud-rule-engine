package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmProfileCodec;
import com.fraudengine.transaction.iso8583.AtmProfileFraming;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Local-only 0200/0210 integration adapter for a synthetic ATM demonstration.
 * This is deliberately NOT an internet-facing payment switch or a deployable
 * server entrypoint. The caller owns the loopback ServerSocket and lifecycle.
 *
 * Trusted context and original routing come from server-side fixtures only;
 * no account, country or institution can be inferred from the incoming frame.
 * A replay returns the recorded issuer result, never reissues fraud/issuer work.
 */
public final class SyntheticAtmPaymentLoopbackListener {
    public record TrustedTerminal(
            SyntheticAtmFraudGate.TrustedAtmContext fraudContext,
            SyntheticIso8583CorrelationVerifier.RoutingContext originalRoute) {
        public TrustedTerminal {
            Objects.requireNonNull(fraudContext);
            Objects.requireNonNull(originalRoute);
        }
    }

    @FunctionalInterface
    public interface TrustedTerminalResolver {
        TrustedTerminal resolve(String terminalId);
    }

    private final SyntheticPaymentAuthorizationOrchestrator authorization;
    private final JdbcOriginalPaymentRoutingRepository routes;
    private final TrustedTerminalResolver terminals;
    private final int readTimeoutMillis;

    public SyntheticAtmPaymentLoopbackListener(
            SyntheticPaymentAuthorizationOrchestrator authorization,
            JdbcOriginalPaymentRoutingRepository routes,
            TrustedTerminalResolver terminals,
            Duration readTimeout) {
        this.authorization = Objects.requireNonNull(authorization);
        this.routes = Objects.requireNonNull(routes);
        this.terminals = Objects.requireNonNull(terminals);
        if (readTimeout == null || readTimeout.isNegative() || readTimeout.isZero()
                || readTimeout.toMillis() < 1 || readTimeout.toMillis() > 30_000)
            throw new IllegalArgumentException("Invalid bounded socket read timeout");
        this.readTimeoutMillis = (int) readTimeout.toMillis();
    }

    /**
     * Handle exactly one client; useful for deterministic loopback integration tests.
     * An operational server must separately enforce authentication, admission
     * control, bounded concurrency and shutdown. No sensitive payload is logged.
     */
    public void handleNext(ServerSocket listener) throws IOException {
        Objects.requireNonNull(listener);
        if (!listener.isBound() || listener.getInetAddress() == null
                || !listener.getInetAddress().isLoopbackAddress())
            throw new IllegalArgumentException("Synthetic payment listener must bind loopback");
        try (Socket peer = listener.accept()) {
            peer.setSoTimeout(readTimeoutMillis);
            var request = AtmProfileFraming.read(peer.getInputStream());
            if (request == null) return;
            if (!"0200".equals(request.mti()) && !"0420".equals(request.mti())) return;
            // Until an atomic reversal-attempt ledger exists, all 0420 advice is
            // acknowledged only as unresolved. Never invent a compensation success.
            String responseCode = "0420".equals(request.mti())
                    ? inspectReversalSafely(request) : authorizeSafely(request);
            Map<Integer, String> responseFields = new HashMap<>(request.fields());
            responseFields.remove(12);
            responseFields.remove(13);
            responseFields.put(39, responseCode);
            AtmProfileFraming.write(peer.getOutputStream(),
                    new AtmProfileCodec.Message("0420".equals(request.mti()) ? "0430" : "0210", responseFields));
        }
    }

    /**
     * TC-09-013 protocol ingress foundation, inspection-only.
     * A 0430/91 is a fail-closed unresolved response, never confirmation of a
     * completed compensation. The original routing snapshot must already exist.
     * DE90 original MTI/identity is verified against persisted command data;
     * independently authenticated institution ID verification and an atomic
     * reversal-attempt ledger are required before any successful acknowledgement.
     */
    private String inspectReversalSafely(AtmProfileCodec.Message request) {
        try {
            var fields = request.fields();
            if (fields.containsKey(39)) return "91";
            var trusted = terminals.resolve(fields.get(41));
            if (trusted == null) return "91";
            var de90 = fields.get(90);
            if (de90 == null || !de90.startsWith("0200")
                    || !de90.substring(4, 10).equals(fields.get(11))
                    || !de90.substring(10, 20).equals(fields.get(7)))
                return "91";
            var command = new SyntheticPaymentCommand(fields.get(41), fields.get(37),
                    Integer.parseInt(fields.get(11)), fields.get(7),
                    Long.parseLong(fields.get(4)), fields.get(49), fields.get(3));
            var storedRoute = routes.find(command.paymentId());
            if (storedRoute.isEmpty() || !storedRoute.orElseThrow().equals(trusted.originalRoute()))
                return "91";
            // No new payment is ever created by reversal advice. Even when the
            // original exists, do not imply it is reversed without a durable effect.
            // Correlation alone cannot authenticate the acquiring/forwarding IDs.
            return "91";
        } catch (SQLException | RuntimeException invalidOrUnavailable) {
            return "91";
        }
    }

    private String authorizeSafely(AtmProfileCodec.Message request) {
        try {
            var fields = request.fields();
            // Never accept a financial approval from a user-supplied response code.
            if (fields.containsKey(39) || fields.containsKey(90)) return "91";
            TrustedTerminal trusted = terminals.resolve(fields.get(41));
            if (trusted == null) return "91";
            var command = new SyntheticPaymentCommand(
                    fields.get(41), fields.get(37), Integer.parseInt(fields.get(11)),
                    fields.get(7), Long.parseLong(fields.get(4)), fields.get(49),
                    fields.get(3));
            var outcome = authorization.authorizeWithRoute(
                    command, trusted.fraudContext(), routes, trusted.originalRoute());
            // A fraud decline is not an issuer '51'; no issuer outcome is invented.
            if (outcome.payment().authorization() == SyntheticPaymentLifecycle.Authorization.DECLINED
                    && outcome.simulatedIssuerResponseCode() == null) return "05";
            if (outcome.payment().authorization() == SyntheticPaymentLifecycle.Authorization.APPROVED
                    && "00".equals(outcome.simulatedIssuerResponseCode())) return "00";
            if (outcome.payment().authorization() == SyntheticPaymentLifecycle.Authorization.DECLINED
                    && "51".equals(outcome.simulatedIssuerResponseCode())) return "51";
            return "91";
        } catch (SQLException | RuntimeException invalidOrUnavailable) {
            // No raw ISO data, exception text or synthetic customer identifiers in
            // response/log. Database/transport uncertainty is NOT approval.
            return "91";
        }
    }
}
