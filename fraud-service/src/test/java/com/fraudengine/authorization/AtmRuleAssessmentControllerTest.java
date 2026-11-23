package com.fraudengine.authorization;

import ch.qos.logback.classic.Logger;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fraudengine.config.SecurityConfig;
import com.fraudengine.security.ApiKeyValidator;
import com.fraudengine.security.ValidatedApiKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AtmRuleAssessmentController.class)
@Import({SecurityConfig.class, AtmRuleAssessmentControllerTest.MetricsConfiguration.class})
class AtmRuleAssessmentControllerTest {
    private static final String PATH = "/api/v2/atm/assessments";
    private static final String BODY = """
            {"terminalId":"ATM00001","accountId":"synthetic-account",
             "customerId":"synthetic-customer","terminalCountryCode":"ZA",
             "amountMinor":10000,"occurredAt":"2026-11-16T12:00:00Z"}
            """;

    @Autowired MockMvc mvc;
    @Autowired MeterRegistry metrics;

    @TestConfiguration
    static class MetricsConfiguration {
        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
    @MockitoBean ApiKeyValidator validator;
    @MockitoBean AtmRuleAssessmentService policy;

    @BeforeEach
    void configureKeys() {
        when(validator.validate(any())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return switch (key == null ? "" : key) {
                case "synthetic-system-key" -> Optional.of(new ValidatedApiKey("payment-gateway", "SYSTEM", null));
                case "synthetic-risk-key" -> Optional.of(new ValidatedApiKey("risk", "RISK_MANAGER", null));
                default -> Optional.empty();
            };
        });
    }

    @Test
    void missingOrInvalidKeyReturns401BeforePolicyExecution() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).header("X-API-Key", "invalid-synthetic-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(policy);
    }

    @Test
    void riskManagerKeyCannotCallSystemOnlyAtmAssessment() throws Exception {
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-risk-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(policy);
    }

    @Test
    void systemKeyReceivesOnlyChannelSafeDecision() throws Exception {
        when(policy.assess(any())).thenReturn(
                new AtmRuleAssessmentService.Response("ATM-V1", AtmRuleAssessmentService.Verdict.APPROVED));
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.policyVersion").value("ATM-V1"))
                .andExpect(jsonPath("$.verdict").value("APPROVED"))
                .andExpect(jsonPath("$.correlationId").isString())
                .andExpect(jsonPath("$.evaluatedAt").isString())
                .andExpect(jsonPath("$.ruleResults").isArray());
        verify(policy).assess(any());
    }

    @Test
    void malformedJsonAndInvalidTrustedAmountOrCountryAreRejected() throws Exception {
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-system-key")
                .contentType(MediaType.APPLICATION_JSON).content("{bad-json"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-system-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("\"amountMinor\":10000", "\"amountMinor\":0")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-system-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("\"terminalCountryCode\":\"ZA\"", "\"terminalCountryCode\":\"XX1\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(policy);
    }

    @Test
    void maliciousCorrelationHeaderIsNotReflectedInAtmAuditLog() throws Exception {
        String marker = "SYNTH_ATM_LOG_INJECTION_MARKER_128";
        when(policy.assess(any())).thenReturn(
                new AtmRuleAssessmentService.Response("ATM-V1", AtmRuleAssessmentService.Verdict.BLOCKED));
        Logger logger = (Logger) LoggerFactory.getLogger(AtmRuleAssessmentController.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            mvc.perform(post(PATH)
                    .header("X-API-Key", "synthetic-system-key")
                    .header("X-Correlation-ID", marker)
                    .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.verdict").value("BLOCKED"));
            assertThat(appender.list).isNotEmpty();
            assertThat(appender.list.stream().map(ILoggingEvent::getFormattedMessage))
                    .allSatisfy(message -> {
                        assertThat(message).doesNotContain(marker);
                        assertThat(message).doesNotContain("synthetic-account", "synthetic-customer");
                    });
            assertThat(appender.list.get(0).getFormattedMessage())
                    .contains("correlationId=").contains("policyVersion=ATM-V1");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }


    @Test
    void atmPreflightRecordsBoundedVerdictMetricsWithoutIdentifiers() throws Exception {
        when(policy.assess(any())).thenReturn(
                new AtmRuleAssessmentService.Response("ATM-V1", AtmRuleAssessmentService.Verdict.BLOCKED));
        double before = metrics.counter("atm.fraud.preflight", "verdict", "BLOCKED").count();
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-system-key")
                        .header("X-Correlation-ID", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        assertThat(metrics.counter("atm.fraud.preflight", "verdict", "BLOCKED").count())
                .isEqualTo(before + 1);
        assertThat(metrics.get("atm.fraud.preflight.duration").timer().count()).isGreaterThan(0);
        assertThat(metrics.getMeters().stream()
                .filter(meter -> meter.getId().getName().startsWith("atm.fraud.preflight"))
                .flatMap(meter -> meter.getId().getTags().stream())
                .map(tag -> tag.getKey()))
                .containsOnly("verdict");
        assertThat(metrics.getMeters().stream()
                .filter(meter -> meter.getId().getName().startsWith("atm.fraud.preflight"))
                .flatMap(meter -> meter.getId().getTags().stream())
                .map(tag -> tag.getValue()))
                .doesNotContain("synthetic-account", "synthetic-customer", "ATM00001");
    }

    @Test
    void policyExceptionIsCountedAsInvalidWithoutChangingHttpContract() throws Exception {
        when(policy.assess(any())).thenThrow(new IllegalArgumentException("synthetic customer must not leak"));
        double before = metrics.counter("atm.fraud.preflight", "verdict", "INVALID").count();
        mvc.perform(post(PATH).header("X-API-Key", "synthetic-system-key")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
        assertThat(metrics.counter("atm.fraud.preflight", "verdict", "INVALID").count())
                .isEqualTo(before + 1);
    }

    @Test
    void validOpaqueUuidRemainsAvailableForCrossServiceCorrelation() throws Exception {
        String correlationId = UUID.randomUUID().toString();
        when(policy.assess(any())).thenReturn(
                new AtmRuleAssessmentService.Response("ATM-V1", AtmRuleAssessmentService.Verdict.APPROVED));
        Logger logger = (Logger) LoggerFactory.getLogger(AtmRuleAssessmentController.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            mvc.perform(post(PATH)
                    .header("X-API-Key", "synthetic-system-key")
                    .header("X-Correlation-ID", correlationId)
                    .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isOk());
            assertThat(appender.list.stream().map(ILoggingEvent::getFormattedMessage))
                    .anySatisfy(message -> assertThat(message).contains("correlationId=" + correlationId));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
