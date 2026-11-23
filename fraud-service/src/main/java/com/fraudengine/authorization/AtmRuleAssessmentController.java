package com.fraudengine.authorization;

import jakarta.validation.Valid;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.UUID;
import java.time.Instant;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Internal, authenticated ATM-specific synthetic fraud assessment.
 * Do not proxy merchant V1 /evaluations/assess, since it requires MCC data.
 * Caller is responsible for independently trusted terminal/account context;
 * never infer these values from ISO wire fields.
 */
@RestController
@RequestMapping("/api/v2/atm/assessments")
public class AtmRuleAssessmentController {
    private static final Logger LOG = LoggerFactory.getLogger(AtmRuleAssessmentController.class);
    private static final Pattern CORRELATION = Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[1-8][a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");
    private final AtmRuleAssessmentService policy;
    private final MeterRegistry metrics;

    public AtmRuleAssessmentController(AtmRuleAssessmentService policy, MeterRegistry metrics) {
        this.policy = policy;
        this.metrics = metrics;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasRole('SYSTEM')")
    public AtmRuleAssessmentService.Response assess(
            @Valid @RequestBody AtmRuleAssessmentService.Request request,
            @RequestHeader(value = "X-Correlation-ID", required = false) String suppliedCorrelationId) {
        // Strict UUID validation prevents attacker-controlled log content, including newlines.
        // Missing or malformed IDs are replaced with a fresh opaque identifier.
        String correlationId = suppliedCorrelationId != null && CORRELATION.matcher(suppliedCorrelationId).matches()
                ? suppliedCorrelationId : UUID.randomUUID().toString();
        // Only low-cardinality verdict labels. Never tag terminal, RRN, actor or correlation.
        // Spring MVC validation/authentication failures occur before this method is invoked;
        // their status is captured by generic http.server.requests metrics.
        var timer = Timer.start(metrics);
        String verdict = "ERROR";
        try {
            var response = policy.assess(request).withTrace(correlationId, Instant.now());
            verdict = response.verdict().name();
            LOG.info("atmFraudAssessment={} correlationId={} policyVersion={}",
                    response.verdict(), correlationId, response.policyVersion());
            return response;
        } catch (IllegalArgumentException invalid) {
            verdict = "INVALID";
            LOG.warn("atmFraudAssessment=INVALID correlationId={}", correlationId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid trusted ATM assessment context");
        } finally {
            metrics.counter("atm.fraud.preflight", "verdict", verdict).increment();
            timer.stop(Timer.builder("atm.fraud.preflight.duration")
                    .description("Authenticated synthetic ATM fraud preflight duration; not end-to-end ISO latency")
                    .publishPercentileHistogram()
                    .register(metrics));
        }
    }
}
