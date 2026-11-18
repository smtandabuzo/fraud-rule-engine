package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Separate ATM-only V2 fraud assessment client. Never calls merchant V1, never
 * supplies fabricated MCC/merchant fields, and never treats transport uncertainty
 * as approval. The API key MUST identify a least-privilege SYSTEM principal.
 *
 * The client alone does not establish trusted terminal metadata; the enclosing
 * payment server must independently resolve that provenance before invocation.
 */
public final class AuthenticatedAtmFraudHttpClient implements SyntheticAtmFraudGate.Client {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = Logger.getLogger(AuthenticatedAtmFraudHttpClient.class.getName());
    private final HttpClient http;
    private final URI endpoint;
    private final String systemApiKey;

    public AuthenticatedAtmFraudHttpClient(URI endpoint, String systemApiKey) {
        Objects.requireNonNull(endpoint);
        if (!"/api/v2/atm/assessments".equals(endpoint.getPath())
                || endpoint.getQuery() != null || endpoint.getFragment() != null
                || endpoint.getRawUserInfo() != null || endpoint.getHost() == null)
            throw new IllegalArgumentException("Invalid ATM-only fraud endpoint");
        boolean https = "https".equalsIgnoreCase(endpoint.getScheme());
        boolean localHttp = "http".equalsIgnoreCase(endpoint.getScheme())
                && ("127.0.0.1".equals(endpoint.getHost())
                    || "localhost".equalsIgnoreCase(endpoint.getHost()));
        if (!https && !localHttp)
            throw new IllegalArgumentException("Fraud API must use HTTPS (HTTP only on loopback)");
        if (systemApiKey == null || systemApiKey.isBlank()
                || systemApiKey.indexOf('\r') >= 0 || systemApiKey.indexOf('\n') >= 0)
            throw new IllegalArgumentException("Missing SYSTEM API credential");
        this.endpoint=endpoint;
        this.systemApiKey=systemApiKey;
        this.http=HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public SyntheticAtmFraudGate.Verdict assess(
            SyntheticAtmFraudGate.Assessment assessment, Duration deadline) throws Exception {
        return call(assessment, deadline, false).verdict();
    }

    @Override
    public SyntheticAtmFraudGate.Evidence assessWithEvidence(
            SyntheticAtmFraudGate.Assessment assessment, Duration deadline) throws Exception {
        return call(assessment, deadline, true).evidence();
    }

    private record Received(SyntheticAtmFraudGate.Verdict verdict, SyntheticAtmFraudGate.Evidence evidence) {}
    private Received call(SyntheticAtmFraudGate.Assessment assessment, Duration deadline, boolean detailed)
            throws Exception {
        Objects.requireNonNull(assessment);
        if (deadline == null || deadline.isZero() || deadline.isNegative()
                || deadline.compareTo(Duration.ofSeconds(30)) > 0)
            throw new IllegalArgumentException("Invalid assessment deadline");
        var command = assessment.command();
        var trusted = assessment.context();
        var fields = Map.of(
                "terminalId", command.terminalId(),
                "accountId", trusted.syntheticAccountId(),
                "customerId", trusted.syntheticCustomerId(),
                "terminalCountryCode", trusted.terminalCountryCode(),
                "amountMinor", command.amountMinorUnits(),
                "occurredAt", Instant.now().toString());
        String correlationId = UUID.randomUUID().toString();
        LOG.info("atmFraudAssessment=REQUEST correlationId=" + correlationId);
        var request = HttpRequest.newBuilder(endpoint)
                .timeout(deadline)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-API-Key", systemApiKey)
                .header("X-Correlation-ID", correlationId)
                .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(fields)))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > 4096) {
            LOG.info("atmFraudAssessment=UNAVAILABLE correlationId=" + correlationId
                    + " httpStatus=" + response.statusCode());
            return new Received(SyntheticAtmFraudGate.Verdict.UNAVAILABLE, null);
        }
        JsonNode body = JSON.readTree(response.body());
        if (body == null || !body.isObject()
                || !"ATM-V1".equals(body.path("policyVersion").asText())
                || !body.path("verdict").isTextual())
            return new Received(SyntheticAtmFraudGate.Verdict.UNAVAILABLE, null);
        var verdict = switch (body.path("verdict").asText()) {
            case "APPROVED" -> SyntheticAtmFraudGate.Verdict.APPROVED;
            case "BLOCKED" -> SyntheticAtmFraudGate.Verdict.BLOCKED;
            case "UNAVAILABLE" -> SyntheticAtmFraudGate.Verdict.UNAVAILABLE;
            default -> SyntheticAtmFraudGate.Verdict.UNAVAILABLE;
        };
        LOG.info("atmFraudAssessment=" + verdict + " correlationId=" + correlationId);
        if (!detailed) return new Received(verdict, null);
        try {
            if (body.size() != 5
                    || !correlationId.equals(body.path("correlationId").asText())
                    || !body.path("evaluatedAt").isTextual()
                    || !body.path("ruleResults").isArray()
                    || body.path("ruleResults").size() > 3)
                return new Received(SyntheticAtmFraudGate.Verdict.UNAVAILABLE, null);
            var rules = new java.util.ArrayList<SyntheticAtmFraudGate.RuleOutcome>();
            for (JsonNode rule : body.path("ruleResults")) {
                if (!rule.isObject() || rule.size() != 2
                        || !rule.path("ruleName").isTextual() || !rule.path("triggered").isBoolean())
                    return new Received(SyntheticAtmFraudGate.Verdict.UNAVAILABLE, null);
                rules.add(new SyntheticAtmFraudGate.RuleOutcome(
                        rule.path("ruleName").asText(), rule.path("triggered").asBoolean()));
            }
            var evidence = new SyntheticAtmFraudGate.Evidence(correlationId,
                    Instant.parse(body.path("evaluatedAt").asText()), "ATM-V1", verdict, rules);
            return new Received(verdict, evidence);
        } catch (RuntimeException invalid) {
            return new Received(SyntheticAtmFraudGate.Verdict.UNAVAILABLE, null);
        }
    }
}
