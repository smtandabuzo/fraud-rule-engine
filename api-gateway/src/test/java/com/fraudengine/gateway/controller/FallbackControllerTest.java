package com.fraudengine.gateway.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;

class FallbackControllerTest {

    private final FallbackController controller = new FallbackController();

    @Test
    void returns503WithErrorBody() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/fallback").build());

        var response = controller.fallback(exchange);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).containsKeys("error", "message");
        assertThat(response.getBody().get("error")).isEqualTo("SERVICE_UNAVAILABLE");
    }

    @Test
    void includesUserFacingMessageInBody() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/fallback").build());

        var response = controller.fallback(exchange);

        assertThat(response.getBody().get("message")).contains("temporarily unavailable");
    }

    @Test
    void neverLogsUntrustedForwardedPathWithSyntheticSecret() {
        String marker = "syntheticForwardedPathSentinel739912";
        Logger logger = (Logger) LoggerFactory.getLogger(FallbackController.class);
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        logger.addAppender(events);
        try {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/fallback")
                            .header("X-Forwarded-Path", "/api/" + marker + "?token=" + marker)
                            .build());
            assertThat(controller.fallback(exchange).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(events.list).hasSize(1);
            assertThat(events.list.get(0).getFormattedMessage())
                    .contains("route=fallback")
                    .doesNotContain(marker, "token=", "/api/");
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void handlesXForwardedPathHeader() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/fallback")
                        .header("X-Forwarded-Path", "/api/v1/fraud/evaluate")
                        .build());

        var response = controller.fallback(exchange);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
