package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.HashMap;
import static org.junit.jupiter.api.Assertions.*;

class AtmSimulationReversalFactoryTest {
    private static AtmProfileCodec.Message original() {
        return AtmSimulationRequestFactory.withdrawal(new AtmSimulationRequestFactory.Scenario(
                "ATM00001", "SYN000000001", 123456, 1000,
                LocalDateTime.of(2026, 11, 15, 13, 10, 25)));
    }

    private static AtmSimulationReversalFactory.SyntheticInstitutionIds trustedIds() {
        return new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                "00000000001", "00000000002");
    }

    @Test void tc08005CorrelatedReversalAdviceUsesTrustedDe90Fixture() {
        var advice = AtmSimulationReversalFactory.reversalAdvice(original(), trustedIds());
        assertEquals("0420", advice.mti());
        assertEquals("020012345611151310250000000000100000000002", advice.fields().get(90));
        assertEquals(42, advice.fields().get(90).length());
        assertEquals(original().fields().get(37), advice.fields().get(37));
        byte[] frame = AtmProfileCodec.frame(advice);
        assertEquals(advice, AtmProfileCodec.decodeFrame(frame));
        assertNotEquals(0, frame[6] & 0x80); // secondary bitmap indicated
    }

    @Test void tc08005Correlated0430IsOnlyProtocolAcknowledgement() {
        var advice = AtmSimulationReversalFactory.reversalAdvice(original(), trustedIds());
        var fields = new HashMap<>(advice.fields());
        fields.put(39, "00");
        var response = new AtmProfileCodec.Message("0430", fields);
        assertTrue(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(advice, response));
        assertEquals(response, AtmProfileCodec.decodeFrame(AtmProfileCodec.frame(response)));

        fields.put(90, "020099999911151310250000000000100000000002");
        assertFalse(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(
                advice, new AtmProfileCodec.Message("0430", fields)));
        assertFalse(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(advice, original()));
    }

    @Test void tc08005RejectsMissingTrustedInstitutionIdentityAndNonFinancialOriginal() {
        assertThrows(IllegalArgumentException.class, () ->
                new AtmSimulationReversalFactory.SyntheticInstitutionIds("1", "00000000002"));
        assertThrows(NullPointerException.class, () ->
                AtmSimulationReversalFactory.reversalAdvice(original(), null));
        var advice = AtmSimulationReversalFactory.reversalAdvice(original(), trustedIds());
        assertThrows(IllegalArgumentException.class, () ->
                AtmSimulationReversalFactory.reversalAdvice(advice, trustedIds()));
    }
}
