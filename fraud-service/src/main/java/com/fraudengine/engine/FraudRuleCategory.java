package com.fraudengine.engine;

public enum FraudRuleCategory {
    TRANSACTION_AMOUNT("Transaction & Amount Risk"),
    ACCOUNT_RISK("Account Risk"),
    GEOGRAPHIC_RISK("Geographic Risk"),
    MERCHANT_RISK("Merchant Risk"),
    VELOCITY_RISK("Velocity Risk"),
    TRANSACTION_INTEGRITY("Transaction Integrity"),
    TEMPORAL_RISK("Temporal Risk"),
    OTHER("Other");

    private final String label;

    FraudRuleCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static FraudRuleCategory forRuleName(String name) {
        if (name == null || name.isBlank()) {
            return OTHER;
        }

        return switch (name) {
            case "AMOUNT_THRESHOLD" -> TRANSACTION_AMOUNT;
            case "NEW_ACCOUNT_HIGH_VALUE" -> ACCOUNT_RISK;
            case "COUNTRY_BLOCKLIST", "GEOGRAPHIC_ANOMALY" -> GEOGRAPHIC_RISK;
            case "MERCHANT_RISK" -> MERCHANT_RISK;
            case "VELOCITY_CHECK" -> VELOCITY_RISK;
            case "DUPLICATE_DETECTION", "IDEMPOTENCY_CHECK" -> TRANSACTION_INTEGRITY;
            case "TIME_OF_DAY" -> TEMPORAL_RISK;
            default -> OTHER;
        };
    }
}
