package com.fraudengine.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void generatesUuidWhenHeaderAbsent() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate").build());

        List<ServerWebExchange> captured = new ArrayList<>();
        GatewayFilterChain chain = e -> {
            captured.add(e);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        String id = captured.get(0).getRequest().getHeaders().getFirst("X-Correlation-ID");
        assertThat(id).isNotNull().matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void preservesExistingCorrelationId() {
        String existing = "123e4567-e89b-42d3-a456-426614174000";
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate")
                        .header("X-Correlation-ID", existing)
                        .build());

        List<ServerWebExchange> captured = new ArrayList<>();
        GatewayFilterChain chain = e -> {
            captured.add(e);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        assertThat(captured.get(0).getRequest().getHeaders().getFirst("X-Correlation-ID"))
                .isEqualTo(existing);
    }

    @Test
    void replacesUnsafeCallerHeaderBeforeProxying() {
        for (String unsafe : List.of("untrusted-correlation", "abc\\nforged", "a".repeat(1000),
                "123e4567-e89b-42d3-a456-426614174000,attack")) {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/v2/atm/assessments")
                            .header("X-Correlation-ID", unsafe).build());
            List<ServerWebExchange> captured = new ArrayList<>();
            filter.filter(exchange, e -> {
                captured.add(e);
                return Mono.empty();
            }).block();
            String forwarded = captured.get(0).getRequest().getHeaders().getFirst("X-Correlation-ID");
            assertThat(forwarded).matches("[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
            assertThat(forwarded).isNotEqualTo(unsafe);
            assertThat(exchange.getResponse().getHeaders().getFirst("X-Correlation-ID")).isEqualTo(forwarded);
            assertThat(captured.get(0).getRequest().getHeaders().get("X-Correlation-ID")).hasSize(1);
        }
    }

    @Test
    void propagatesCorrelationIdToResponseHeaders() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate").build());

        filter.filter(exchange, e -> Mono.empty()).block();

        assertThat(exchange.getResponse().getHeaders().getFirst("X-Correlation-ID")).isNotNull();
    }

    @Test
    void responseCorrelationIdMatchesRequestCorrelationId() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate").build());

        List<ServerWebExchange> captured = new ArrayList<>();
        filter.filter(exchange, e -> {
            captured.add(e);
            return Mono.empty();
        }).block();

        String requestId = captured.get(0).getRequest().getHeaders().getFirst("X-Correlation-ID");
        String responseId = exchange.getResponse().getHeaders().getFirst("X-Correlation-ID");
        assertThat(responseId).isEqualTo(requestId);
    }

    @Test
    void setsResponseCorrelationIdBeforeResponseIsCommitted() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/fraud/evaluate").build());

        filter.filter(exchange, e -> {
            assertThat(e.getResponse().getHeaders().getFirst("X-Correlation-ID")).isNotNull();
            return e.getResponse().setComplete();
        }).block();
    }

    @Test
    void hasHighestPrecedenceOrder() {
        assertThat(filter.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
    }
}
