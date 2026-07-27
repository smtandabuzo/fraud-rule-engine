package com.fraudengine.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Ensures every request carries an X-Correlation-ID through the full call chain.
 * Generates a UUID if the header is absent so traces are always correlatable
 * across gateway logs, fraud-service logs, and Jaeger spans.
 */
@Component
public class CorrelationIdFilter implements GlobalFilter, Ordered {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String correlationId = exchange.getRequest().getHeaders().getFirst(CORRELATION_ID_HEADER);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        final String id = correlationId;

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header(CORRELATION_ID_HEADER, id)
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build())
                .then(Mono.fromRunnable(() -> {
                    var response = exchange.getResponse();
                    if (!response.getHeaders().containsKey(CORRELATION_ID_HEADER)) {
                        response.getHeaders().add(CORRELATION_ID_HEADER, id);
                    }
                }));
    }

    @Override
    public int getOrder() {
        // Run before every other filter so the header is present for rate limiting and logging.
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
