package com.fraudengine.authorization;

import com.fraudengine.config.SecurityConfig;
import com.fraudengine.security.ApiKeyValidator;
import com.fraudengine.security.ValidatedApiKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

@WebMvcTest(SimulatedAuthorizationController.class)
@Import(SecurityConfig.class)
class SimulatedAuthorizationControllerTest {
    private static final String PATH = "/api/v1/simulated-authorizations";
    private static final String BODY = """
            {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
            "stan":"123456","retrievalReferenceNumber":"ABC123456789","terminalId":"ATM00001","currencyCode":"710"},
            "context":{"syntheticCustomerId":"test-customer","syntheticAccountId":"test-account",
            "currencyAlpha":"ZAR","countryCode":"ZA","occurredAt":"2026-11-01T10:00:00Z",
            "simulatedAvailableMinorUnits":20000}}
            """;

    @Autowired MockMvc mvc;
    @MockBean ApiKeyValidator validator;
    @MockBean DurableSimulatedAuthorizationService service;

    @BeforeEach
    void setup() {
        when(validator.validate(any())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            if (key == null) {
                return Optional.empty();
            }
            return switch (key) {
                case "system-key" -> Optional.of(new ValidatedApiKey("simulator", "SYSTEM", null));
                case "analyst-key" -> Optional.of(new ValidatedApiKey("analyst", "FRAUD_ANALYST", null));
                default -> Optional.empty();
            };
        });
    }

    @Test
    void systemRoleReturnsCorrelatedSyntheticResponse() throws Exception {
        when(service.authorize(any(), any())).thenAnswer(inv -> {
            IsoAuthorizationRequest request = inv.getArgument(0);
            return IsoAuthorizationResponse.from(request, "00");
        });
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mti").value("0110"))
                .andExpect(jsonPath("$.stan").value("123456"))
                .andExpect(jsonPath("$.retrievalReferenceNumber").value("ABC123456789"))
                .andExpect(jsonPath("$.responseCode").value("00"));
        verify(service).authorize(any(), any());
    }

    @Test
    void missingKeyIsUnauthorized() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void analystRoleIsForbidden() throws Exception {
        mvc.perform(post(PATH).header("X-API-Key", "analyst-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void malformedIsoFieldIsBadRequest() throws Exception {
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY.replace("\"0100\"", "\"0200\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void conflictingReplayIsConflict() throws Exception {
        when(service.authorize(any(), any())).thenThrow(new IllegalStateException("collision"));
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void unsupportedCurrencyIsBadRequest() throws Exception {
        when(service.authorize(any(), any())).thenThrow(new IllegalArgumentException("unsupported"));
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
    }
    @Test
    void invalidInputExceptionDoesNotExposeSensitiveData() throws Exception {
        String sentinel = "synthetic-sensitive-payment-1122334455";
        when(service.authorize(any(), any()))
                .thenThrow(new IllegalArgumentException("Invalid request for " + sentinel));
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(sentinel))));
    }

    @Test
    void replayCollisionExceptionDoesNotExposeSensitiveData() throws Exception {
        String sentinel = "synthetic-sensitive-customer-6677889900";
        when(service.authorize(any(), any()))
                .thenThrow(new IllegalStateException("Replay collision for " + sentinel));
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(sentinel))));
    }

    @Test
    void unexpectedExceptionSuppressesSensitiveDataInHttpResponseAndLogs() throws Exception {
        String secret = "synthetic-sensitive-customer-987654321";
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
                .getLogger(SimulatedAuthorizationController.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            when(service.authorize(any(), any()))
                    .thenThrow(new RuntimeException("Downstream error for " + secret));
            mvc.perform(post(PATH).header("X-API-Key", "system-key")
                    .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isInternalServerError())
                    .andExpect(content().string(org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString(secret))));
            assertThat(appender.list.stream().noneMatch(event ->
                    event.getFormattedMessage().contains(secret)
                            || (event.getThrowableProxy() != null
                                && event.getThrowableProxy().getMessage() != null
                                && event.getThrowableProxy().getMessage().contains(secret))))
                    .as("Sensitive data must not appear in authorization logs").isTrue();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }


    @Test
    void databaseQueryTimeoutReturnsRetryableUnknownOutcomeNotDecline() throws Exception {
        String sentinel = "synthetic-private-customer-444444";
        when(service.authorize(any(), any())).thenThrow(
                new org.springframework.dao.QueryTimeoutException("Timeout for " + sentinel));
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("outcome unknown")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(sentinel))))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("\\"responseCode\\":\\"05\\""))));
    }

    @Test
    void databaseLockFailureReturnsRetryableUnknownOutcomeNotDecline() throws Exception {
        when(service.authorize(any(), any())).thenThrow(
                new org.springframework.dao.CannotAcquireLockException("synthetic lock timeout"));
        mvc.perform(post(PATH).header("X-API-Key", "system-key")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("outcome unknown")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("\\"responseCode\\":\\"51\\""))));
    }

}
