package com.fraudengine.payment.lifecycle;

import org.postgresql.ds.PGSimpleDataSource;
import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;

import java.time.Duration;
import java.net.URI;
import java.util.concurrent.CountDownLatch;

/**
 * Loopback-only long-running diagnostic process, NOT a financial payment server.
 * Starts fail-closed by default. Optional ATM V2 HTTP assessment requires
 * explicit local trusted fixture and SYSTEM credentials. No real card or funds.
 */
public final class SyntheticAtmLocalServerMain {
    private SyntheticAtmLocalServerMain() {}

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank())
            throw new IllegalStateException("Missing required setting: " + key);
        return value;
    }

    public static void main(String[] args) throws Exception {
        var ds = new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        try (var connection = ds.getConnection()) {
            SyntheticPaymentSchemaReadiness.verify(connection);
        }

        boolean configured = "true".equalsIgnoreCase(
                System.getenv().getOrDefault("SYNTHETIC_ATM_ENABLE_V2_FRAUD", "false"));
        var client = configured
                ? new AuthenticatedAtmFraudHttpClient(
                        URI.create(required("SYNTHETIC_ATM_FRAUD_URL")),
                        required("SYNTHETIC_ATM_FRAUD_SYSTEM_KEY"))
                : (SyntheticAtmFraudGate.Client) (assessment, deadline) ->
                        SyntheticAtmFraudGate.Verdict.UNAVAILABLE;

        // These are operator-provided synthetic fixtures, never supplied by ISO.
        SyntheticAtmPaymentLoopbackListener.TrustedTerminal trusted = null;
        if (configured) {
            trusted = new SyntheticAtmPaymentLoopbackListener.TrustedTerminal(
                    new SyntheticAtmFraudGate.TrustedAtmContext(
                            required("SYNTHETIC_ATM_ACCOUNT_ID"),
                            required("SYNTHETIC_ATM_CUSTOMER_ID"),
                            required("SYNTHETIC_ATM_COUNTRY"),
                            required("SYNTHETIC_ATM_CONTEXT_VERSION")),
                    new SyntheticIso8583CorrelationVerifier.RoutingContext(
                            "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100"));
        }
        final var verifiedTerminal = trusted;
        boolean metricsEnabled = Boolean.parseBoolean(
                System.getenv().getOrDefault("SYNTHETIC_PAYMENT_METRICS_ENABLED", "false"));
        io.micrometer.core.instrument.MeterRegistry registry = metricsEnabled
                ? new io.micrometer.prometheusmetrics.PrometheusMeterRegistry(
                        io.micrometer.prometheusmetrics.PrometheusConfig.DEFAULT)
                : new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        try (var exporter = metricsEnabled
                ? PaymentPrometheusEndpoint.start(
                        (io.micrometer.prometheusmetrics.PrometheusMeterRegistry) registry,
                        System.getenv().getOrDefault("SYNTHETIC_PAYMENT_METRICS_BIND_ADDRESS", "127.0.0.1"),
                        Integer.parseInt(System.getenv().getOrDefault("SYNTHETIC_PAYMENT_METRICS_PORT", "19092")))
                : null) {
        var metrics=new PaymentIsoMetrics(registry);
        var payments = new SyntheticPaymentCommandService(
                new JdbcPaymentLifecycleRepository(ds,metrics));
        // Live V2 assessments must be linked to payment_id before issuer authorization.
        // Missing forward-only evidence migration prevents server startup.
        if (configured) {
            try (var connection = ds.getConnection();
                 var check = connection.prepareStatement(
                     "SELECT to_regclass('public.payment_atm_fraud_evidence') IS NOT NULL")) {
                try (var result = check.executeQuery()) {
                    result.next();
                    if (!result.getBoolean(1))
                        throw new IllegalStateException("Apply reviewed ATM fraud evidence migration before starting");
                }
            }
        }
        var fraud = new SyntheticPaymentFraudAssessmentService(
                payments, client, Duration.ofSeconds(2),
                configured ? new JdbcAtmFraudEvidenceRepository(ds) : null);
        var authorization = new SyntheticPaymentAuthorizationOrchestrator(
                fraud, payments,
                terminal -> configured && "ATM00001".equals(terminal)
                        ? new SyntheticIssuerAuthorization.TrustedFundsFixture(
                                "local-demo-v1", 100_000L) : null,
                Duration.ZERO, Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds), Duration.ofSeconds(10));
        var adapter = new SyntheticAtmPaymentLoopbackListener(
                authorization,
                new JdbcOriginalPaymentRoutingRepository(ds),
                terminal -> configured && "ATM00001".equals(terminal)
                        ? verifiedTerminal : null,
                Duration.ofSeconds(3),
                new JdbcPaymentReversalAttemptRepository(ds,metrics),
                terminal -> configured && "ATM00001".equals(terminal)
                        ? new SyntheticInstitutionIds(
                                System.getenv().getOrDefault(
                                        "SYNTHETIC_ATM_ACQUIRING_ID", "00000000001"),
                                System.getenv().getOrDefault(
                                        "SYNTHETIC_ATM_FORWARDING_ID", "00000000002"))
                        : null, null, () -> {}, metrics);
        int port = Integer.parseInt(
                System.getenv().getOrDefault("SYNTHETIC_ATM_LOCAL_PORT", "19090"));
        if (port < 1 || port > 65535)
            throw new IllegalArgumentException("Local port must be 1..65535");
        var done = new CountDownLatch(1);
        try (var server = SyntheticAtmPaymentLoopbackServer.start(port, 2, adapter)) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.close();
                done.countDown();
            }));
            System.out.println("syntheticPaymentMode="
                    + (configured ? "AUTHENTICATED_ATM_V2_LOCAL" : "NO_LIVE_FRAUD_ADAPTER")
                    + " startup=LOOPBACK_ONLY port=" + server.localPort()
                    + " paymentReadiness=NOT_PRODUCTION"
                    + " metrics=" + (metricsEnabled ? "OPT_IN_PRIVATE" : "DISABLED"));
            done.await();
        }
        } finally {
            registry.close();
        }
    }
}
