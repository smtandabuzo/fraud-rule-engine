package com.fraudengine.transaction.iso8583;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.Objects;

/**
 * Synthetic-only Spec 08 loopback reversal transport. Invoked only after the
 * dispense scenario engine reports SIMULATED_DISPENSE_FAILURE.
 *
 * 0430/00 means a correlated protocol acknowledgement, NOT durable financial
 * reversal completion. The latter belongs to Spec 09.
 */
public final class AtmDispenseFailureReversalClient {
    public enum Status { NOT_REQUIRED, ACKNOWLEDGED_UNVERIFIED, REJECTED, UNKNOWN }
    public record Result(Status status, String responseCode) {
        public Result { Objects.requireNonNull(status); }
    }

    private final int port;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;

    public AtmDispenseFailureReversalClient(int port, Duration connectTimeout, Duration readTimeout) {
        if (port < 1 || port > 65535)
            throw new IllegalArgumentException("Invalid loopback port");
        this.port = port;
        this.connectTimeoutMillis = positiveMillis(connectTimeout);
        this.readTimeoutMillis = positiveMillis(readTimeout);
    }

    private static int positiveMillis(Duration value) {
        if (value == null || value.isZero() || value.isNegative()
                || value.toMillis() < 1 || value.toMillis() > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Timeout must be bounded and positive");
        return (int) value.toMillis();
    }

    public Result handle(AtmSimulationRequestFactory.Scenario scenario,
                         AtmDispenseScenarioEngine.Outcome dispenseOutcome,
                         AtmSimulationReversalFactory.SyntheticInstitutionIds trustedInstitutions) {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(dispenseOutcome, "dispenseOutcome");
        if (dispenseOutcome != AtmDispenseScenarioEngine.Outcome.SIMULATED_DISPENSE_FAILURE)
            return new Result(Status.NOT_REQUIRED, null);
        // A failed synthetic dispense requires trusted institution context; no
        // inferred DE90 data or silent skipping of reversal generation.
        Objects.requireNonNull(trustedInstitutions, "trustedInstitutions");
        var original = AtmSimulationRequestFactory.withdrawal(scenario);
        var advice = AtmSimulationReversalFactory.reversalAdvice(original, trustedInstitutions);
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port),
                    connectTimeoutMillis);
            socket.setSoTimeout(readTimeoutMillis);
            AtmProfileFraming.write(socket.getOutputStream(), advice);
            var response = AtmProfileFraming.read(socket.getInputStream());
            if (!AtmSimulationReversalFactory.isCorrelatedAcknowledgement(advice, response))
                return new Result(Status.UNKNOWN, null);
            String code = response.fields().get(39);
            if ("00".equals(code)) return new Result(Status.ACKNOWLEDGED_UNVERIFIED, code);
            if ("91".equals(code) || "96".equals(code)) return new Result(Status.UNKNOWN, code);
            return new Result(Status.REJECTED, code);
        } catch (IOException transportOrProtocolError) {
            return new Result(Status.UNKNOWN, null);
        }
    }
}
