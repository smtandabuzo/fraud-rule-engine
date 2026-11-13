package com.fraudengine.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Privacy assertions on the real authentication filter, including MDC cleanup. */
class ApiKeyAuthFilterPrivacyTest {
    @Test
    void unauthorizedRequestDoesNotLogOrReflectSensitiveRequestPath() throws Exception {
        ApiKeyValidator validator = mock(ApiKeyValidator.class);
        when(validator.validate(any())).thenReturn(Optional.empty());
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(validator, new ObjectMapper().registerModule(new JavaTimeModule()));
        String sentinel = "synthetic-customer-secret-123456789";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/customer/" + sentinel);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        Logger logger = (Logger) LoggerFactory.getLogger(ApiKeyAuthFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getContentAsString()).doesNotContain(sentinel);
            assertThat(appender.list).isNotEmpty();
            assertThat(appender.list).allSatisfy(event -> {
                assertThat(event.getFormattedMessage()).doesNotContain(sentinel);
                assertThat(event.getMDCPropertyMap().values()).noneMatch(v -> v.contains(sentinel));
            });
            verifyNoInteractions(chain);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void authenticatedClientMdcIsClearedAfterRequest() throws Exception {
        ApiKeyValidator validator = mock(ApiKeyValidator.class);
        when(validator.validate("synthetic-api-key"))
                .thenReturn(Optional.of(new ValidatedApiKey("synthetic-system-client", "SYSTEM", null)));
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(validator, new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/simulated-authorizations");
        request.addHeader("X-API-Key", "synthetic-api-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) ->
                assertThat(MDC.get("clientName")).isEqualTo("synthetic-system-client");
        try {
            filter.doFilter(request, response, chain);
            assertThat(MDC.get("clientName")).isNull();
        } finally {
            MDC.remove("clientName");
        }
    }
}
