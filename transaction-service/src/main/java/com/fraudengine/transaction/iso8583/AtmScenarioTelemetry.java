package com.fraudengine.transaction.iso8583;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Explicit allowlist of synthetic ATM operational telemetry.
 * Never logs raw ISO frames, request data, user/customer/account fields,
 * institution identifiers, credentials or exception details.
 *
 * Correlation is a process-salted opaque reference, NOT a durable transaction ID.
 */
public final class AtmScenarioTelemetry {
    private static final Logger LOG = LoggerFactory.getLogger(AtmScenarioTelemetry.class);
    private final String processSalt;
    private final Consumer<Event> sink;

    public record Event(String event, String correlationRef, String replayStatus,
                        String withdrawalStatus, String dispenseStatus,
                        String reversalStatus, long durationMillis) {
        public Event {
            if (!"atm.synthetic.scenario.completed".equals(event)
                    || correlationRef == null || !correlationRef.matches("[0-9a-f]{24}")
                    || !replayStatus.matches("EXECUTED|REPLAYED|CONFLICT|UNRESOLVED")
                    || !withdrawalStatus.matches("RESPONSE_APPROVED_UNVERIFIED|DECLINED|UNKNOWN|NOT_OBSERVED")
                    || !dispenseStatus.matches("BLOCKED_DECLINED|BLOCKED_UNKNOWN|BLOCKED_AWAITING_FINANCIAL_CONFIRMATION|SIMULATED_DISPENSE_SUCCESS|SIMULATED_DISPENSE_FAILURE|NOT_OBSERVED")
                    || !reversalStatus.matches("NOT_REQUIRED|ACKNOWLEDGED_UNVERIFIED|REJECTED|UNKNOWN|NOT_OBSERVED")
                    || durationMillis < 0)
                throw new IllegalArgumentException("Invalid allowlisted ATM telemetry event");
        }

        /** Fixed fields only; values cannot contain JSON syntax or raw identifiers. */
        public String json() {
            return "{\"event\":\"" + event + "\",\"correlationRef\":\"" + correlationRef
                    + "\",\"replayStatus\":\"" + replayStatus + "\",\"withdrawalStatus\":\""
                    + withdrawalStatus + "\",\"dispenseStatus\":\"" + dispenseStatus
                    + "\",\"reversalStatus\":\"" + reversalStatus
                    + "\",\"durationMillis\":" + durationMillis + "}";
        }
    }

    public AtmScenarioTelemetry(Consumer<Event> sink) {
        this(UUID.randomUUID().toString(), sink);
    }

    // Package-private for deterministic test correlation without weakening runtime salt.
    AtmScenarioTelemetry(String processSalt, Consumer<Event> sink) {
        this.processSalt = Objects.requireNonNull(processSalt);
        this.sink = Objects.requireNonNull(sink);
    }

    public static AtmScenarioTelemetry logging() {
        return new AtmScenarioTelemetry(event -> LOG.info("{}", event.json()));
    }

    public void record(AtmSimulationRequestFactory.Scenario scenario,
                       InMemoryAtmScenarioReplayGuard.Outcome outcome,
                       long durationNanos) {
        Objects.requireNonNull(scenario);
        Objects.requireNonNull(outcome);
        long durationMillis = Math.max(0, durationNanos / 1_000_000);
        var result = outcome.result();
        var event = new Event("atm.synthetic.scenario.completed",
                correlation(scenario), outcome.status().name(),
                result == null ? "NOT_OBSERVED" : result.withdrawal().status().name(),
                result == null ? "NOT_OBSERVED" : result.dispense().name(),
                result == null ? "NOT_OBSERVED" : result.reversal().status().name(),
                durationMillis);
        sink.accept(event);
    }

    private String correlation(AtmSimulationRequestFactory.Scenario scenario) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // Only a per-process opaque correlation reference is exposed.
            byte[] hashed = digest.digest((processSalt + "|" + scenario.terminalId()
                    + "|" + scenario.rrn() + "|" + scenario.stan()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed, 0, 12);
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("Telemetry digest unavailable");
        }
    }
}
