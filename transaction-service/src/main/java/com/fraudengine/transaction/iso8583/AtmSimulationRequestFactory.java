package com.fraudengine.transaction.iso8583;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic synthetic-only ATM request generator for Spec 08.
 *
 * This is not a payment lifecycle, TCP client or physical cash dispenser.
 * Account/customer context must be supplied separately by trusted server-side fixtures.
 */
public final class AtmSimulationRequestFactory {
    private static final DateTimeFormatter TRANSMISSION = DateTimeFormatter.ofPattern("MMddHHmmss");
    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("HHmmss");
    private static final DateTimeFormatter LOCAL_DATE = DateTimeFormatter.ofPattern("MMdd");

    private AtmSimulationRequestFactory() {}

    public record Scenario(String terminalId, String rrn, int stan, long amountMinorUnits,
                           LocalDateTime transactionTimeUtc) {
        public Scenario {
            if (terminalId == null || !terminalId.matches("[A-Z0-9]{8}"))
                throw new IllegalArgumentException("Synthetic terminal ID must have eight uppercase alphanumeric characters");
            if (rrn == null || !rrn.matches("[A-Z0-9]{12}"))
                throw new IllegalArgumentException("Synthetic RRN must have twelve uppercase alphanumeric characters");
            if (stan < 0 || stan > 999999)
                throw new IllegalArgumentException("STAN out of range");
            if (amountMinorUnits <= 0 || amountMinorUnits > 999999999999L)
                throw new IllegalArgumentException("Amount out of range");
            if (transactionTimeUtc == null)
                throw new IllegalArgumentException("Synthetic transaction clock required");
            if (transactionTimeUtc.getYear() < 2000 || transactionTimeUtc.getYear() > 2099)
                throw new IllegalArgumentException("Synthetic transaction year out of range");
        }
    }

    public static AtmProfileCodec.Message withdrawal(Scenario scenario) {
        Objects.requireNonNull(scenario, "scenario");
        String stan = "%06d".formatted(scenario.stan());
        String amount = "%012d".formatted(scenario.amountMinorUnits());
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, amount,
                7, scenario.transactionTimeUtc().format(TRANSMISSION),
                11, stan, 12, scenario.transactionTimeUtc().format(LOCAL_TIME),
                13, scenario.transactionTimeUtc().format(LOCAL_DATE),
                37, scenario.rrn(), 41, scenario.terminalId(), 49, "710"));
    }

    /** Repeating the same scenario yields byte-for-byte identical framed requests. */
    public static byte[] framedWithdrawal(Scenario scenario) {
        return AtmProfileCodec.frame(withdrawal(scenario));
    }
}
