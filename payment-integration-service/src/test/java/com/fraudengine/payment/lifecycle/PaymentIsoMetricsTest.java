package com.fraudengine.payment.lifecycle;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PaymentIsoMetricsTest {
    @Test void boundedLabelsAndHistogramObservations() {
        var registry = new SimpleMeterRegistry();
        try {
            var metrics=new PaymentIsoMetrics(registry);
            for(var message:PaymentIsoMetrics.Message.values()) {
                metrics.request(message);
                metrics.response(message,"91");
                metrics.response(message,"synthetic-secret");
                metrics.duration(message,1_000_000);
            }
            metrics.failure(PaymentIsoMetrics.Stage.READ,PaymentIsoMetrics.Failure.TIMEOUT);
            assertEquals(1.0,registry.get("payment.timeouts").tag("dependency","ISO_SOCKET").counter().count());
            assertEquals(1.0,registry.get("payment.iso.responses").tags("mti","0420","response_code","OTHER").counter().count());
            assertEquals(1,registry.get("payment.iso.processing").tag("mti","0420").timer().count());
            assertTrue(registry.getMeters().stream().flatMap(m->m.getId().getTags().stream())
                    .noneMatch(t->t.getValue().contains("synthetic-secret")));
        } finally {
            registry.close();
        }
    }
}
