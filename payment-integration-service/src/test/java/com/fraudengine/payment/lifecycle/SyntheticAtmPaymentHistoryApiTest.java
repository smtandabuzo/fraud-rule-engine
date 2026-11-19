package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SyntheticAtmPaymentHistoryApiTest {
    private static final String SECRET = "test-only-atm-payment-history-token-at-least-32-bytes";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void rejectsInvalidBoundsAndRrns() {
        assertEquals(50, SyntheticAtmPaymentHistoryApi.parseLimit(null));
        assertEquals(2, SyntheticAtmPaymentHistoryApi.parseLimit("2"));
        assertThrows(IllegalArgumentException.class, () -> SyntheticAtmPaymentHistoryApi.parseLimit("51"));
        assertThrows(IllegalArgumentException.class, () -> SyntheticAtmPaymentHistoryApi.parseLimit("0"));
        assertThrows(IllegalArgumentException.class, () -> SyntheticAtmPaymentHistoryApi.parseLimit("2;DROP"));
        assertEquals("SYN000000001", SyntheticAtmPaymentHistoryApi.parseRrn("SYN000000001"));
        assertThrows(IllegalArgumentException.class, () -> SyntheticAtmPaymentHistoryApi.parseRrn("BAD"));
        assertThrows(IllegalArgumentException.class, () -> new SyntheticAtmPaymentHistoryApi(null, "short"));
    }

    @Test
    void readsCommittedPaymentRowsWithoutLeakingFingerprintsAndRequiresToken() throws Exception {
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            var db = new PGSimpleDataSource();
            db.setURL(postgres.getJdbcUrl());
            db.setUser(postgres.getUsername());
            db.setPassword(postgres.getPassword());
            var id = UUID.randomUUID();
            var secondId = UUID.randomUUID();
            try (Connection c = db.getConnection(); var s = c.createStatement()) {
                s.execute("""
                    CREATE TABLE payment_lifecycle(
                     payment_id UUID PRIMARY KEY, terminal_id VARCHAR(8),rrn VARCHAR(12),
                     stan INTEGER,amount_minor BIGINT,authorization_status VARCHAR(16),
                     issuer_response_code CHAR(2),dispense_status VARCHAR(16),
                     reversal_status VARCHAR(16),request_fingerprint VARCHAR(64),
                     created_at TIMESTAMPTZ DEFAULT now(),updated_at TIMESTAMPTZ DEFAULT now())
                    """);
                s.execute("""
                    CREATE TABLE payment_atm_fraud_evidence (
                     payment_id UUID PRIMARY KEY REFERENCES payment_lifecycle(payment_id),
                     correlation_id UUID NOT NULL, evaluated_at TIMESTAMPTZ NOT NULL,
                     policy_version VARCHAR(16) NOT NULL, final_verdict VARCHAR(16) NOT NULL,
                     rule_outcomes JSONB NOT NULL)
                    """);
                s.execute("""
                    INSERT INTO payment_lifecycle(payment_id,terminal_id,rrn,stan,amount_minor,
                      authorization_status,issuer_response_code,dispense_status,reversal_status,request_fingerprint)
                    VALUES ('%s','ATM00001','SYN000000909',909,75000,'APPROVED','00',
                            'NOT_STARTED','NOT_REQUIRED','SECRET-FINGERPRINT-NEVER-EXPOSE')
                    """.formatted(id));
                s.execute("""
                    INSERT INTO payment_lifecycle(payment_id,terminal_id,rrn,stan,amount_minor,
                      authorization_status,issuer_response_code,dispense_status,reversal_status,request_fingerprint)
                    VALUES ('%s','ATM00001','SYN000000910',910,75000,'APPROVED','00',
                            'NOT_STARTED','NOT_REQUIRED','SECOND-FINGERPRINT-NEVER-EXPOSE')
                    """.formatted(secondId));
            }
            var api = new SyntheticAtmPaymentHistoryApi(db, SECRET);
            var server = api.start(new InetSocketAddress("127.0.0.1", 0));
            try {
                var client = HttpClient.newHttpClient();
                var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                        + "/internal/atm/payments?limit=20&rrn=SYN000000909");
                var unauthorized = client.send(HttpRequest.newBuilder(url).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(401, unauthorized.statusCode());
                var response = client.send(HttpRequest.newBuilder(url)
                        .header("Authorization", "Bearer " + SECRET).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                JsonNode records = JSON.readTree(response.body()).path("payments");
                assertEquals(1, records.size());
                assertEquals("SYN000000909", records.get(0).path("rrn").asText());
                assertEquals("APPROVED", records.get(0).path("authorizationStatus").asText());
                assertEquals("00", records.get(0).path("issuerResponseCode").asText());
                assertEquals("UNAVAILABLE", records.get(0).path("fraudEvaluation").path("availability").asText());
                assertTrue(records.get(0).path("createdAt").isTextual());
                try (Connection c = db.getConnection(); var insert = c.prepareStatement("""
                    INSERT INTO payment_atm_fraud_evidence
                    (payment_id,correlation_id,evaluated_at,policy_version,final_verdict,rule_outcomes)
                    VALUES (?,'11111111-1111-4111-8111-111111111111',now(),'ATM-V1','APPROVED',
                        '[{"ruleName":"AMOUNT_THRESHOLD","triggered":false},
                          {"ruleName":"TIME_OF_DAY","triggered":false},
                          {"ruleName":"COUNTRY_BLOCKLIST","triggered":false}]'::jsonb)
                    """)) {
                    insert.setObject(1, id);
                    assertEquals(1, insert.executeUpdate());
                }
                var withEvidence = client.send(HttpRequest.newBuilder(url)
                        .header("Authorization", "Bearer " + SECRET).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, withEvidence.statusCode());
                var fraud = JSON.readTree(withEvidence.body()).path("payments").get(0).path("fraudEvaluation");
                assertEquals("PERSISTED", fraud.path("availability").asText());
                assertEquals("11111111-1111-4111-8111-111111111111", fraud.path("correlationId").asText());
                assertEquals(3, fraud.path("ruleResults").size());
                assertEquals("APPROVED", fraud.path("finalDecision").asText());
                // Evidence for payment A must not be exposed as evidence for payment B.
                var otherUrl = URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                        + "/internal/atm/payments?limit=20&rrn=SYN000000910");
                var otherResponse = client.send(HttpRequest.newBuilder(otherUrl)
                        .header("Authorization", "Bearer " + SECRET).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, otherResponse.statusCode());
                JsonNode otherPayments = JSON.readTree(otherResponse.body()).path("payments");
                assertEquals(1, otherPayments.size());
                assertEquals(secondId.toString(), otherPayments.get(0).path("paymentId").asText());
                assertEquals("UNAVAILABLE", otherPayments.get(0).path("fraudEvaluation")
                        .path("availability").asText());
                assertFalse(otherResponse.body().contains("11111111-1111-4111-8111-111111111111"),
                        "Evidence associated with another payment must not be exposed");
                assertFalse(otherResponse.body().contains("SECOND-FINGERPRINT"));
                assertFalse(response.body().contains("SECRET-FINGERPRINT"));
                assertFalse(response.body().contains("request_fingerprint"));
                var invalid = client.send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                                + "/internal/atm/payments?limit=500"))
                        .header("Authorization", "Bearer " + SECRET).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(400, invalid.statusCode());
            } finally {
                server.stop(0);
            }
        }
    }
}
