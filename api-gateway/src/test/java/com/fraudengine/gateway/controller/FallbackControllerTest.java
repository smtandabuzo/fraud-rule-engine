package com.fraudengine.gateway.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.reactive.MockServerWebExchange;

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
    void handlesXForwardedPathHeader() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/fallback")
                        .header("X-Forwarded-Path", "/api/v1/fraud/evaluate")
                        .build());

        var response = controller.fallback(exchange);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
