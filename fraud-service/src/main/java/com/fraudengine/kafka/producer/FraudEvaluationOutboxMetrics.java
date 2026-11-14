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
    private final Counter acknowledged;
    private final Counter failed;
    private final Counter exhausted;

    public FraudEvaluationOutboxMetrics(MeterRegistry registry, FraudEvaluationOutboxRepository repository) {
        this.published = Counter.builder("fraud.outbox.published")
                .description("Committed outbox PUBLISHED transitions in this process").register(registry);
        this.acknowledged = Counter.builder("fraud.outbox.acknowledged")
                .description("Kafka-acknowledged outbox sends; may precede database commit").register(registry);
        this.failed = Counter.builder("fraud.outbox.failed")
                .description("Outbox publication attempts deferred after an error").register(registry);
        this.exhausted = Counter.builder("fraud.outbox.exhausted")
                .description("Outbox rows moved to terminal dead-letter state").register(registry);
        Gauge.builder("fraud.outbox.dead.letter", repository, r -> r.countByStatus("DEAD_LETTER"))
                .description("Outbox records requiring operator intervention").register(registry);
        Gauge.builder("fraud.outbox.oldest.unpublished.age.seconds", repository,
                        FraudEvaluationOutboxRepository::oldestUnpublishedAgeSeconds)
                .description("Seconds since oldest PENDING or IN_FLIGHT outbox row was created")
                .register(registry);
        Gauge.builder("fraud.outbox.pending", repository, r -> r.countByStatus("PENDING"))
                .description("Current number of pending outbox records").register(registry);
    }

    public void acknowledged() {
        acknowledged.increment();
    }

    public void published() {
        published.increment();
    }

    public void exhausted() {
        exhausted.increment();
    }

    public void failed() {
        failed.increment();
    }
}
