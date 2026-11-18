package com.fraudengine.domain.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AtmRuleParameterValidatorTest {
    @Test void acceptsCurrentAtmRuleDefaults() {
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "AMOUNT_THRESHOLD", Map.of("threshold", "50000")));
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "TIME_OF_DAY", Map.of("start-hour", "0", "end-hour", "5")));
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "COUNTRY_BLOCKLIST", Map.of("blocked-countries", "NG,KP,IR")));
    }

    @Test void acceptsBoundaryValidAmountAndDayWindow() {
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "AMOUNT_THRESHOLD", Map.of("threshold", "0.01")));
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "AMOUNT_THRESHOLD", Map.of("threshold", "9999999999.99")));
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "TIME_OF_DAY", Map.of("start-hour", "23", "end-hour", "24")));
    }

    @Test void rejectsMissingOrUnexpectedAtmParameterKeys() {
        rejects("AMOUNT_THRESHOLD", Map.of());
        rejects("AMOUNT_THRESHOLD", Map.of("threshold", "50000", "other", "1"));
        rejects("TIME_OF_DAY", Map.of("start-hour", "0"));
        rejects("COUNTRY_BLOCKLIST", Map.of("countries", "NG"));
    }

    @Test void rejectsMalformedOrOutOfRangeAmounts() {
        for (String value : new String[]{
                "0", "0.00", "-1", "1e3", "1,000", "10.001",
                "99999999999", "NaN", " 100", "100 ", "+1"}) {
            rejects("AMOUNT_THRESHOLD", Map.of("threshold", value));
        }
    }

    @Test void rejectsInvalidOrOvernightTimeWindows() {
        for (Map<String, String> config : new Map[]{
                Map.of("start-hour", "5", "end-hour", "5"),
                Map.of("start-hour", "20", "end-hour", "5"),
                Map.of("start-hour", "24", "end-hour", "24"),
                Map.of("start-hour", "0", "end-hour", "25"),
                Map.of("start-hour", "-1", "end-hour", "5"),
                Map.of("start-hour", "01", "end-hour", "5")
        }) {
            rejects("TIME_OF_DAY", config);
        }
    }

    @Test void rejectsMalformedAndDuplicateCountries() {
        for (String value : new String[]{"", "ng", "NG,", ",NG", "NG, NG",
                "NG,NG", "NG,IR,NG", "NG,XYZ", "NG;IR"}) {
            rejects("COUNTRY_BLOCKLIST", Map.of("blocked-countries", value));
        }
    }

    @Test void doesNotChangeMerchantAndGeneralRuleValidation() {
        assertDoesNotThrow(() -> AtmRuleParameterValidator.validate(
                "VELOCITY_CHECK", Map.of("window-seconds", "60")));
    }

    private static void rejects(String rule, Map<String, String> params) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> AtmRuleParameterValidator.validate(rule, params));
        assertEquals(400, exception.getStatusCode().value());
        assertFalse(exception.getReason().contains(params.toString()),
                "Input must not be reflected in validation errors");
    }
}
