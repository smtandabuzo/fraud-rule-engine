package com.fraudengine.gateway.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;

import java.util.Map;

@Slf4j
@RestController
public class FallbackController {

    @RequestMapping("/fallback")
    public ResponseEntity<Map<String, String>> fallback(ServerWebExchange exchange) {
        String path = exchange.getRequest().getHeaders().getFirst("X-Forwarded-Path");
        log.warn("Circuit breaker open — returning 503 for path={}", path != null ? path : "/fallback");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "error", "SERVICE_UNAVAILABLE",
                "message", "The fraud service is temporarily unavailable. Please retry shortly."
        ));
    }
}
