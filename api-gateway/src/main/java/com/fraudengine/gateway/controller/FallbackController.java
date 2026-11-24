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
        // X-Forwarded-Path can be supplied externally and may embed secrets or
        // uncontrolled query text. Emit a fixed operational route identifier.
        log.warn("Circuit breaker open — returning 503 route=fallback");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "error", "SERVICE_UNAVAILABLE",
                "message", "The fraud service is temporarily unavailable. Please retry shortly."
        ));
    }
}
