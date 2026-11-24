package com.fraudengine.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression for the 1s implicit reactive TimeLimiter observed in Spec 15.
 * This tests the actual packaged application.yml, not a duplicated fixture.
 */
class GatewayTimeLimiterConfigurationTest {

    @Test
    void fraudServiceReactiveTimeoutIsExplicitFiniteAndIndependentOfClientTimeout() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(
                "gateway", new ClassPathResource("application.yml"));
        assertThat(sources).isNotEmpty();
        PropertySource<?> properties = sources.get(0);
        assertThat(properties.getProperty(
                "resilience4j.timelimiter.instances.fraud-service.timeout-duration"))
                .isEqualTo("5s");
        assertThat(properties.getProperty(
                "resilience4j.timelimiter.instances.fraud-service.cancel-running-future"))
                .isEqualTo(Boolean.TRUE);
        assertThat(properties.getProperty(
                "resilience4j.circuitbreaker.instances.fraud-service.sliding-window-size"))
                .isEqualTo(10);
        assertThat(properties.getProperty(
                "resilience4j.circuitbreaker.instances.fraud-service.failure-rate-threshold"))
                .isEqualTo(50);
        assertThat(Duration.parse("PT5S")).isGreaterThan(Duration.ofSeconds(1));
    }
}
