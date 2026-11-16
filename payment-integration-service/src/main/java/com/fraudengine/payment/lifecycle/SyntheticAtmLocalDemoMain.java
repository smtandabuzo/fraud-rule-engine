package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.HeadlessAtmTcpClient;
import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Local verification harness. This is NOT a live fraud adapter, an authenticated
 * server or a deployable financial service. Uses isolated synthetic fixtures.
 *
 * Requires an already initialized disposable Spec 09 PostgreSQL schema.
 * Fails fast when database configuration is absent; never silently creates a
 * temporary/in-memory database or falls back to merchant fraud assessment.
 */
public final class SyntheticAtmLocalDemoMain {
    private SyntheticAtmLocalDemoMain() {}

    private static String required(String name) {
        String value=System.getenv(name);
        if (value == null || value.isBlank())
            throw new IllegalStateException("Missing required local demo setting: " + name);
        return value;
    }

    private static DataSource dataSource() {
        var ds=new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        return ds;
    }

    private static SyntheticAtmFraudGate.Verdict scenarioVerdict() {
        return switch (required("SYNTHETIC_DEMO_FRAUD_VERDICT")) {
            case "APPROVED" -> SyntheticAtmFraudGate.Verdict.APPROVED;
            case "BLOCKED" -> SyntheticAtmFraudGate.Verdict.BLOCKED;
            case "FLAGGED" -> SyntheticAtmFraudGate.Verdict.FLAGGED;
            case "UNAVAILABLE" -> SyntheticAtmFraudGate.Verdict.UNAVAILABLE;
            default -> throw new IllegalStateException("Unsupported synthetic demonstration verdict");
        };
    }

    private static String scenarioRrn() {
        String configured=System.getenv().getOrDefault("SYNTHETIC_DEMO_RRN", "SYN000000001");
        if (!configured.matches("[A-Z0-9]{12}"))
            throw new IllegalStateException("Synthetic RRN must be 12 uppercase alphanumeric characters");
        return configured;
    }

    private static String expectedCode() {
        String configured=System.getenv().getOrDefault("SYNTHETIC_DEMO_EXPECTED_CODE", "00");
        if (!configured.matches("00|05|51|91"))
            throw new IllegalStateException("Invalid expected synthetic response code");
        return configured;
    }

    public static void main(String[] ignored) throws Exception {
        var rrn=scenarioRrn();
        var expected=expectedCode();
        var ds=dataSource();
        // A real connection is required; do not treat the CLI starting as evidence
        // that the schema or server is usable.
        try (var connection=ds.getConnection()) {
            if (!connection.isValid(3))
                throw new IllegalStateException("Synthetic demo database health unavailable");
        }

        var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        var verdict=scenarioVerdict();
        var fraud=new SyntheticPaymentFraudAssessmentService(
                payments, (assessment,deadline)->verdict,Duration.ofMillis(300));
        var auth=new SyntheticPaymentAuthorizationOrchestrator(
                fraud,payments,terminal->
                    new SyntheticIssuerAuthorization.TrustedFundsFixture(
                            "local-demo-v1",100_000L),
                Duration.ZERO,Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds),Duration.ofSeconds(10));
        var route=new SyntheticIso8583CorrelationVerifier.RoutingContext(
                "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");
        var adapter=new SyntheticAtmPaymentLoopbackListener(auth,
                new JdbcOriginalPaymentRoutingRepository(ds),
                terminal->"ATM00001".equals(terminal)
                    ? new SyntheticAtmPaymentLoopbackListener.TrustedTerminal(
                        new SyntheticAtmFraudGate.TrustedAtmContext(
                            "fixture-account-1","fixture-customer-1","ZA","local-demo-v1"),
                        route)
                    : null,
                Duration.ofSeconds(3));

        try(var server=SyntheticAtmPaymentLoopbackServer.start(0,2,adapter)) {
            var client=new HeadlessAtmTcpClient(server.localPort(),
                    Duration.ofSeconds(2),Duration.ofSeconds(5));
            // A deterministic synthetic demo input; reruns must replay recorded data
            // rather than reissue fraud/issuer work.
            var scenario=new AtmSimulationRequestFactory.Scenario(
                    "ATM00001",rrn,123456,10_000L,
                    LocalDateTime.of(2026,11,16,12,30));
            var result=client.submit(scenario);
            var command=new SyntheticPaymentCommand("ATM00001",rrn,
                    123456,"1116123000",10_000L,"710","010000");
            var recorded=payments.findRecordedAuthorization(command.paymentId())
                    .orElseThrow(()->new IllegalStateException(
                            "Local demo payment state missing"));
            System.out.println("mode=SYNTHETIC_LOCAL_FIXTURE only=true"
                    + " response=" + Objects.toString(result.responseCode(),"UNKNOWN")
                    + " clientStatus=" + result.status()
                    + " persistedAuthorization=" + recorded.payment().authorization()
                    + " persistedIssuerCode="
                    + Objects.toString(recorded.issuerResponseCode(),"NONE"));
            if (!expected.equals(result.responseCode()))
                throw new IllegalStateException("Synthetic smoke result differs from expected code");
            if (result.status()==HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED
                    && (recorded.payment().authorization()
                        != SyntheticPaymentLifecycle.Authorization.APPROVED
                        || !"00".equals(recorded.issuerResponseCode())))
                throw new IllegalStateException("Synthetic approval not durably recorded");
        }
    }
}
