package com.fraudengine.payment.lifecycle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * Isolated, synthetic-only, read-only payment-lifecycle query boundary.
 * No raw ISO messages, account/card information, fingerprints, or write methods.
 * This service is private to the local payment-demo network and uses a distinct
 * server-side BFF credential. It is NOT a production payment or issuer service.
 */
public final class SyntheticAtmPaymentHistoryApi {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String QUERY = """
            SELECT p.payment_id,p.terminal_id,p.rrn,p.stan,p.amount_minor,p.authorization_status,
                   p.issuer_response_code,p.dispense_status,p.reversal_status,p.created_at,p.updated_at,
                   e.correlation_id,e.evaluated_at,e.policy_version,e.final_verdict,e.rule_outcomes
              FROM payment_lifecycle p
              LEFT JOIN payment_atm_fraud_evidence e ON e.payment_id = p.payment_id
             WHERE (? IS NULL OR p.rrn = ?)
             ORDER BY p.updated_at DESC,p.payment_id DESC
             LIMIT ?
            """;
    private final DataSource database;
    private final byte[] expectedToken;

    public SyntheticAtmPaymentHistoryApi(DataSource database, String token) {
        if (token == null || token.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("Payment-history service token must be >= 32 bytes");
        }
        this.database = database;
        this.expectedToken = token.getBytes(StandardCharsets.UTF_8);
    }

    static int parseLimit(String value) {
        if (value == null) return 50;
        if (!value.matches("[0-9]{1,2}")) throw new IllegalArgumentException("Invalid limit");
        int limit = Integer.parseInt(value);
        if (limit < 1 || limit > 50) throw new IllegalArgumentException("Limit outside 1..50");
        return limit;
    }

    static String parseRrn(String value) {
        if (value == null) return null;
        if (!value.matches("[A-Z0-9]{12}")) throw new IllegalArgumentException("Invalid synthetic RRN");
        return value;
    }

    public List<Map<String, Object>> findPayments(int limit, String rrn) throws Exception {
        var rows = new ArrayList<Map<String, Object>>();
        try (Connection connection = database.getConnection()) {
            connection.setReadOnly(true);
            try (PreparedStatement ps = connection.prepareStatement(QUERY)) {
                ps.setString(1, rrn);
                ps.setString(2, rrn);
                ps.setInt(3, limit);
                ps.setQueryTimeout(5);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        var row = new LinkedHashMap<String, Object>();
                        row.put("paymentId", rs.getObject("payment_id").toString());
                        row.put("terminalId", rs.getString("terminal_id"));
                        row.put("rrn", rs.getString("rrn"));
                        row.put("stan", rs.getInt("stan"));
                        row.put("amountMinor", rs.getLong("amount_minor"));
                        row.put("authorizationStatus", rs.getString("authorization_status"));
                        // Null for fraud declines and unresolved outcomes; do NOT infer ISO 05/91.
                        row.put("issuerResponseCode", rs.getString("issuer_response_code"));
                        row.put("dispenseStatus", rs.getString("dispense_status"));
                        row.put("reversalStatus", rs.getString("reversal_status"));
                        row.put("createdAt", rs.getObject("created_at", OffsetDateTime.class).toString());
                        row.put("updatedAt", rs.getObject("updated_at", OffsetDateTime.class).toString());
                        var correlation = rs.getObject("correlation_id");
                        var evidence = new LinkedHashMap<String, Object>();
                        if (correlation == null) {
                            evidence.put("availability", "UNAVAILABLE");
                            evidence.put("source", "NO_PERSISTED_ATM_EVIDENCE");
                        } else {
                            evidence.put("availability", "PERSISTED");
                            evidence.put("source", "payment_atm_fraud_evidence");
                            evidence.put("correlationId", correlation.toString());
                            evidence.put("evaluatedAt", rs.getObject("evaluated_at", OffsetDateTime.class).toString());
                            evidence.put("policyVersion", rs.getString("policy_version"));
                            evidence.put("finalDecision", rs.getString("final_verdict"));
                            evidence.put("ruleResults", JSON.readTree(rs.getString("rule_outcomes")));
                        }
                        row.put("fraudEvaluation", evidence);
                        rows.add(row);
                    }
                }
            }
        }
        return rows;
    }

    public HttpServer start(InetSocketAddress bind) throws IOException {
        HttpServer server = HttpServer.create(bind, 0);
        server.setExecutor(command -> Thread.startVirtualThread(command));
        server.createContext("/healthz", exchange -> {
            if (!"GET".equals(exchange.getRequestMethod())) { respond(exchange, 405, Map.of("error", "METHOD_NOT_ALLOWED")); return; }
            respond(exchange, 200, Map.of("status", "UP"));
        });
        server.createContext("/internal/atm/payments", exchange -> {
            try {
                if (!"GET".equals(exchange.getRequestMethod())) {
                    respond(exchange, 405, Map.of("error", "METHOD_NOT_ALLOWED")); return;
                }
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                byte[] supplied = auth != null && auth.startsWith("Bearer ")
                        ? auth.substring(7).getBytes(StandardCharsets.UTF_8) : new byte[0];
                if (!MessageDigest.isEqual(expectedToken, supplied)) {
                    respond(exchange, 401, Map.of("error", "UNAUTHORIZED")); return;
                }
                if (!"/internal/atm/payments".equals(exchange.getRequestURI().getPath())) {
                    respond(exchange, 404, Map.of("error", "NOT_FOUND")); return;
                }
                var options = new LinkedHashMap<String, String>();
                String raw = exchange.getRequestURI().getRawQuery();
                if (raw != null) {
                    for (String part : raw.split("&", -1)) {
                        String[] pair = part.split("=", 2);
                        String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
                        if (!List.of("limit", "rrn").contains(key) || options.containsKey(key) || pair.length != 2)
                            throw new IllegalArgumentException("Unexpected parameter");
                        options.put(key, URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
                    }
                }
                int limit = parseLimit(options.get("limit"));
                String rrn = parseRrn(options.get("rrn"));
                respond(exchange, 200, Map.of("source", "payment_lifecycle", "payments", findPayments(limit, rrn)));
            } catch (IllegalArgumentException ex) {
                respond(exchange, 400, Map.of("error", "INVALID_QUERY"));
            } catch (Exception ex) {
                // Never expose JDBC credentials, SQL, internal addresses or payment payloads.
                System.err.println("Payment history temporarily unavailable: " + ex.getClass().getSimpleName());
                respond(exchange, 503, Map.of("error", "PAYMENT_HISTORY_UNAVAILABLE"));
            }
        });
        server.start();
        return server;
    }

    private static void respond(HttpExchange exchange, int status, Map<String, ?> body) throws IOException {
        byte[] json = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, json.length);
        try (var stream = exchange.getResponseBody()) { stream.write(json); }
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing " + key);
        return value;
    }

    public static void main(String[] args) throws Exception {
        var ds = new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        int port = Integer.parseInt(System.getenv().getOrDefault("PAYMENT_HISTORY_PORT", "19091"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid payment history port");
        var api = new SyntheticAtmPaymentHistoryApi(ds, required("PAYMENT_HISTORY_API_TOKEN"));
        HttpServer server = api.start(new InetSocketAddress("0.0.0.0", port));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
        System.out.println("Synthetic ATM payment history API started on private port " + port);
        new CountDownLatch(1).await();
    }
}
