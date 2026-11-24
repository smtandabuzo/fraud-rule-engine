package com.fraudengine.gateway.filter;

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

/** Tests the same explicit MDC allowlist used by gateway JSON logging. */
class GatewayStructuredLoggingPrivacyTest {
    @Test
    void jsonEncoderIncludesTraceContextButNotUnexpectedMdcFields() throws Exception {
        LoggerContext context = new LoggerContext();
        LogstashEncoder encoder = new LogstashEncoder();
        encoder.setContext(context);
        encoder.addIncludeMdcKeyName("traceId");
        encoder.addIncludeMdcKeyName("spanId");
        encoder.start();
        try {
            String marker = "synthetic-gateway-secret-marker-654321";
            LoggingEvent event = new LoggingEvent();
            event.setLoggerName("test.gateway.privacy");
            event.setLevel(Level.WARN);
            event.setMessage("safe synthetic operational event");
            event.setTimeStamp(System.currentTimeMillis());
            event.setMDCPropertyMap(Map.of(
                    "traceId", "safe-trace",
                    "spanId", "safe-span",
                    "untrustedQuery", marker,
                    "apiKey", marker));
            String json = new String(encoder.encode(event), StandardCharsets.UTF_8);
            JsonNode parsed = new ObjectMapper().readTree(json);
            assertThat(parsed.path("traceId").asText()).isEqualTo("safe-trace");
            assertThat(parsed.path("spanId").asText()).isEqualTo("safe-span");
            assertThat(parsed.has("untrustedQuery")).isFalse();
            assertThat(parsed.has("apiKey")).isFalse();
            assertThat(json).doesNotContain(marker);
        } finally {
            encoder.stop();
            context.stop();
        }
    }
}
