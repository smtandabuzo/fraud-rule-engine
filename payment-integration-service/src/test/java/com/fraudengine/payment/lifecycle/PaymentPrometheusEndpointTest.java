package com.fraudengine.payment.lifecycle;

import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/** OA-02: real local HTTP exposition; no retained database, actor credentials or ISO frames. */
class PaymentPrometheusEndpointTest {
    @Test
    void publishesActualPaymentMetricsWithSafeLabelsAndStopsCleanly() throws Exception {
        var registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        try (var endpoint = PaymentPrometheusEndpoint.start(registry, "127.0.0.1", 0);
             var client = HttpClient.newHttpClient()) {
            var metrics = new PaymentIsoMetrics(registry);
            metrics.request(PaymentIsoMetrics.Message.AUTHORIZATION);
            metrics.response(PaymentIsoMetrics.Message.AUTHORIZATION, "00");
            metrics.duration(PaymentIsoMetrics.Message.AUTHORIZATION, 1_000_000);
            metrics.request(PaymentIsoMetrics.Message.REVERSAL);
            metrics.response(PaymentIsoMetrics.Message.REVERSAL, "00");
            metrics.authority(PaymentIsoMetrics.Operation.INQUIRE,
                    PaymentIsoMetrics.AuthorityOutcome.RECEIPT, 1_000_000);
            metrics.reconciliation(PaymentIsoMetrics.Reconciliation.CONFIRMED);
            metrics.replay(PaymentIsoMetrics.Phase.REVERSAL,
                    SyntheticPaymentLifecycle.Reversal.CONFIRMED);
            URI url = URI.create("http://127.0.0.1:" + endpoint.localPort() + "/metrics");
            var response = client.send(HttpRequest.newBuilder(url)
                    .timeout(Duration.ofSeconds(3)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("payment_iso_requests_total"));
            assertTrue(response.body().contains("payment_iso_responses_total"));
            assertTrue(response.body().contains("payment_iso_processing_seconds"));
            assertTrue(response.body().contains("payment_authority_operations_total"));
            assertTrue(response.body().contains("payment_reconciliation_total"));
            assertTrue(response.body().contains("payment_replays_total"));
            assertTrue(response.body().contains("mti=\"0420\""));
            assertTrue(response.body().contains("response_code=\"00\""));
            assertFalse(response.body().contains("synthetic-secret"));
            assertFalse(response.body().contains("rrn="));
            assertFalse(response.body().contains("payment_id="));
            assertEquals(405, client.send(HttpRequest.newBuilder(url)
                    .POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
        } finally {
            registry.close();
        }
    }

    @Test void rejectsUnrestrictedOrPublicBind() {
        var registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> PaymentPrometheusEndpoint.start(registry, "0.0.0.0", 0));
            assertThrows(IllegalArgumentException.class,
                    () -> PaymentPrometheusEndpoint.start(registry, "203.0.113.7", 0));
            assertThrows(IllegalArgumentException.class,
                    () -> PaymentPrometheusEndpoint.start(registry, "127.0.0.1", -1));
        } finally {
            registry.close();
        }
    }
}
