package com.fraudengine.kafka.producer;

import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Low-cardinality operational signals for the durable outbox.
 * No transaction, customer or evaluation identifiers are exposed as metric tags.
 */
@Component
public class FraudEvaluationOutboxMetrics {
    private final Counter published;
    private final Counter failed;

    public FraudEvaluationOutboxMetrics(MeterRegistry registry, FraudEvaluationOutboxRepository repository) {
        this.published = Counter.builder("fraud.outbox.published")
                .description("Kafka-acknowledged outbox publications").register(registry);
        this.failed = Counter.builder("fraud.outbox.failed")
                .description("Outbox publication attempts deferred after an error").register(registry);
        Gauge.builder("fraud.outbox.pending", repository, r -> r.countByStatus("PENDING"))
                .description("Current number of pending outbox records").register(registry);
    }

    public void published() {
        published.increment();
    }

    public void failed() {
        failed.increment();
    }
}
