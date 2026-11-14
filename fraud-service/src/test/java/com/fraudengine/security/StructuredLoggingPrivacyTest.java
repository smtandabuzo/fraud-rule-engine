package com.fraudengine.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.logstash.logback.encoder.LogstashEncoder;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the JSON encoder's MDC allowlist behavior using an actual encoded log event.
 * The production XML configuration is reviewed separately; this test does not
 * certify message text, allowlisted values, or throwable redaction.
 */
class StructuredLoggingPrivacyTest {
    @Test
    void jsonEncoderOmitsUnexpectedMdcKeys() throws Exception {
        LoggerContext context = new LoggerContext();
        LogstashEncoder encoder = new LogstashEncoder();
        encoder.setContext(context);
        encoder.addIncludeMdcKeyName("traceId");
        encoder.addIncludeMdcKeyName("spanId");
        encoder.addIncludeMdcKeyName("clientName");
        encoder.addIncludeMdcKeyName("transactionId");
        encoder.addIncludeMdcKeyName("customerId");
        encoder.start();
        try {
            String sentinel = "synthetic-secret-payment-token-98765";
            LoggingEvent event = new LoggingEvent();
            event.setLoggerName("test.structured.logging");
            event.setLevel(Level.INFO);
            event.setMessage("safe operational message");
            event.setTimeStamp(System.currentTimeMillis());
            event.setMDCPropertyMap(Map.of(
                    "traceId", "safe-trace-id",
                    "unexpectedSensitiveField", sentinel));
            String json = new String(encoder.encode(event), StandardCharsets.UTF_8);
            JsonNode parsed = new ObjectMapper().readTree(json);
            assertThat(parsed.path("traceId").asText()).isEqualTo("safe-trace-id");
            assertThat(parsed.has("unexpectedSensitiveField")).isFalse();
            assertThat(json).doesNotContain(sentinel);
        } finally {
            encoder.stop();
            context.stop();
        }
    }
}
