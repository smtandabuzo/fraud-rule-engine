package com.fraudengine.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.reactive.MockServerWebExchange;

import java.net.InetSocketAddress;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterConfigTest {

    private final KeyResolver resolver = new RateLimiterConfig().apiKeyResolver();

    @Test
    void usesApiKeyWhenPresent() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .header("X-API-Key", "dev-key-abc123")
                        .build());

        assertThat(resolver.resolve(exchange).block()).isEqualTo("dev-key-abc123");
    }

    @Test
    void apiKeyTakesPrecedenceOverXForwardedFor() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .header("X-API-Key", "my-key")
                        .header("X-Forwarded-For", "10.0.0.1")
                        .build());

        assertThat(resolver.resolve(exchange).block()).isEqualTo("my-key");
    }

    @Test
    void fallsBackToFirstXForwardedForAddressWhenNoApiKey() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .header("X-Forwarded-For", "10.0.0.1, 10.0.0.2, 10.0.0.3")
                        .build());

        assertThat(resolver.resolve(exchange).block()).isEqualTo("10.0.0.1");
    }

    @Test
    void fallsBackToRemoteAddressWhenNoHeaders() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .remoteAddress(new InetSocketAddress("192.168.1.50", 9000))
                        .build());

        assertThat(resolver.resolve(exchange).block()).isEqualTo("192.168.1.50");
    }
}
