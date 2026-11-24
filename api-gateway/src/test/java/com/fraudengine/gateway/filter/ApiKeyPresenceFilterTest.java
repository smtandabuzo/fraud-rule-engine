package com.fraudengine.gateway.filter;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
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
    void deniedApiRequestLogsOnlySafeRouteAndGeneratedCorrelationId() {
        String sentinel = "syntheticSentinelUntrustedQuery987654";
        Logger logger = (Logger) LoggerFactory.getLogger(ApiKeyPresenceFilter.class);
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        logger.addAppender(events);
        try {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/" + sentinel + "?probe=" + sentinel)
                            .header("X-Correlation-ID", "invalid-" + sentinel)
                            .build());

            new CorrelationIdFilter().filter(exchange, e -> filter.filter(e, e2 -> Mono.empty())).block();

            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            String safeId = exchange.getResponse().getHeaders().getFirst("X-Correlation-ID");
            assertThat(safeId).matches("[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
            assertThat(events.list).hasSize(1);
            String log = events.list.get(0).getFormattedMessage();
            assertThat(log).contains("Rejected missing API key route=api correlationId=" + safeId);
            assertThat(log).doesNotContain(sentinel, "/api/", "probe=");
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void hasOrderAfterCorrelationIdFilter() {
        assertThat(filter.getOrder()).isGreaterThan(Ordered.HIGHEST_PRECEDENCE);
    }
}
