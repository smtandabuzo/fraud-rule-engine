package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SyntheticAtmFraudGateTest {
    private static SyntheticAtmFraudGate.Assessment trusted() {
        var command = new SyntheticPaymentCommand("ATM00001", "SYN000000001",
                123456, "1115131025", 10000, "710", "010000");
        var context = new SyntheticAtmFraudGate.TrustedAtmContext(
                "synthetic-account-1", "synthetic-customer-1", "ZA", "fixture-v1");
        return new SyntheticAtmFraudGate.Assessment(command, context);
    }

    @Test void tc09002ApprovedFraudOnlyPermitsSeparateIssuerDecision() {
        var assessment = trusted();
        var calls = new AtomicInteger();
        var outcome = SyntheticAtmFraudGate.evaluate(assessment, (request, timeout) -> {
            calls.incrementAndGet();
            assertSame(assessment, request);
            assertEquals(Duration.ofMillis(250), timeout);
            return SyntheticAtmFraudGate.Verdict.APPROVED;
        }, Duration.ofMillis(250));
        assertEquals(SyntheticAtmFraudGate.Outcome.CONTINUE_TO_SIMULATED_ISSUER, outcome);
        assertEquals(1, calls.get());
    }

    @Test void tc09002FlaggedAndBlockedBothDeclineWithoutIssuerApproval() {
        for (var verdict : new SyntheticAtmFraudGate.Verdict[]{
                SyntheticAtmFraudGate.Verdict.FLAGGED,
                SyntheticAtmFraudGate.Verdict.BLOCKED}) {
            assertEquals(SyntheticAtmFraudGate.Outcome.DECLINED_BY_FRAUD,
                    SyntheticAtmFraudGate.evaluate(trusted(), (a,d) -> verdict, Duration.ofSeconds(1)));
        }
    }

    @Test void tc09002UnavailableNullAndExceptionsRemainUnknown() {
        var assessment = trusted();
        assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN,
                SyntheticAtmFraudGate.evaluate(assessment, (a,d) ->
                        SyntheticAtmFraudGate.Verdict.UNAVAILABLE, Duration.ofSeconds(1)));
        assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN,
                SyntheticAtmFraudGate.evaluate(assessment, (a,d) -> null, Duration.ofSeconds(1)));
        assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN,
                SyntheticAtmFraudGate.evaluate(assessment, (a,d) -> {
                    throw new java.io.IOException("confidential identity must not escape");
                }, Duration.ofSeconds(1)));
    }

    @Test void tc09002MissingTrustedContextAndInvalidDeadlineFailClosed() {
        var calls = new AtomicInteger();
        SyntheticAtmFraudGate.Client client = (a,d) -> {
            calls.incrementAndGet();
            return SyntheticAtmFraudGate.Verdict.APPROVED;
        };
        assertThrows(IllegalArgumentException.class, () ->
                new SyntheticAtmFraudGate.TrustedAtmContext("account", "customer", "", "v1"));
        assertThrows(IllegalArgumentException.class, () ->
                new SyntheticAtmFraudGate.TrustedAtmContext("account", "customer", "ZA", ""));
        assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN,
                SyntheticAtmFraudGate.evaluate(null, client, Duration.ofSeconds(1)));
        assertEquals(0, calls.get());
        assertThrows(IllegalArgumentException.class, () ->
                SyntheticAtmFraudGate.evaluate(trusted(), client, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () ->
                SyntheticAtmFraudGate.evaluate(trusted(), client, Duration.ofSeconds(31)));
    }

    @Test void tc09002InterruptedAssessmentDoesNotTurnIntoApproval() {
        try {
            assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN,
                    SyntheticAtmFraudGate.evaluate(trusted(), (a,d) -> {
                        throw new InterruptedException("interrupted");
                    }, Duration.ofMillis(1)));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
