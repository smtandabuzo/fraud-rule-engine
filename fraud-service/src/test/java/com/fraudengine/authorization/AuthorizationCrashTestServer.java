package com.fraudengine.authorization;

import com.fraudengine.FraudServiceApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Test-classpath-only child-JVM entry point for TC-06-022. Never package in
 * production: the after-commit pause is an intentional test fault boundary.
 */
public final class AuthorizationCrashTestServer {
    private AuthorizationCrashTestServer() {}

    public static void main(String[] args) {
        var application = new SpringApplicationBuilder(FraudServiceApplication.class, CrashPauseConfig.class,\n                OutboxAckBeforeCommitPauseConfiguration.class)
                .profiles("spec06-crash-child").run(args);
        String ready = System.getProperty("spec06.server.ready");
        if (ready != null && !ready.isBlank()) {
            try {
                var server = (org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext) application;
                Files.writeString(Path.of(ready), Integer.toString(server.getWebServer().getPort()));
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("Cannot signal child-JVM readiness", failure);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class CrashPauseConfig {
        @Bean
        CrashPauseAdvice crashPauseAdvice() {
            return new CrashPauseAdvice();
        }
    }

    @Profile("spec06-crash-child")
    @ControllerAdvice
    static class CrashPauseAdvice implements ResponseBodyAdvice<Object> {
        @Override
        public boolean supports(MethodParameter returnType,
                Class<? extends HttpMessageConverter<?>> converterType) {
            return true;
        }

        @Override
        public Object beforeBodyWrite(Object body, MethodParameter returnType,
                MediaType contentType, Class<? extends HttpMessageConverter<?>> converterType,
                ServerHttpRequest request, ServerHttpResponse response) {
            if (!request.getURI().getPath().equals("/api/v1/simulated-authorizations")
                    || !request.getHeaders().containsKey("X-Spec06-Test-Pause")) {
                return body;
            }
            String marker = System.getProperty("spec06.crash.marker");
            if (marker == null || marker.isBlank()) {
                throw new IllegalStateException("Missing test-only crash marker");
            }
            try {
                Files.writeString(Path.of(marker), "response-ready");
                // Parent process must forcibly terminate this JVM after independently
                // verifying committed database state. Never allow the HTTP response out.
                while (true) {
                    TimeUnit.SECONDS.sleep(1);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Crash test server interrupted");
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("Cannot signal crash-test boundary");
            }
        }
    }
}
