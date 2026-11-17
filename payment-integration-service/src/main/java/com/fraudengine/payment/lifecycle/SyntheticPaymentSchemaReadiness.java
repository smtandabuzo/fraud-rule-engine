package com.fraudengine.payment.lifecycle;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Read-only local synthetic payment startup gate. Prevents the TCP listener
 * binding against a persistent database whose Spec 09 tables are incomplete.
 * This verifies expected table/column presence, not permissions, constraints,
 * cryptographic provenance, migrations or production readiness.
 */
public final class SyntheticPaymentSchemaReadiness {
    private SyntheticPaymentSchemaReadiness() {}

    private static final Map<String, Set<String>> REQUIRED = Map.of(
            "payment_lifecycle", Set.of(
                    "payment_id", "terminal_id", "rrn", "stan", "original_de7",
                    "amount_minor", "currency_code", "processing_code",
                    "request_fingerprint", "authorization_status", "dispense_status",
                    "reversal_status", "issuer_response_code", "version"),
            "payment_recovery_work", Set.of(
                    "payment_id", "phase", "status", "processing_started", "processing_token"),
            "payment_original_routing", Set.of(
                    "payment_id", "acquiring_institution", "forwarding_institution",
                    "source_node", "original_mti"),
            "payment_reversal_attempt", Set.of(
                    "payment_id", "attempt_token", "request_fingerprint", "original_de90",
                    "status"),
            "payment_reversal_outcome_evidence", Set.of(
                    "payment_id", "attempt_token", "source_reference", "outcome",
                    "evidence_mac", "observed_at"));

    public static void verify(Connection connection) throws SQLException {
        Objects.requireNonNull(connection);
        if (!connection.isValid(3))
            throw new IllegalStateException("Synthetic payment database unavailable");
        var metadata = connection.getMetaData();
        for (var required : REQUIRED.entrySet()) {
            Set<String> present = new HashSet<>();
            try (var columns = metadata.getColumns(
                    connection.getCatalog(), "public", required.getKey(), null)) {
                while (columns.next()) present.add(columns.getString("COLUMN_NAME"));
            }
            if (!present.containsAll(required.getValue()))
                throw new IllegalStateException(
                        "Synthetic payment schema incomplete: missing required table/columns in "
                                + required.getKey() + "; apply reviewed local migration");
        }
    }
}
