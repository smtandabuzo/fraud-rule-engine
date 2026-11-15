package com.fraudengine.transaction.iso8583;

import java.io.PrintStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Standalone, synthetic-only command-line driver for the Spec 08 ATM scenario.
 * Loopback protocol stubs must be started independently before using this driver.
 *
 * This is not a payment switch, real ATM, or financial lifecycle implementation.
 * The explicitly enabled synthetic readiness fixture does NOT prove funds posting.
 */
public final class HeadlessAtmSimulatorCli {
    private static final String USAGE = "Usage: <withdrawalPort> <reversalPort> <terminalId> "
            + "<rrn> <stan> <amountMinorUnits> <utcLocalDateTime> <SUCCESS|FAILURE> "
            + "<repeatCount:1..8> <syntheticAcquirer11> <syntheticForwarder11> "
            + "<--trusted-synthetic-ready|--unconfirmed>";

    private HeadlessAtmSimulatorCli() {}

    public static void main(String[] args) {
        int code = run(args, System.out);
        if (code != 0) throw new IllegalArgumentException(USAGE);
    }

    /**
     * Run one deterministic synthetic scenario and optional *identical* replay
     * submissions within the same JVM. Prints status labels only, never frames,
     * account identifiers, request payloads or API credentials.
     */
    public static int run(String[] args, PrintStream output) {
        Objects.requireNonNull(output, "output");
        if (args == null || args.length != 12) {
            output.println(USAGE);
            return 2;
        }
        try {
            int withdrawalPort = parsePort(args[0]);
            int reversalPort = parsePort(args[1]);
            var scenario = new AtmSimulationRequestFactory.Scenario(
                    args[2], args[3], Integer.parseInt(args[4]), Long.parseLong(args[5]),
                    LocalDateTime.parse(args[6]));
            var dispense = AtmDispenseScenarioEngine.DispenseFixture.valueOf(args[7]);
            int repeat = Integer.parseInt(args[8]);
            if (repeat < 1 || repeat > 8) throw new IllegalArgumentException("Invalid repeat count");
            var institutions = new AtmSimulationReversalFactory.SyntheticInstitutionIds(args[9], args[10]);
            if (!"--trusted-synthetic-ready".equals(args[11]) && !"--unconfirmed".equals(args[11]))
                throw new IllegalArgumentException("Invalid readiness mode");

            var trustedReady = "--trusted-synthetic-ready".equals(args[11])
                    ? new AtmDispenseScenarioEngine.TrustedFinancialReadiness(
                            scenario.terminalId(), scenario.rrn(), scenario.stan(),
                            scenario.amountMinorUnits(), true)
                    : null;
            var runner = new HeadlessAtmScenarioRunner(
                    new HeadlessAtmTcpClient(withdrawalPort, Duration.ofSeconds(2), Duration.ofSeconds(2)),
                    new AtmDispenseFailureReversalClient(reversalPort, Duration.ofSeconds(2), Duration.ofSeconds(2)));
            var guard = new InMemoryAtmScenarioReplayGuard(runner);
            for (int i = 0; i < repeat; i++) {
                var outcome = guard.execute(scenario, trustedReady, dispense, institutions);
                if (outcome.result() == null) {
                    output.println("submission=" + (i + 1) + " status=" + outcome.status());
                } else {
                    output.println("submission=" + (i + 1) + " status=" + outcome.status()
                            + " withdrawal=" + outcome.result().withdrawal().status()
                            + " dispense=" + outcome.result().dispense()
                            + " reversal=" + outcome.result().reversal().status());
                }
            }
            return 0;
        } catch (IllegalArgumentException invalidInput) {
            // Do not print untrusted CLI argument values or exception details.
            output.println("Invalid synthetic ATM scenario arguments. " + USAGE);
            return 2;
        }
    }

    private static int parsePort(String value) {
        int port = Integer.parseInt(value);
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid port");
        return port;
    }
}
