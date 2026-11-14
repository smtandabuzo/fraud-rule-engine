package com.fraudengine.kafka.producer;

import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class FraudEvaluationOutboxMetricsTest {
    @Test
    void committedPublicationMetricOnlyAdvancesAfterTransactionCommit() {
        var repository = mock(FraudEvaluationOutboxRepository.class);
        var registry = new SimpleMeterRegistry();
        try {
            var metrics = new FraudEvaluationOutboxMetrics(registry, repository);
            metrics.acknowledged();
            assertThat(registry.get("fraud.outbox.acknowledged").counter().count()).isEqualTo(1);
            assertThat(registry.get("fraud.outbox.published").counter().count()).isZero();
            // Broker acknowledgement alone is insufficient to record a committed status.
            metrics.published();
            assertThat(registry.get("fraud.outbox.published").counter().count()).isEqualTo(1);
        } finally {
            registry.close();
        }
    }

    @Test
    void countersAndPendingGaugeExposeOperationalSignalsWithoutIdentifiers() {
        var repository = mock(FraudEvaluationOutboxRepository.class);
        when(repository.countByStatus("PENDING")).thenReturn(3L, 1L);
        when(repository.countByStatus("DEAD_LETTER")).thenReturn(2L);
        when(repository.oldestUnpublishedAgeSeconds()).thenReturn(615.0);
        var registry = new SimpleMeterRegistry();
        try {
            var metrics = new FraudEvaluationOutboxMetrics(registry, repository);
            assertThat(registry.get("fraud.outbox.pending").gauge().value()).isEqualTo(3.0);
            assertThat(registry.get("fraud.outbox.dead.letter").gauge().value()).isEqualTo(2.0);
            assertThat(registry.get("fraud.outbox.oldest.unpublished.age.seconds").gauge().value()).isEqualTo(615.0);
            metrics.failed();
            metrics.failed();
            metrics.exhausted();
            metrics.acknowledged();
            metrics.published();
            assertThat(registry.get("fraud.outbox.failed").counter().count()).isEqualTo(2.0);
            assertThat(registry.get("fraud.outbox.exhausted").counter().count()).isEqualTo(1.0);
            assertThat(registry.get("fraud.outbox.published").counter().count()).isEqualTo(1.0);
            assertThat(registry.get("fraud.outbox.acknowledged").counter().count()).isEqualTo(1.0);
            assertThat(registry.get("fraud.outbox.pending").gauge().value()).isEqualTo(1.0);
            assertThat(registry.getMeters()).allSatisfy(meter ->
                    assertThat(meter.getId().getTags()).isEmpty());
            verify(repository, times(2)).countByStatus("PENDING");
        } finally {
            registry.close();
        }
    }
}
