package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.ObjectMapper;
import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/** Immutable, payment-keyed synthetic ATM fraud evidence; no card or account fields. */
public final class JdbcAtmFraudEvidenceRepository {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final DataSource database;
    public JdbcAtmFraudEvidenceRepository(DataSource database) {
        this.database = Objects.requireNonNull(database);
    }

    public void record(UUID paymentId, SyntheticAtmFraudGate.Evidence evidence) throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(evidence);
        if (!evidence.correlationId().matches("[a-f0-9]{8}-[a-f0-9]{4}-[1-8][a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")
                || !"ATM-V1".equals(evidence.policyVersion())
                || evidence.ruleResults().size() > 3
                || evidence.ruleResults().stream().anyMatch(r -> !java.util.Set.of(
                    "AMOUNT_THRESHOLD","TIME_OF_DAY","COUNTRY_BLOCKLIST").contains(r.ruleName()))
                || evidence.ruleResults().stream().map(SyntheticAtmFraudGate.RuleOutcome::ruleName).distinct().count()
                    != evidence.ruleResults().size()
                || (evidence.verdict() == SyntheticAtmFraudGate.Verdict.APPROVED
                    && (evidence.ruleResults().size() != 3 || evidence.ruleResults().stream().anyMatch(SyntheticAtmFraudGate.RuleOutcome::triggered)))
                || (evidence.verdict() == SyntheticAtmFraudGate.Verdict.BLOCKED
                    && evidence.ruleResults().stream().noneMatch(SyntheticAtmFraudGate.RuleOutcome::triggered))) {
            throw new SQLException("Invalid ATM fraud evidence");
        }
        final String json;
        try { json = JSON.writeValueAsString(evidence.ruleResults()); }
        catch (Exception ex) { throw new SQLException("Could not serialize ATM evidence"); }
        try (var connection = database.getConnection();
             var statement = connection.prepareStatement("""
                 INSERT INTO payment_atm_fraud_evidence
                     (payment_id,correlation_id,evaluated_at,policy_version,final_verdict,rule_outcomes)
                 VALUES (?,?,?,?,?,?::jsonb)
                 ON CONFLICT (payment_id) DO NOTHING
                 """)) {
            statement.setObject(1, paymentId);
            statement.setObject(2, UUID.fromString(evidence.correlationId()));
            statement.setObject(3, java.sql.Timestamp.from(evidence.evaluatedAt()));
            statement.setString(4, evidence.policyVersion());
            statement.setString(5, evidence.verdict().name());
            statement.setString(6, json);
            if (statement.executeUpdate() != 1)
                throw new SQLException("Conflicting or duplicate ATM evaluation evidence");
        }
    }
}
