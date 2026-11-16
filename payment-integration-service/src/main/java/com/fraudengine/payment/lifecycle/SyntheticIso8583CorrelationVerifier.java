package com.fraudengine.payment.lifecycle;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

/**
 * Inspection-only strict synthetic ISO 8583 transaction correlation.
 * Checks immutable persisted payment attributes and independently configured routing
 * context. The routing expectation MUST come from a trusted acquiring configuration,
 * never from the same untrusted issuer observation being validated.
 *
 * No issuer invocation, financial lifecycle mutation, or authorization decision.
 * This does not parse ISO 8583 wire messages or validate a real network MAC.
 */
public final class SyntheticIso8583CorrelationVerifier {
    private final DataSource dataSource;

    public SyntheticIso8583CorrelationVerifier(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    /**
     * Routing context disambiguates reused STAN/RRN across acquirers and channels.
     * Real network integrations need channel-specific field mappings and a trusted
     * original transaction year/window; DE7 contains only MMDDhhmmss.
     */
    public record RoutingContext(String acquiringInstitution, String forwardingInstitution,
                                 String sourceNode, String originalMti) {
        public RoutingContext {
            if (acquiringInstitution == null || !acquiringInstitution.matches("[A-Z0-9]{1,16}")
                    || forwardingInstitution == null
                    || !forwardingInstitution.matches("[A-Z0-9]{1,16}")
                    || sourceNode == null || !sourceNode.matches("[A-Z0-9_-]{1,32}")
                    || !"0100".equals(originalMti))
                throw new IllegalArgumentException("Invalid synthetic ISO routing context");
        }
    }

    /** Values from a read-only trusted synthetic issuer inquiry observation. */
    public record Observation(UUID paymentId, String terminalId, String rrn, int stan,
                              String originalDe7, long amountMinor, String currency,
                              String processingCode, RoutingContext routing,
                              String requestFingerprint) {
        public Observation {
            Objects.requireNonNull(paymentId);
            Objects.requireNonNull(routing);
            new SyntheticPaymentCommand(terminalId,rrn,stan,originalDe7,amountMinor,
                    currency,processingCode);
            if (requestFingerprint == null || !requestFingerprint.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid request fingerprint");
        }
    }

    public static final class CorrelationMismatchException extends RuntimeException {
        public CorrelationMismatchException() {
            super("Synthetic ISO 8583 transaction correlation absent or mismatched");
        }
    }

    /**
     * Strict recovery entry: route MUST have been captured during initial acquisition.
     * Missing snapshots fail closed and MUST NOT be filled by a recovery worker.
     * This method is inspection-only and does not authenticate the source.
     */
    public void requirePersistedCorrelated(Observation observation) throws SQLException {
        Objects.requireNonNull(observation);
        var recorded=new JdbcOriginalPaymentRoutingRepository(dataSource)
                .find(observation.paymentId()).orElseThrow(CorrelationMismatchException::new);
        requireCorrelated(observation,recorded);
    }

    /**
     * Deterministically compare external observation with stored immutable payment
     * identity and independent trusted routing context. Caller must separately prove
     * upstream provenance and that the observed fields were signed together.
     */
    public void requireCorrelated(Observation observation, RoutingContext trustedExpectedRoute)
            throws SQLException {
        Objects.requireNonNull(observation);
        Objects.requireNonNull(trustedExpectedRoute);
        if (!trustedExpectedRoute.equals(observation.routing()))
            throw new CorrelationMismatchException();
        String sql = """
                SELECT terminal_id,rrn,stan,original_de7,amount_minor,currency_code,
                       processing_code,request_fingerprint
                  FROM payment_lifecycle WHERE payment_id=?
                """;
        try(var connection=dataSource.getConnection();
            var statement=connection.prepareStatement(sql)) {
            statement.setObject(1,observation.paymentId());
            try(var row=statement.executeQuery()) {
                if (!row.next()
                        || !observation.terminalId().equals(row.getString("terminal_id"))
                        || !observation.rrn().equals(row.getString("rrn"))
                        || observation.stan()!=row.getInt("stan")
                        || !observation.originalDe7().equals(row.getString("original_de7").trim())
                        || observation.amountMinor()!=row.getLong("amount_minor")
                        || !observation.currency().equals(row.getString("currency_code").trim())
                        || !observation.processingCode().equals(row.getString("processing_code").trim())
                        || !observation.requestFingerprint().equals(row.getString("request_fingerprint")))
                    throw new CorrelationMismatchException();
            }
        }
    }
}
