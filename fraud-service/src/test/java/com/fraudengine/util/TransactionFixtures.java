package com.fraudengine.util;

import com.fraudengine.domain.model.Transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class TransactionFixtures {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private TransactionFixtures() {}

    public static Transaction standard() {
        return new Transaction(
                "txn-standard-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", BigDecimal.valueOf(1000), "ZAR", "ZA",
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction withTransactionId(String txnId) {
        return new Transaction(
                txnId, "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", BigDecimal.valueOf(1000), "ZAR", "ZA",
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction withAmount(BigDecimal amount) {
        return new Transaction(
                "txn-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", amount, "ZAR", "ZA",
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction withCountry(String countryCode) {
        return new Transaction(
                "txn-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", BigDecimal.valueOf(1000), "ZAR", countryCode,
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction withMcc(String mcc) {
        return new Transaction(
                "txn-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                mcc, BigDecimal.valueOf(1000), "ZAR", "ZA",
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction withAccountId(String accountId) {
        return new Transaction(
                "txn-001", "EXT-001", "CUST001", accountId, "MERCH001",
                "5411", BigDecimal.valueOf(1000), "ZAR", "ZA",
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction withCustomerId(String customerId) {
        return new Transaction(
                "txn-001", "EXT-001", customerId, "ACC001", "MERCH001",
                "5411", BigDecimal.valueOf(1000), "ZAR", "ZA",
                "196.21.1.1", Instant.now()
        );
    }

    public static Transaction atSastHour(int hour) {
        Instant occurredAt = ZonedDateTime.now(SAST).withHour(hour).withMinute(30).toInstant();
        return new Transaction(
                "txn-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", BigDecimal.valueOf(1000), "ZAR", "ZA",
                "196.21.1.1", occurredAt
        );
    }
}
