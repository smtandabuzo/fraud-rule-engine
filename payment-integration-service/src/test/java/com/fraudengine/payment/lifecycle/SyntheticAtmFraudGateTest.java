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
    @Test void liveEvidenceIsMandatoryBeforeIssuerAndOnlyOneAssessmentCallIsMade() {
        var count = new AtomicInteger();
        SyntheticAtmFraudGate.Client legacy = (a, d) -> {
            count.incrementAndGet();
            return SyntheticAtmFraudGate.Verdict.APPROVED;
        };
        var missing = SyntheticAtmFraudGate.evaluateDetailed(
                trusted(), legacy, Duration.ofSeconds(1), true);
        assertEquals(SyntheticAtmFraudGate.Outcome.UNKNOWN, missing.outcome());
        assertNull(missing.evidence(), "Legacy verdict alone cannot constitute persisted evaluation evidence");
        assertEquals(1, count.get());

        SyntheticAtmFraudGate.Client detailed = new SyntheticAtmFraudGate.Client() {
            @Override public SyntheticAtmFraudGate.Verdict assess(
                    SyntheticAtmFraudGate.Assessment assessment, Duration deadline) {
                fail("Detailed live gate must not call the legacy verdict-only method");
                return SyntheticAtmFraudGate.Verdict.UNAVAILABLE;
            }
            @Override public SyntheticAtmFraudGate.Evidence assessWithEvidence(
                    SyntheticAtmFraudGate.Assessment assessment, Duration deadline) {
                count.incrementAndGet();
                return new SyntheticAtmFraudGate.Evidence(
                        java.util.UUID.randomUUID().toString(), java.time.Instant.now(),
                        "ATM-V1", SyntheticAtmFraudGate.Verdict.APPROVED, java.util.List.of(
                        new SyntheticAtmFraudGate.RuleOutcome("AMOUNT_THRESHOLD", false),
                        new SyntheticAtmFraudGate.RuleOutcome("TIME_OF_DAY", false),
                        new SyntheticAtmFraudGate.RuleOutcome("COUNTRY_BLOCKLIST", false)));
            }
        };
        var actual = SyntheticAtmFraudGate.evaluateDetailed(
                trusted(), detailed, Duration.ofSeconds(1), true);
        assertEquals(SyntheticAtmFraudGate.Outcome.CONTINUE_TO_SIMULATED_ISSUER, actual.outcome());
        assertNotNull(actual.evidence());
        assertEquals(3, actual.evidence().ruleResults().size());
        assertEquals(2, count.get(), "Exactly one external assessment per payment attempt");
    }

}
