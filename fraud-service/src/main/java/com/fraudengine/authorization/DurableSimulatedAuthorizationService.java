package com.fraudengine.authorization;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

/**
 * PostgreSQL-backed synthetic response replay. The transaction-scoped advisory lock
 * serializes the same replay key before evaluating fraud or writing the outbox.
 * This is not a real issuer, funds ledger, or ISO 8583 wire implementation.
 */
@Service
public class DurableSimulatedAuthorizationService {
    private final SimulatedAuthorizationWorkflow workflow;
    private final AuthorizationReplayRepository repository;
    private final JdbcTemplate jdbcTemplate;

    public DurableSimulatedAuthorizationService(SimulatedAuthorizationWorkflow workflow,
                                                AuthorizationReplayRepository repository,
                                                JdbcTemplate jdbcTemplate) {
        this.workflow = workflow;
        this.repository = repository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public IsoAuthorizationResponse authorize(IsoAuthorizationRequest request,
            SimulatedAuthorizationWorkflow.SimulationContext context) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        String key = AuthorizationReplayIdentity.key(request);
        String requestFingerprint = AuthorizationReplayIdentity.fingerprint(request);
        String contextFingerprint = fingerprintContext(context);

        long lockId = ByteBuffer.wrap(sha256(key)).getLong();
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            try (var statement = connection.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
                statement.setLong(1, lockId);
                statement.execute();
            }
            return null;
        });

        var previous = repository.findById(key);
        if (previous.isPresent()) {
            var snapshot = previous.get();
            if (!snapshot.getRequestFingerprint().equals(requestFingerprint)
                    || !snapshot.getContextFingerprint().equals(contextFingerprint)) {
                throw new IllegalStateException("Authorization replay identity collision");
            }
            return IsoAuthorizationResponse.from(request, snapshot.getResponseCode());
        }

        // The existing @Transactional fraud evaluation joins this transaction; its
        // evaluation and outbox rows commit together with this response snapshot.
        IsoAuthorizationResponse response = workflow.authorize(request, context);
        repository.saveAndFlush(new AuthorizationReplayEntity(key, requestFingerprint,
                contextFingerprint, response.responseCode(), Instant.now()));
        return response;
    }

    static String fingerprintContext(SimulatedAuthorizationWorkflow.SimulationContext context) {
        StringBuilder value = new StringBuilder();
        for (String field : new String[] {context.syntheticCustomerId(),
                context.syntheticAccountId(), context.currencyAlpha(), context.countryCode(),
                context.occurredAt().toString(), Long.toString(context.simulatedAvailableMinorUnits())}) {
            value.append(field.length()).append(':').append(field);
        }
        return HexFormat.of().formatHex(sha256(value.toString()));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
