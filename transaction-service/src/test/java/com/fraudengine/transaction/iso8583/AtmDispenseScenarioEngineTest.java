package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static com.fraudengine.transaction.iso8583.AtmDispenseScenarioEngine.*;

class AtmDispenseScenarioEngineTest {
    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                123456, 1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    private static HeadlessAtmTcpClient.Result response(HeadlessAtmTcpClient.Status status) {
        return new HeadlessAtmTcpClient.Result(status, status == HeadlessAtmTcpClient.Status.UNKNOWN ? null : "00");
    }

    private static TrustedFinancialReadiness readiness(boolean confirmed) {
        return new TrustedFinancialReadiness("ATM00001", "SYN000000001", 123456, 1000, confirmed);
    }

    @Test void tc08003DeclineAndUnknownBlockDispenseRegardlessOfFixtures() {
        for (var fixture : DispenseFixture.values()) {
            assertEquals(Outcome.BLOCKED_DECLINED, evaluate(scenario(),
                    response(HeadlessAtmTcpClient.Status.DECLINED), readiness(true), fixture));
            assertEquals(Outcome.BLOCKED_UNKNOWN, evaluate(scenario(),
                    response(HeadlessAtmTcpClient.Status.UNKNOWN), readiness(true), fixture));
        }
    }

    @Test void tc08004ApprovalWithoutTrustedFinancialReadinessMustNotDispense() {
        var approved = response(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED);
        assertEquals(Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION,
                evaluate(scenario(), approved, null, DispenseFixture.SUCCESS));
        assertEquals(Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION,
                evaluate(scenario(), approved, readiness(false), DispenseFixture.FAILURE));
        assertEquals(Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION,
                evaluate(scenario(), approved,
                        new TrustedFinancialReadiness("ATM00001", "SYN000000002", 123456, 1000, true),
                        DispenseFixture.SUCCESS));
        assertEquals(Outcome.BLOCKED_AWAITING_FINANCIAL_CONFIRMATION,
                evaluate(scenario(), approved,
                        new TrustedFinancialReadiness("ATM00001", "SYN000000001", 123456, 999, true),
                        DispenseFixture.SUCCESS));
    }

    @Test void tc08004DeterministicSuccessAndFailureRequireTrustedExactMatch() {
        var approved = response(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED);
        assertEquals(Outcome.SIMULATED_DISPENSE_SUCCESS,
                evaluate(scenario(), approved, readiness(true), DispenseFixture.SUCCESS));
        assertEquals(Outcome.SIMULATED_DISPENSE_FAILURE,
                evaluate(scenario(), approved, readiness(true), DispenseFixture.FAILURE));
        assertEquals(Outcome.SIMULATED_DISPENSE_FAILURE,
                evaluate(scenario(), approved, readiness(true), DispenseFixture.FAILURE));
    }

    @Test void tc08007RejectsMalformedReadinessFixtures() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustedFinancialReadiness("ATM", "SYN000000001", 123456, 1000, true));
        assertThrows(IllegalArgumentException.class, () ->
                new TrustedFinancialReadiness("ATM00001", "SYN000000001", 123456, 0, true));
        assertThrows(IllegalArgumentException.class, () ->
                new TrustedFinancialReadiness("ATM00001", "SYN000000001", -1, 1000, true));
    }
}
