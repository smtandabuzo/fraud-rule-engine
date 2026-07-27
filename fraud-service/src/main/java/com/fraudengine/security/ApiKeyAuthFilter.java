package com.fraudengine.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.exception.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final String API_KEY_HEADER = "X-API-Key";

    private static final Set<String> PUBLIC_PATH_PREFIXES = Set.of(
            "/actuator/health",
            "/actuator/info",
            "/actuator/prometheus",
            "/v3/api-docs",
            "/swagger-ui"
    );

    private final ApiKeyValidator apiKeyValidator;
    private final ObjectMapper objectMapper;

    public ApiKeyAuthFilter(ApiKeyValidator apiKeyValidator, ObjectMapper objectMapper) {
        this.apiKeyValidator = apiKeyValidator;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // getServletPath() returns "" in MockMvc; fall back to getRequestURI()
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        String resolvedPath = path;
        return PUBLIC_PATH_PREFIXES.stream().anyMatch(resolvedPath::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String rawKey = request.getHeader(API_KEY_HEADER);
        Optional<ValidatedApiKey> validated = apiKeyValidator.validate(rawKey);

        if (validated.isEmpty()) {
            log.warn("Rejected request to {} — missing or invalid API key", request.getRequestURI());
            writeUnauthorized(response, request.getRequestURI());
            return;
        }

        ValidatedApiKey apiKey = validated.get();
        MDC.put("clientName", apiKey.clientName());
        try {
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    apiKey.clientName(), null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + apiKey.role())));
            SecurityContextHolder.getContext().setAuthentication(auth);
            chain.doFilter(request, response);
        } finally {
            MDC.remove("clientName");
            SecurityContextHolder.clearContext();
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String path) throws IOException {
        ErrorResponse body = ErrorResponse.of(HttpStatus.UNAUTHORIZED, "Invalid or missing API key", path);
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
