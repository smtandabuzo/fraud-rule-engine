package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * OA-02: actual Prometheus container queries the opt-in payment exporter.
 * Isolated synthetic meter observations, no retained payment database or keys.
 */
class PaymentPrometheusScrapeIntegrationTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test void prometheusScrapesPaymentRequestAndReconciliationNotFraudVerdict() throws Exception {
        // --network host here is strictly an isolated CI/Testcontainers convenience;
        // the operational Compose path uses the private bridge address instead.
        Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"),
                "Host-network scrape fixture runs on Linux CI");
        int prometheusPort;
        try (var reserved = new ServerSocket(0)) {
            prometheusPort = reserved.getLocalPort();
        }
        var registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        try (var exporter = PaymentPrometheusEndpoint.start(registry, "127.0.0.1", 0);
             var http = HttpClient.newHttpClient()) {
            var metrics = new PaymentIsoMetrics(registry);
            metrics.request(PaymentIsoMetrics.Message.AUTHORIZATION);
            metrics.response(PaymentIsoMetrics.Message.AUTHORIZATION, "00");
            metrics.duration(PaymentIsoMetrics.Message.AUTHORIZATION, 2_000_000);
            metrics.request(PaymentIsoMetrics.Message.REVERSAL);
            metrics.response(PaymentIsoMetrics.Message.REVERSAL, "00");
            metrics.reconciliation(PaymentIsoMetrics.Reconciliation.CONFIRMED);
            metrics.replay(PaymentIsoMetrics.Phase.REVERSAL,
                    SyntheticPaymentLifecycle.Reversal.CONFIRMED);
            String yaml = "global:\\n  scrape_interval: 1s\\n"
                    + "scrape_configs:\\n  - job_name: payment-integration\\n"
                    + "    metrics_path: /metrics\\n    static_configs:\\n"
                    + "      - targets: ['127.0.0.1:" + exporter.localPort() + "']\\n";
            // Convert explicit escaped newlines into YAML line breaks.
            yaml = yaml.replace("\\n", "\n");
            try (var prometheus = new GenericContainer<>(
                    DockerImageName.parse("prom/prometheus:v2.54.1"))
                    .withNetworkMode("host")
                    .withCopyToContainer(Transferable.of(
                            yaml.getBytes(StandardCharsets.UTF_8), 0644),
                            "/etc/prometheus/prometheus.yml")
                    .withCommand("--config.file=/etc/prometheus/prometheus.yml",
                            "--web.listen-address=127.0.0.1:" + prometheusPort,
                            "--storage.tsdb.path=/tmp/oa02-metrics")) {
                prometheus.start();
                URI api = URI.create("http://127.0.0.1:" + prometheusPort + "/api/v1/query?query=");
                assertEventuallyPositive(http, api, "up{job=\"payment-integration\"}");
                assertEventuallyPositive(http, api,
                        "payment_iso_requests_total{job=\"payment-integration\",mti=\"0200\"}");
                assertEventuallyPositive(http, api,
                        "payment_reconciliation_total{job=\"payment-integration\",outcome=\"CONFIRMED\"}");
            }
        } finally {
            registry.close();
        }
    }

    @Test
    void exporterOutageAndFreshJvmRegistryDoNotMasqueradeAsContinuingPayments() throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"),
                "Host-network scrape fixture runs on Linux CI");
        int prometheusPort;
        int exporterPort;
        try (var available = new ServerSocket(0)) {
            prometheusPort = available.getLocalPort();
        }
        try (var available = new ServerSocket(0)) {
            exporterPort = available.getLocalPort();
        }

        String yaml = ("global:\\n  scrape_interval: 1s\\n"
                + "scrape_configs:\\n  - job_name: payment-integration\\n"
                + "    metrics_path: /metrics\\n    static_configs:\\n"
                + "      - targets: ['127.0.0.1:" + exporterPort + "']\\n").replace("\\n", "\n");
        var firstRegistry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        var secondRegistry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        try (var http = HttpClient.newHttpClient();
             var prometheus = new GenericContainer<>(
                     DockerImageName.parse("prom/prometheus:v2.54.1"))
                     .withNetworkMode("host")
                     .withCopyToContainer(Transferable.of(
                             yaml.getBytes(StandardCharsets.UTF_8), 0644),
                             "/etc/prometheus/prometheus.yml")
                     .withCommand("--config.file=/etc/prometheus/prometheus.yml",
                             "--web.listen-address=127.0.0.1:" + prometheusPort,
                             "--storage.tsdb.path=/tmp/oa02-negative-metrics")) {
            URI api = URI.create("http://127.0.0.1:" + prometheusPort + "/api/v1/query?query=");
            // Prometheus is running before the opt-in exporter: 'up=0' must
            // not be reported as a successful payment or zero transactions.
            prometheus.start();
            assertEventuallySample(http, api,
                    "up{job=\"payment-integration\"}", 0.0);
            assertNoSample(http, api,
                    "payment_iso_requests_total{job=\"payment-integration\",mti=\"0200\"}");

            try (var first = PaymentPrometheusEndpoint.start(firstRegistry,
                    "127.0.0.1", exporterPort)) {
                var metrics = new PaymentIsoMetrics(firstRegistry);
                metrics.request(PaymentIsoMetrics.Message.AUTHORIZATION);
                metrics.request(PaymentIsoMetrics.Message.AUTHORIZATION);
                metrics.request(PaymentIsoMetrics.Message.AUTHORIZATION);
                assertEventuallySample(http, api,
                        "up{job=\"payment-integration\"}", 1.0);
                assertEventuallySample(http, api,
                        "payment_iso_requests_total{job=\"payment-integration\",mti=\"0200\"}", 3.0);
            }

            // Closing the exporter ends HTTP exposition, but does not alter
            // PostgreSQL or imply that the earlier payments were reversed.
            assertEventuallySample(http, api,
                    "up{job=\"payment-integration\"}", 0.0);

            // A new JVM would create a fresh registry. Reuse the same target
            // IP/port but enforce that old counters do not leak into it.
            try (var restarted = PaymentPrometheusEndpoint.start(secondRegistry,
                    "127.0.0.1", exporterPort)) {
                var metrics = new PaymentIsoMetrics(secondRegistry);
                metrics.request(PaymentIsoMetrics.Message.AUTHORIZATION);
                assertEventuallySample(http, api,
                        "up{job=\"payment-integration\"}", 1.0);
                assertEventuallySample(http, api,
                        "payment_iso_requests_total{job=\"payment-integration\",mti=\"0200\"}", 1.0);
                // Verify the *fresh* registry value directly too: Prometheus
                // history may contain older samples even after a restart.
                assertTrue(secondRegistry.scrape()
                        .contains("payment_iso_requests_total{mti=\"0200\"} 1.0"));
            }
            assertEventuallySample(http, api,
                    "up{job=\"payment-integration\"}", 0.0);
        } finally {
            firstRegistry.close();
            secondRegistry.close();
        }
    }

    private static void assertNoSample(HttpClient client, URI api, String query) throws Exception {
        URI url = URI.create(api + URLEncoder.encode(query, StandardCharsets.UTF_8));
        var response = client.send(HttpRequest.newBuilder(url)
                        .timeout(Duration.ofSeconds(3)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        JsonNode rows = MAPPER.readTree(response.body()).path("data").path("result");
        assertTrue(rows.isArray() && rows.isEmpty(),
                "Before the exporter has ever been enabled, an ISO series must be absent, not zero");
    }

    private static void assertEventuallySample(HttpClient client, URI api,
                                                String query, double expected) throws Exception {
        URI url = URI.create(api + URLEncoder.encode(query, StandardCharsets.UTF_8));
        for (int attempt = 0; attempt < 40; attempt++) {
            try {
                var response = client.send(HttpRequest.newBuilder(url)
                                .timeout(Duration.ofSeconds(3)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    var rows = MAPPER.readTree(response.body()).path("data").path("result");
                    if (rows.isArray() && rows.size() == 1
                            && rows.get(0).path("value").size() > 1
                            && rows.get(0).path("value").get(1).asDouble(Double.NaN) == expected) {
                        // Confirm sample is fresh after a scrape; Prometheus
                        // target health is separately queried via up.
                        return;
                    }
                }
            } catch (java.net.ConnectException ignored) {
                // Disposable Prometheus may still be starting.
            }
            Thread.sleep(500);
        }
        fail("OA-02 expected Prometheus sample " + expected + " for " + query);
    }

    private static void assertEventuallyPositive(HttpClient http, URI api, String promql)
            throws Exception {
        var url = URI.create(api.toString()
                + URLEncoder.encode(promql, StandardCharsets.UTF_8));
        JsonNode last = null;
        for (int attempt = 0; attempt < 35; attempt++) {
            try {
                var response = http.send(HttpRequest.newBuilder(url)
                                .timeout(Duration.ofSeconds(3)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    last = MAPPER.readTree(response.body());
                    var results = last.path("data").path("result");
                    if (results.isArray() && results.size() > 0
                            && results.get(0).path("value").size() > 1
                            && results.get(0).path("value").get(1).asDouble() > 0) return;
                }
            } catch (java.net.ConnectException ignored) {
                // Prometheus is not ready to accept queries yet.
            }
            Thread.sleep(500);
        }
        fail("Prometheus did not scrape the expected payment series: " + promql
                + " last=" + (last == null ? "unavailable" : last.toString()));
    }
}
