package com.fraudengine.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * Rejects requests to /api/** that are missing the X-API-Key header before they
 * consume a route slot, rate-limit bucket, or any fraud-service capacity.
 * Actual key validation and role enforcement remain in fraud-service (defense in depth).
 */
@Slf4j
@Component
public class ApiKeyPresenceFilter implements GlobalFilter, Ordered {

    private static final String API_KEY_HEADER = "X-API-Key";
    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final byte[] MISSING_KEY_BODY =
            "{\"error\":\"UNAUTHORIZED\",\"message\":\"X-API-Key header is required\"}"
                    .getBytes(StandardCharsets.UTF_8);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (!path.startsWith("/api/")) {
            return chain.filter(exchange);
        }
        String apiKey = exchange.getRequest().getHeaders().getFirst(API_KEY_HEADER);
        if (apiKey != null && !apiKey.isBlank()) {
            return chain.filter(exchange);
        }
        String correlationId = exchange.getRequest().getHeaders().getFirst(CORRELATION_HEADER);
        // Do not log attacker-controlled path segments or query parameters. The
        // preceding correlation filter supplies a validated opaque UUID.
        log.warn("Rejected missing API key route=api correlationId={}", correlationId);
        var response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        DataBuffer buffer = response.bufferFactory().wrap(MISSING_KEY_BODY);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        // After CorrelationIdFilter (HIGHEST_PRECEDENCE) so the correlation ID is
        // already in the response headers even for rejected requests.
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
