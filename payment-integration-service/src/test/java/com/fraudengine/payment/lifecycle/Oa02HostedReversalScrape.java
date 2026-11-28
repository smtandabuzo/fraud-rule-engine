package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A bounded, hosted-only witness: Prometheus observes the very same registry
 * used by the real independent-authority 0420/0430 reversal test.
 *
 * Scraped counters are NOT an authoritative payment ledger: the caller checks
 * signed authority/evidence uniqueness and durable lifecycle in PostgreSQL.
 */
final class Oa02HostedReversalScrape {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final URI PROMETHEUS = URI.create("http://127.0.0.1:9090/api/v1/query?query=");
    private Oa02HostedReversalScrape() {}

    static void awaitZeroBaseline(PrometheusMeterRegistry registry) throws Exception {
        // Scrape zero-valued, known bounded labels before issuing framed ISO 0420.
        // The subsequent counter delta must be meaningful as a Grafana rate.
        registry.counter("payment.iso.requests", "mti", "0420");
        registry.counter("payment.iso.responses", "mti", "0420", "response_code", "00");
        registry.counter("payment.authority.operations", "operation", "SUBMIT", "outcome", "RECEIPT");
        registry.counter("payment.reconciliation", "outcome", "CONFIRMED");
        registry.counter("payment.replays", "phase", "REVERSAL", "outcome", "CONFIRMED");
        try (HttpClient client = HttpClient.newHttpClient()) {
            awaitScrapedSample(client, "up{job=\"payment-integration\"}", 1.0);
            URI url = URI.create(PROMETHEUS + URLEncoder.encode(
                    "payment_iso_requests_total{job=\"payment-integration\",mti=\"0420\"}",
                    StandardCharsets.UTF_8));
            boolean seenZero = false;
            for (int n = 0; n < 25; n++) {
                HttpResponse<String> response = client.send(HttpRequest.newBuilder(url)
                        .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    var rows = JSON.readTree(response.body()).path("data").path("result");
                    if (rows.isArray() && rows.size() == 1
                            && rows.get(0).path("value").get(1).asDouble(Double.NaN) == 0.0) {
                        seenZero = true;
                        break;
                    }
                }
                Thread.sleep(1000);
            }
            if (!seenZero) throw new AssertionError("OA-02 missing real pre-reversal Prometheus zero baseline");
        }
    }

    static void verifyAndRecord(String rrn, UUID paymentId, PrometheusMeterRegistry registry)
            throws Exception {
        if (!"true".equals(System.getenv("GITHUB_ACTIONS"))
                || !"github-hosted".equals(System.getenv("RUNNER_ENVIRONMENT")))
            throw new IllegalStateException("OA-02 integrated evidence is limited to isolated hosted CI");
        if (registry == null || !rrn.matches("SYN[A-Z0-9]{9}") || paymentId == null)
            throw new IllegalArgumentException("Missing synthetic reversal correlation");

        // A real Prometheus scrape must observe the actual registry. Self-scrape
        // assertions or prefilled/static dashboard data cannot satisfy this gate.
        Map<String, Double> observed = new LinkedHashMap<>();
        var queries = Map.of(
                "scrape_up", "up{job=\"payment-integration\"}",
                "reversal_requests", "payment_iso_requests_total{job=\"payment-integration\",mti=\"0420\"}",
                "reversal_writes", "payment_iso_responses_total{job=\"payment-integration\",mti=\"0420\",response_code=\"00\"}",
                "authority_submissions", "payment_authority_operations_total{job=\"payment-integration\",operation=\"SUBMIT\",outcome=\"RECEIPT\"}",
                "reconciliation", "payment_reconciliation_total{job=\"payment-integration\",outcome=\"CONFIRMED\"}",
                "replays", "payment_replays_total{job=\"payment-integration\",phase=\"REVERSAL\",outcome=\"CONFIRMED\"}");
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
            for (var entry : queries.entrySet()) {
                double expectedMin = switch (entry.getKey()) {
                    case "reversal_requests" -> 3.0;
                    case "reversal_writes" -> 2.0; // Lost ack can prevent one write.
                    case "authority_submissions" -> 1.0;
                    case "reconciliation" -> 5.0; // One initial + four inquiries.
                    case "replays" -> 4.0;
                    default -> 1.0;
                };
                observed.put(entry.getKey(), awaitScrapedSample(client, entry.getValue(), expectedMin));
            }
            // Three real 5-second scrapes are necessary for meaningful Grafana
            // rate/increase series, rather than one instantaneous counter value.
            observed.put("reversal_scrape_samples", awaitScrapedSample(client,
                    "count_over_time(payment_iso_requests_total{job=\"payment-integration\",mti=\"0420\"}[2m])",
                    3.0));
        }
        // Only synthetic IDs and bounded aggregate summaries leave the test.
        Path output = Path.of("../frontend/reversal-evidence/oa02-payment-observability.json");
        Files.createDirectories(output.getParent());
        var report = new LinkedHashMap<String, Object>();
        report.put("status", "PASS");
        report.put("mode", "isolated-github-hosted-real-scrape");
        report.put("rrn", rrn);
        report.put("paymentId", paymentId.toString());
        report.put("note", "Payment/authority counters are aggregate JVM observations, not payment-identity-labelled ledger entries");
        report.put("queried_samples", observed);
        report.put("checkout", System.getenv().getOrDefault("GITHUB_SHA", "unknown"));
        Files.writeString(output, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report) + "\n",
                StandardCharsets.UTF_8);
        System.out.println("OA-02 PASS same-run Prometheus payment scrape and authoritative synthetic reversal SQL; rrn=" + rrn);
    }

    private static double awaitScrapedSample(HttpClient client, String promql, double min)
            throws Exception {
        URI uri = URI.create(PROMETHEUS + URLEncoder.encode(promql, StandardCharsets.UTF_8));
        String safe = promql.substring(0, promql.indexOf('{'));
        for (int attempt = 0; attempt < 30; attempt++) {
            try {
                var response = client.send(HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    JsonNode root = JSON.readTree(response.body());
                    JsonNode rows = root.path("data").path("result");
                    if ("success".equals(root.path("status").asText()) && rows.isArray() && rows.size() == 1) {
                        double value = rows.get(0).path("value").get(1).asDouble(Double.NaN);
                        if (Double.isFinite(value) && value >= min) return value;
                    }
                }
            } catch (IOException ignored) {
                // Host exporter/Prometheus readiness may lag a bounded scrape interval.
            }
            Thread.sleep(1000L);
        }
        throw new AssertionError("OA-02 expected real Prometheus sample >= " + min + ": " + safe);
    }
}
