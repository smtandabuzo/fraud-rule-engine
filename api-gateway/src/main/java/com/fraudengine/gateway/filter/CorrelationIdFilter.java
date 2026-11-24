package com.fraudengine.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Ensures every request carries an X-Correlation-ID through the full call chain.
 * Generates a UUID if the header is absent so traces are always correlatable
 * across gateway logs, fraud-service logs, and Jaeger spans.
 */
@Slf4j
@Component
public class CorrelationIdFilter implements GlobalFilter, Ordered {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    // The ATM controller expects a canonical lower-case UUID; do not forward
    // arbitrary caller-controlled text into service logs or correlation fields.
    private static final Pattern SAFE_CORRELATION_ID = Pattern.compile(
            "[a-f0-9]{8}-[a-f0-9]{4}-[1-8][a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String correlationId = exchange.getRequest().getHeaders().getFirst(CORRELATION_ID_HEADER);
        boolean generated = correlationId == null || !SAFE_CORRELATION_ID.matcher(correlationId).matches();
        if (generated) {
            correlationId = UUID.randomUUID().toString();
            log.debug("Generated safe correlation ID for request");
        }
        final String id = correlationId;

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .headers(headers -> headers.set(CORRELATION_ID_HEADER, id))
                .build();

        var response = exchange.getResponse();
        if (!response.getHeaders().containsKey(CORRELATION_ID_HEADER)) {
            response.getHeaders().add(CORRELATION_ID_HEADER, id);
        }

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    @Override
    public int getOrder() {
        // Run before every other filter so the header is present for rate limiting and logging.
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
