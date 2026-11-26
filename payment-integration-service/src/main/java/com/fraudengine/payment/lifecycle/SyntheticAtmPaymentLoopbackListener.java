package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmProfileCodec;
import com.fraudengine.transaction.iso8583.AtmProfileFraming;
import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;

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
    private final JdbcPaymentReversalAttemptRepository reversalAttempts;
    private final java.util.function.Function<String, SyntheticInstitutionIds> reversalInstitutions;
    private final int readTimeoutMillis;
    private final SyntheticAuthorityReconciliation authority;
    private final Runnable beforeReversalResponseWrite;
    private final PaymentIsoMetrics metrics;

    public SyntheticAtmPaymentLoopbackListener(
            SyntheticPaymentAuthorizationOrchestrator authorization,
            JdbcOriginalPaymentRoutingRepository routes,
            TrustedTerminalResolver terminals,
            Duration readTimeout) {
        this(authorization, routes, terminals, readTimeout, null, null);
    }

    /**
     * Reversal-enabled local fixture constructor. Identifiers come from
     * independently trusted server-side terminal configuration, not ISO fields.
     * Supplying neither dependency preserves inspection-only legacy behavior.
     */
    public SyntheticAtmPaymentLoopbackListener(
            SyntheticPaymentAuthorizationOrchestrator authorization,
            JdbcOriginalPaymentRoutingRepository routes,
            TrustedTerminalResolver terminals,
            Duration readTimeout,
            JdbcPaymentReversalAttemptRepository reversalAttempts,
            java.util.function.Function<String, SyntheticInstitutionIds> reversalInstitutions) {
        this(authorization,routes,terminals,readTimeout,reversalAttempts,reversalInstitutions,null);
    }

    public SyntheticAtmPaymentLoopbackListener(
            SyntheticPaymentAuthorizationOrchestrator authorization,
            JdbcOriginalPaymentRoutingRepository routes,
            TrustedTerminalResolver terminals, Duration readTimeout,
            JdbcPaymentReversalAttemptRepository reversalAttempts,
            java.util.function.Function<String,SyntheticInstitutionIds> reversalInstitutions,
            SyntheticAuthorityReconciliation authority) {
        this(authorization,routes,terminals,readTimeout,reversalAttempts,reversalInstitutions,authority,()->{});
    }

    /** Package-private deterministic crash checkpoint for isolated Spec 09 tests only. */
    SyntheticAtmPaymentLoopbackListener(
            SyntheticPaymentAuthorizationOrchestrator authorization,
            JdbcOriginalPaymentRoutingRepository routes,
            TrustedTerminalResolver terminals, Duration readTimeout,
            JdbcPaymentReversalAttemptRepository reversalAttempts,
            java.util.function.Function<String,SyntheticInstitutionIds> reversalInstitutions,
            SyntheticAuthorityReconciliation authority, Runnable beforeReversalResponseWrite) {
        this(authorization,routes,terminals,readTimeout,reversalAttempts,reversalInstitutions,
                authority,beforeReversalResponseWrite,PaymentIsoMetrics.disabled());
    }

    SyntheticAtmPaymentLoopbackListener(
            SyntheticPaymentAuthorizationOrchestrator authorization,
            JdbcOriginalPaymentRoutingRepository routes,
            TrustedTerminalResolver terminals, Duration readTimeout,
            JdbcPaymentReversalAttemptRepository reversalAttempts,
            java.util.function.Function<String,SyntheticInstitutionIds> reversalInstitutions,
            SyntheticAuthorityReconciliation authority, Runnable beforeReversalResponseWrite,
            PaymentIsoMetrics metrics) {
        this.metrics=Objects.requireNonNull(metrics);
        this.beforeReversalResponseWrite=Objects.requireNonNull(beforeReversalResponseWrite);
        this.authority=authority;
        if(authority!=null && reversalAttempts==null)
            throw new IllegalArgumentException("Authority requires reversal configuration");
        this.authorization = Objects.requireNonNull(authorization);
        this.routes = Objects.requireNonNull(routes);
        this.terminals = Objects.requireNonNull(terminals);
        if ((reversalAttempts == null) != (reversalInstitutions == null))
            throw new IllegalArgumentException("Incomplete synthetic reversal configuration");
        this.reversalAttempts = reversalAttempts;
        this.reversalInstitutions = reversalInstitutions;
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
            AtmProfileCodec.Message request;
            try {
                request = AtmProfileFraming.read(peer.getInputStream());
            } catch (java.net.SocketTimeoutException timeout) {
                metrics.failure(PaymentIsoMetrics.Stage.READ, PaymentIsoMetrics.Failure.TIMEOUT);
                throw timeout;
            } catch (IOException failure) {
                metrics.failure(PaymentIsoMetrics.Stage.READ, PaymentIsoMetrics.Failure.IO);
                throw failure;
            }
            if (request == null) return;
            if (!"0200".equals(request.mti()) && !"0420".equals(request.mti())) {
                metrics.failure(PaymentIsoMetrics.Stage.VALIDATE, PaymentIsoMetrics.Failure.INVALID_REQUEST);
                return;
            }
            var message = "0420".equals(request.mti())
                    ? PaymentIsoMetrics.Message.REVERSAL : PaymentIsoMetrics.Message.AUTHORIZATION;
            long started = System.nanoTime();
            metrics.request(message);
            try {
            // Default remains unresolved; explicit authority wiring requires durable verified evidence.
            String responseCode = "0420".equals(request.mti())
                    ? inspectReversalSafely(request) : authorizeSafely(request);
            if ("91".equals(responseCode))
                metrics.failure(message == PaymentIsoMetrics.Message.REVERSAL
                        ? PaymentIsoMetrics.Stage.REVERSAL : PaymentIsoMetrics.Stage.AUTHORIZATION,
                        PaymentIsoMetrics.Failure.UNRESOLVED);
            Map<Integer, String> responseFields = new HashMap<>(request.fields());
            responseFields.remove(12);
            responseFields.remove(13);
            responseFields.put(39, responseCode);
            // A no-op in all normal constructors. Test-only child JVM can block
            // here after the durable reversal transition, before writing 0430.
            if ("0420".equals(request.mti())) beforeReversalResponseWrite.run();
            try {
                AtmProfileFraming.write(peer.getOutputStream(),
                        new AtmProfileCodec.Message("0420".equals(request.mti()) ? "0430" : "0210", responseFields));
                metrics.response(message, responseCode);
            } catch (IOException failure) {
                metrics.failure(PaymentIsoMetrics.Stage.WRITE, PaymentIsoMetrics.Failure.IO);
                throw failure;
            }
            } finally {
                metrics.duration(message, System.nanoTime() - started);
            }
        }
    }

    /**
     * TC-09-013 protocol ingress and durable intent registration (opt-in).
     * A 0430/91 is a fail-closed unresolved response, never confirmation of a
     * completed compensation. The original routing snapshot must already exist.
     * DE90 original MTI/identity is verified against persisted command data;
     * source authentication and authoritative compensation evidence are required
     * before any successful acknowledgement.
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
            if (reversalAttempts == null || reversalInstitutions == null) return "91";
            var institutions = reversalInstitutions.apply(command.terminalId());
            if (institutions == null) return "91";
            // Atomic insert-or-read; requires previously persisted FAILED/PENDING.
            // No new payment, compensation, or confirmation is produced.
            if(authority!=null) {
                return "CONFIRMED".equals(authority.submitOrInquire(command,de90,institutions).status()) ? "00" : "91";
            }
            reversalAttempts.register(command, de90, institutions);
            return "91";
        } catch (SQLException failure) {
            metrics.failure(PaymentIsoMetrics.Stage.REVERSAL, PaymentIsoMetrics.Failure.DATABASE);
            return "91";
        } catch (RuntimeException failure) {
            metrics.failure(PaymentIsoMetrics.Stage.REVERSAL, PaymentIsoMetrics.Failure.UNCLASSIFIED);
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
        } catch (SQLException failure) {
            metrics.failure(PaymentIsoMetrics.Stage.AUTHORIZATION, PaymentIsoMetrics.Failure.DATABASE);
            return "91";
        } catch (RuntimeException failure) {
            metrics.failure(PaymentIsoMetrics.Stage.AUTHORIZATION, PaymentIsoMetrics.Failure.UNCLASSIFIED);
            return "91";
        }
    }
}
