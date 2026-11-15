package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AtmFinancialAuthorizationBoundaryTest {
    private static AtmProfileCodec.Message request() {
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    @Test void tc07007ExtractsInternalIntentWithoutChangingFinancialMessageType() {
        var original = request();
        var decoded = AtmProfileCodec.decodeFrame(AtmProfileCodec.frame(original));
        var intent = AtmFinancialAuthorizationBoundary.extract(decoded);
        assertEquals("0200", decoded.mti());
        assertEquals("010000", intent.processingCode());
        assertEquals("000000001000", intent.amountMinorUnits());
        assertEquals("123456", intent.stan());
        assertEquals("ABC123456789", intent.rrn());
        assertEquals("ATM00001", intent.terminalId());
        assertEquals("710", intent.currencyCode());
        assertEquals(original, decoded);
    }

    @Test void tc07007RejectsResponseAsRequestAndDoesNotCreatePaymentOutcome() {
        var responseFields = new HashMap<>(request().fields());
        responseFields.remove(12);
        responseFields.remove(13);
        responseFields.put(39, "00");
        var response = new AtmProfileCodec.Message("0210", responseFields);
        assertThrows(IllegalArgumentException.class,
                () -> AtmFinancialAuthorizationBoundary.extract(response));
        // Intent has no approval, debit, reversal, dispense or lifecycle status.
        assertEquals(6, AtmFinancialAuthorizationBoundary.AuthorizationIntent.class.getRecordComponents().length);
    }
}
