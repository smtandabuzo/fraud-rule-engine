package com.fraudengine.authorization;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IsoAuthorizationModelTest {
    private static IsoAuthorizationRequest valid() {
        return new IsoAuthorizationRequest("0100", "010000", "000000012500",
                "123456", "ABC123456789", "ATM00001", "710");
    }

    @Test
    void preservesMinorUnitsAndStableCorrelation() {
        var request = valid();
        assertThat(request.amountInMinorUnits()).isEqualTo(12500L);
        assertThat(request.replayKey()).isEqualTo("ATM00001:123456:ABC123456789");
        var response = IsoAuthorizationResponse.from(request, "00");
        assertThat(response.mti()).isEqualTo("0110");
        assertThat(response.stan()).isEqualTo(request.stan());
        assertThat(response.retrievalReferenceNumber()).isEqualTo(request.retrievalReferenceNumber());
        assertThat(response.terminalId()).isEqualTo(request.terminalId());
        assertThat(response.responseCode()).isEqualTo("00");
    }

    @Test
    void rejectsMalformedAndZeroAmountRequests() {
        assertThatThrownBy(() -> new IsoAuthorizationRequest("0200", "010000", "000000012500",
                "123456", "ABC123456789", "ATM00001", "710")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IsoAuthorizationRequest("0100", "010000", "000000000000",
                "123456", "ABC123456789", "ATM00001", "710")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IsoAuthorizationRequest("0100", "010000", "000000012500",
                "bad", "ABC123456789", "ATM00001", "710")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IsoAuthorizationRequest("0100", "010000", "000000012500",
                "123456", "ABC123456789", "ATM00001", "ZAR")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMalformedResponses() {
        assertThatThrownBy(() -> IsoAuthorizationResponse.from(valid(), "APPROVED"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
