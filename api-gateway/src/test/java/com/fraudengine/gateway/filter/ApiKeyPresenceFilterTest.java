package com.fraudengine.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.reactive.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyPresenceFilterTest {

    private final ApiKeyPresenceFilter filter = new ApiKeyPresenceFilter();

    @Test
    void rejectsMissingApiKeyOnApiPath() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate").build());
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        GatewayFilterChain chain = e -> { chainCalled.set(true); return Mono.empty(); };

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(chainCalled.get()).isFalse();
    }

    @Test
    void rejectsBlankApiKeyOnApiPath() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .header("X-API-Key", "   ")
                        .build());
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        GatewayFilterChain chain = e -> { chainCalled.set(true); return Mono.empty(); };

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(chainCalled.get()).isFalse();
    }

    @Test
    void passesRequestWithApiKeyOnApiPath() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .header("X-API-Key", "dev-api-key-abc")
                        .build());
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        GatewayFilterChain chain = e -> { chainCalled.set(true); return Mono.empty(); };

        filter.filter(exchange, chain).block();

        assertThat(chainCalled.get()).isTrue();
    }

    @Test
    void passesNonApiPathWithNoKey() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/actuator/health").build());
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        GatewayFilterChain chain = e -> { chainCalled.set(true); return Mono.empty(); };

        filter.filter(exchange, chain).block();

        assertThat(chainCalled.get()).isTrue();
    }

    @Test
    void passesRootPathWithNoKey() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/fallback").build());
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        GatewayFilterChain chain = e -> { chainCalled.set(true); return Mono.empty(); };

        filter.filter(exchange, chain).block();

        assertThat(chainCalled.get()).isTrue();
    }

    @Test
    void rejectionResponseHasJsonContentType() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate").build());

        filter.filter(exchange, e -> Mono.empty()).block();

        assertThat(exchange.getResponse().getHeaders().getContentType())
                .isEqualTo(MediaType.APPLICATION_JSON);
    }

    @Test
    void hasOrderAfterCorrelationIdFilter() {
        assertThat(filter.getOrder()).isGreaterThan(Ordered.HIGHEST_PRECEDENCE);
    }
}
