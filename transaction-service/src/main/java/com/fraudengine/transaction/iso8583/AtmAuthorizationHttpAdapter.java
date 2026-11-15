package com.fraudengine.transaction.iso8583;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * Synthetic-only, explicitly configured client for the existing Spec 06 authenticated
 * JSON authorization endpoint. The internal Spec 06 0100 request is not an ISO
 * translation of the financial 0200 message; it is a subordinate authorization decision.
 * Never log the request body or credentials.
 */
public final class AtmAuthorizationHttpAdapter implements AtmAuthorizationDecisionPort {
    private final HttpClient client;
    private final ObjectMapper mapper;
    private final URI endpoint;
    private final String systemApiKey;
    private final Duration timeout;

    public AtmAuthorizationHttpAdapter(HttpClient client, ObjectMapper mapper,
                                       URI endpoint, String systemApiKey, Duration timeout) {
        this.client = Objects.requireNonNull(client);
        this.mapper = Objects.requireNonNull(mapper);
        this.endpoint = Objects.requireNonNull(endpoint);
        if (!"https".equalsIgnoreCase(endpoint.getScheme())
                && !("http".equalsIgnoreCase(endpoint.getScheme())
                    && "localhost".equalsIgnoreCase(endpoint.getHost())))
            throw new IllegalArgumentException("Synthetic authorization endpoint requires HTTPS or localhost");
        if (systemApiKey == null || systemApiKey.isBlank())
            throw new IllegalArgumentException("Missing synthetic SYSTEM API key");
        this.systemApiKey = systemApiKey;
        if (timeout == null || timeout.isZero() || timeout.isNegative())
            throw new IllegalArgumentException("Authorization timeout must be positive");
        this.timeout = timeout;
    }

    @Override
    public Decision authorize(AtmFinancialAuthorizationBoundary.AuthorizationIntent intent,
                              TrustedSimulationContext context) {
        Objects.requireNonNull(intent);
        Objects.requireNonNull(context);
        try {
            var request = Map.of(
                    "request", Map.of("mti", "0100", "processingCode", intent.processingCode(),
                            "amountMinorUnits", intent.amountMinorUnits(), "stan", intent.stan(),
                            "retrievalReferenceNumber", intent.rrn(), "terminalId", intent.terminalId(),
                            "currencyCode", intent.currencyCode()),
                    "context", Map.of("syntheticCustomerId", context.syntheticCustomerId(),
                            "syntheticAccountId", context.syntheticAccountId(),
                            "currencyAlpha", context.currencyAlpha(), "countryCode", context.countryCode(),
                            "occurredAt", context.occurredAt().toString(),
                            "simulatedAvailableMinorUnits", context.simulatedAvailableMinorUnits()));
            HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
                    .timeout(timeout).header("Content-Type", "application/json")
                    .header("X-API-Key", systemApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(request)))
                    .build();
            var response = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 400 || response.statusCode() == 409)
                throw new IllegalArgumentException("Invalid or conflicting synthetic authorization");
            if (response.statusCode() != 200)
                return new Decision(DecisionStatus.UNKNOWN, null);
            JsonNode body = mapper.readTree(response.body());
            if (!"0110".equals(body.path("mti").asText())
                    || !intent.stan().equals(body.path("stan").asText())
                    || !intent.rrn().equals(body.path("retrievalReferenceNumber").asText())
                    || !intent.terminalId().equals(body.path("terminalId").asText()))
                return new Decision(DecisionStatus.UNKNOWN, null);
            String code = body.path("responseCode").asText();
            if ("00".equals(code)) return new Decision(DecisionStatus.APPROVED, null);
            // Unavailable/indeterminate processing codes are not definitive declines.
            if ("91".equals(code) || "96".equals(code))
                return new Decision(DecisionStatus.UNKNOWN, null);
            if (code.matches("[0-9]{2}")) return new Decision(DecisionStatus.DECLINED, null);
            return new Decision(DecisionStatus.UNKNOWN, null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new Decision(DecisionStatus.UNKNOWN, null);
        } catch (IOException ex) {
            return new Decision(DecisionStatus.UNKNOWN, null);
        }
    }
}
