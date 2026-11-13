package com.fraudengine.authorization;

import com.fraudengine.domain.model.FraudDecision;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SimulatedAuthorizationPolicyTest {
    private final IsoAuthorizationRequest request = new IsoAuthorizationRequest(
            "0100", "010000", "000000012500", "123456", "ABC123456789", "ATM00001", "710");

    @Test
    void approvesOnlyWhenFraudApprovedAndSimulatedFundsSufficient() {
        var result = SimulatedAuthorizationPolicy.decide(request, new FraudDecision.Approved(10, "low risk"), 12500);
        assertThat(result.responseCode()).isEqualTo("00");
        assertThat(result.stan()).isEqualTo(request.stan());
        assertThat(result.retrievalReferenceNumber()).isEqualTo(request.retrievalReferenceNumber());
    }

    @Test
    void declinesInsufficientFundsSeparatelyFromFraud() {
        assertThat(SimulatedAuthorizationPolicy.decide(request,
                new FraudDecision.Approved(10, "low risk"), 12499).responseCode()).isEqualTo("51");
    }

    @Test
    void flaggedAndBlockedFailClosedEvenWithSufficientFunds() {
        assertThat(SimulatedAuthorizationPolicy.decide(request,
                new FraudDecision.Flagged(40, "review"), 100000).responseCode()).isEqualTo("05");
        assertThat(SimulatedAuthorizationPolicy.decide(request,
                new FraudDecision.Blocked(90, "high risk"), 100000).responseCode()).isEqualTo("05");
    }

    @Test
    void rejectsInvalidSyntheticBalanceAndNullFraudOutcome() {
        assertThatThrownBy(() -> SimulatedAuthorizationPolicy.decide(request,
                new FraudDecision.Approved(10, "ok"), -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SimulatedAuthorizationPolicy.decide(request, null, 100000))
                .isInstanceOf(NullPointerException.class);
    }
}
