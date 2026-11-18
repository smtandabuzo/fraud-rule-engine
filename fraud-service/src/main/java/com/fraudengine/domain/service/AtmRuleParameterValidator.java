package com.fraudengine.domain.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * ATM-V1 configuration boundary for the three mandatory fraud rules.
 *
 * The ATM policy uses any-trigger-blocks, not the general engine's weights.
 * Reject malformed or incomplete ATM parameters before recording a proposal
 * and again immediately before approving one (defense in depth).
 */
public final class AtmRuleParameterValidator {
    private static final BigDecimal MAX_AMOUNT =
            new BigDecimal("9999999999.99"); // 12-digit ISO minor-unit amount
    private static final Map<String, Set<String>> EXPECTED_KEYS = Map.of(
            "AMOUNT_THRESHOLD", Set.of("threshold"),
            "TIME_OF_DAY", Set.of("start-hour", "end-hour"),
            "COUNTRY_BLOCKLIST", Set.of("blocked-countries"));

    private AtmRuleParameterValidator() {}

    public static void validate(String ruleName, Map<String, String> parameters) {
        Set<String> keys = EXPECTED_KEYS.get(ruleName);
        if (keys == null) return; // Other/general fraud rules remain unchanged.
        if (parameters == null || !parameters.keySet().equals(keys)) {
            invalid();
        }
        switch (ruleName) {
            case "AMOUNT_THRESHOLD" -> validateAmount(parameters.get("threshold"));
            case "TIME_OF_DAY" -> validateHours(
                    parameters.get("start-hour"), parameters.get("end-hour"));
            case "COUNTRY_BLOCKLIST" -> validateCountries(parameters.get("blocked-countries"));
            default -> throw new IllegalStateException("Unexpected ATM rule");
        }
    }

    private static void validateAmount(String value) {
        // No exponential format, signs, locale separators, negative, or precision
        // beyond the two decimal places used by the synthetic ATM amount.
        if (value == null || !value.matches("(?:0|[1-9][0-9]{0,9})(?:\\.[0-9]{1,2})?")) {
            invalid();
        }
        BigDecimal threshold = new BigDecimal(value);
        if (threshold.signum() <= 0 || threshold.compareTo(MAX_AMOUNT) > 0) invalid();
    }

    private static void validateHours(String startValue, String endValue) {
        int start = hour(startValue);
        int end = hour(endValue);
        // The current TIME_OF_DAY rule uses [start, end) in SAST. No overnight
        // wrap-around is implemented; rejecting it prevents misleading updates.
        if (start < 0 || start > 23 || end < 1 || end > 24 || start >= end) invalid();
    }

    private static int hour(String value) {
        if (value == null || !value.matches("(?:0|[1-9]|1[0-9]|2[0-4])")) {
            invalid();
        }
        return Integer.parseInt(value);
    }

    private static void validateCountries(String value) {
        if (value == null || !value.matches("[A-Z]{2}(?:,[A-Z]{2}){0,99}")) {
            invalid();
        }
        String[] countries = value.split(",");
        Set<String> unique = new HashSet<>();
        for (String country : countries) {
            if (!unique.add(country)) invalid();
        }
    }

    private static void invalid() {
        // Do not echo configuration values into errors or logs.
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Invalid ATM fraud rule parameters");
    }
}
