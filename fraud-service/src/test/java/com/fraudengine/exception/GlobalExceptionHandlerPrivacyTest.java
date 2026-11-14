package com.fraudengine.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerPrivacyTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private HttpServletRequest sensitiveRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/customer/synthetic-private-token-12345");
        return request;
    }

    @Test
    void unexpectedErrorDoesNotReflectUriOrExceptionDetails() {
        String sentinel = "synthetic-private-token-12345";
        ResponseEntity<ErrorResponse> response =
                handler.handleGeneral(new RuntimeException(sentinel), sensitiveRequest());
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().path()).isEqualTo("/api");
        assertThat(response.getBody().message()).doesNotContain(sentinel);
    }

    @Test
    void unexpectedErrorDoesNotLogSensitiveExceptionDetails() {
        String sentinel = "synthetic-private-token-12345";
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            handler.handleGeneral(new RuntimeException(sentinel), sensitiveRequest());
            assertThat(appender.list).isNotEmpty();
            assertThat(appender.list).allSatisfy(event -> {
                assertThat(event.getFormattedMessage()).doesNotContain(sentinel);
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void invalidArgumentDoesNotReflectUriOrExceptionDetails() {
        String sentinel = "synthetic-private-token-12345";
        ResponseEntity<ErrorResponse> response =
                handler.handleIllegalArgument(new IllegalArgumentException(sentinel), sensitiveRequest());
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().path()).isEqualTo("/api");
        assertThat(response.getBody().message()).doesNotContain(sentinel);
    }

    @Test
    void retryableDatabaseTimeoutPreservesSafeUnknownOutcomeContract() {
        String sentinel = "synthetic-private-token-12345";
        var exception = new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Timeout for " + sentinel);
        ResponseEntity<ErrorResponse> response =
                handler.handleResponseStatus(exception, sensitiveRequest());
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().path()).isEqualTo("/api");
        assertThat(response.getBody().message()).contains("outcome unknown")
                .contains("retry identical request")
                .doesNotContain(sentinel);
    }
}
