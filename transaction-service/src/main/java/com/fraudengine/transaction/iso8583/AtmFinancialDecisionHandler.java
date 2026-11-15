package com.fraudengine.transaction.iso8583;

import java.util.Objects;

/**
 * Orchestrates a synthetic authorization decision for a validated 0200 message.
 * Does NOT issue a 0210 financial-completion response or trigger dispensing.
 * Those effects require the Spec 09 lifecycle and Spec 08 ATM simulator.
 */
public final class AtmFinancialDecisionHandler {
    private final AtmAuthorizationDecisionPort.TrustedContextResolver contextResolver;
    private final AtmAuthorizationDecisionPort authorizationPort;

    public AtmFinancialDecisionHandler(
            AtmAuthorizationDecisionPort.TrustedContextResolver contextResolver,
            AtmAuthorizationDecisionPort authorizationPort) {
        this.contextResolver = Objects.requireNonNull(contextResolver);
        this.authorizationPort = Objects.requireNonNull(authorizationPort);
    }

    public AtmAuthorizationDecisionPort.Decision evaluate(AtmProfileCodec.Message financialRequest) {
        var intent = AtmFinancialAuthorizationBoundary.extract(financialRequest);
        var context = contextResolver.resolve(intent.terminalId());
        if (context == null) {
            throw new IllegalArgumentException("Trusted ATM context not found");
        }
        if (!"710".equals(intent.currencyCode()))
            throw new IllegalArgumentException("Unsupported synthetic currency");
        try {
            var decision = authorizationPort.authorize(intent, context);
            return decision == null
                    ? new AtmAuthorizationDecisionPort.Decision(
                            AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN, null)
                    : decision;
        } catch (IllegalArgumentException | IllegalStateException invalidOrConflictingRequest) {
            // A conflicting replay or invalid request must not masquerade as an uncertain outcome.
            throw new IllegalArgumentException("Synthetic authorization rejected invalid or conflicting input");
        } catch (RuntimeException exception) {
            // Never turn a timeout, unknown commit outcome, or transport failure into approval.
            // Do not echo exception details that could include synthetic identifiers.
            return new AtmAuthorizationDecisionPort.Decision(
                    AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN, null);
        }
    }
}
