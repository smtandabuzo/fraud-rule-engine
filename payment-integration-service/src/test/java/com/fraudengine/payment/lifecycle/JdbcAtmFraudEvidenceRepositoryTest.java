package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class JdbcAtmFraudEvidenceRepositoryTest {
    private static SyntheticAtmFraudGate.Evidence evidence(String correlation, SyntheticAtmFraudGate.Verdict verdict,
                                                             List<SyntheticAtmFraudGate.RuleOutcome> rules) {
        return new SyntheticAtmFraudGate.Evidence(correlation, Instant.parse("2026-11-18T17:30:00Z"),
                "ATM-V1", verdict, rules);
    }

    @Test void paymentAssociationIsImmutableAndMissingEvidenceIsNotFabricated() throws Exception {
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            var db = new PGSimpleDataSource();
            db.setURL(postgres.getJdbcUrl());
            db.setUser(postgres.getUsername());
            db.setPassword(postgres.getPassword());
            UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID();
            try (var c = db.getConnection(); var s = c.createStatement()) {
                s.execute("CREATE TABLE payment_lifecycle(payment_id UUID PRIMARY KEY)");
                s.execute("""
                    CREATE TABLE payment_atm_fraud_evidence (
                      payment_id UUID PRIMARY KEY REFERENCES payment_lifecycle(payment_id),
                      correlation_id UUID UNIQUE NOT NULL, evaluated_at TIMESTAMPTZ NOT NULL,
                      policy_version VARCHAR(16), final_verdict VARCHAR(16), rule_outcomes JSONB)
                    """);
                s.execute("INSERT INTO payment_lifecycle(payment_id) VALUES ('" + p1 + "'),('" + p2 + "')");
            }
            var repo = new JdbcAtmFraudEvidenceRepository(db);
            var rules = List.of(
                    new SyntheticAtmFraudGate.RuleOutcome("AMOUNT_THRESHOLD", false),
                    new SyntheticAtmFraudGate.RuleOutcome("TIME_OF_DAY", false),
                    new SyntheticAtmFraudGate.RuleOutcome("COUNTRY_BLOCKLIST", false));
            String trace = UUID.randomUUID().toString();
            // A transaction's evidence must not reference a payment that does not exist.
            UUID nonexistentPayment = UUID.randomUUID();
            assertThrows(java.sql.SQLException.class, () ->
                    repo.record(nonexistentPayment, evidence(UUID.randomUUID().toString(),
                            SyntheticAtmFraudGate.Verdict.APPROVED, rules)),
                    "Database foreign key must reject orphan evaluation evidence");

            repo.record(p1, evidence(trace, SyntheticAtmFraudGate.Verdict.APPROVED, rules));
            assertThrows(java.sql.SQLException.class, () ->
                    repo.record(p1, evidence(UUID.randomUUID().toString(),
                            SyntheticAtmFraudGate.Verdict.APPROVED, rules)),
                    "Existing payment evidence must never be overwritten");
            assertThrows(java.sql.SQLException.class, () ->
                    repo.record(p2, evidence(trace, SyntheticAtmFraudGate.Verdict.APPROVED, rules)),
                    "One correlation must not be associated with another payment");
            assertThrows(java.sql.SQLException.class, () ->
                    repo.record(p2, evidence(UUID.randomUUID().toString(),
                            SyntheticAtmFraudGate.Verdict.APPROVED, List.of())),
                    "An approved verdict cannot pretend unexecuted rules passed");
            try (var c = db.getConnection(); var s = c.createStatement();
                 var rs = s.executeQuery("SELECT payment_id,final_verdict,rule_outcomes FROM payment_atm_fraud_evidence")) {
                assertTrue(rs.next());
                assertEquals(p1, rs.getObject("payment_id"));
                assertEquals("APPROVED", rs.getString("final_verdict"));
                assertTrue(rs.getString("rule_outcomes").contains("AMOUNT_THRESHOLD"));
                assertFalse(rs.next());
            }
        }
    }
}
