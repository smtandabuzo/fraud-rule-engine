package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class AtmFinancialDecisionHandlerTest {
    private static AtmProfileCodec.Message request() {
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    private static AtmAuthorizationDecisionPort.TrustedSimulationContext trustedContext() {
        return new AtmAuthorizationDecisionPort.TrustedSimulationContext(
                "SYNTH-CUSTOMER", "SYNTH-ACCOUNT", "ZAR", "ZA", Instant.parse("2025-11-14T20:30:45Z"), 100000);
    }

    @Test void tc07007UsesTrustedResolverAndSingleAuthorizationDependency() {
        AtomicInteger calls = new AtomicInteger();
        AtmFinancialDecisionHandler handler = new AtmFinancialDecisionHandler(
                terminal -> {
                    assertEquals("ATM00001", terminal);
                    return trustedContext();
                },
                (intent, context) -> {
                    calls.incrementAndGet();
                    assertEquals("000000001000", intent.amountMinorUnits());
                    assertEquals("SYNTH-ACCOUNT", context.syntheticAccountId());
                    return new AtmAuthorizationDecisionPort.Decision(
                            AtmAuthorizationDecisionPort.DecisionStatus.DECLINED, "SYNTH-REF");
                });
        var result = handler.evaluate(request());
        assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.DECLINED, result.status());
        assertEquals(1, calls.get());
        assertEquals("0200", request().mti());
    }

    @Test void tc07007UnknownAuthorizationOutcomeCannotBeTreatedAsApproval() {
        AtmFinancialDecisionHandler handler = new AtmFinancialDecisionHandler(
                terminal -> trustedContext(),
                (intent, context) -> { throw new java.util.concurrent.CompletionException("sensitive simulated identifier", new java.io.IOException("timeout")); });
        var result = handler.evaluate(request());
        assertEquals(AtmAuthorizationDecisionPort.DecisionStatus.UNKNOWN, result.status());
        assertNull(result.authorizationReference());
    }

    @Test void tc07007ConflictingAuthorizationDoesNotBecomeUnknown() {
        AtmFinancialDecisionHandler handler = new AtmFinancialDecisionHandler(
                terminal -> trustedContext(),
                (intent, context) -> { throw new IllegalStateException("conflicting replay"); });
        var error = assertThrows(IllegalArgumentException.class, () -> handler.evaluate(request()));
        assertFalse(error.getMessage().contains("conflicting replay"));
    }

    @Test void tc07007MissingTrustedContextRejectsBeforeAuthorization() {
        AtomicInteger calls = new AtomicInteger();
        AtmFinancialDecisionHandler handler = new AtmFinancialDecisionHandler(
                terminal -> null,
                (intent, context) -> {
                    calls.incrementAndGet();
                    return new AtmAuthorizationDecisionPort.Decision(
                            AtmAuthorizationDecisionPort.DecisionStatus.APPROVED, null);
                });
        assertThrows(IllegalArgumentException.class, () -> handler.evaluate(request()));
        assertEquals(0, calls.get());
    }
}
