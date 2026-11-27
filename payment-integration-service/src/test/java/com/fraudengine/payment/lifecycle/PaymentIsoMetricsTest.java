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
    @Test void oa01bBoundedLabelsAndRegistryFailureIsolation() {
        var registry=new SimpleMeterRegistry();
        try {
            var metrics=new PaymentIsoMetrics(registry);
            for(var operation:PaymentIsoMetrics.Operation.values())
                for(var outcome:PaymentIsoMetrics.AuthorityOutcome.values()) metrics.authority(operation,outcome,1000);
            for(var outcome:PaymentIsoMetrics.Reconciliation.values()) metrics.reconciliation(outcome);
            metrics.transition(PaymentIsoMetrics.Phase.AUTHORIZATION,SyntheticPaymentLifecycle.Authorization.APPROVED);
            metrics.replay(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.UNKNOWN);
            var allowed=java.util.Set.of("SUBMIT","INQUIRE","RECEIPT","HTTP_REJECTED","MALFORMED","TIMEOUT","TRANSPORT","INTERRUPTED","CONFIRMED","FAILED","UNRESOLVED","INVALID_EVIDENCE","CONFLICT","DATABASE","AUTHORIZATION","REVERSAL","APPROVED","UNKNOWN");
            assertTrue(registry.getMeters().stream().flatMap(x->x.getId().getTags().stream()).allMatch(t->allowed.contains(t.getValue())));
        } finally {registry.close();}
        var broken=new SimpleMeterRegistry();
        try {
            broken.config().meterFilter(new io.micrometer.core.instrument.config.MeterFilter(){
                @Override public io.micrometer.core.instrument.Meter.Id map(io.micrometer.core.instrument.Meter.Id id){
                    throw new IllegalStateException("synthetic telemetry failure");
                }
            });
            var metrics=new PaymentIsoMetrics(broken);
            assertDoesNotThrow(()->metrics.authority(PaymentIsoMetrics.Operation.SUBMIT,PaymentIsoMetrics.AuthorityOutcome.RECEIPT,1000));
            assertDoesNotThrow(()->metrics.reconciliation(PaymentIsoMetrics.Reconciliation.CONFIRMED));
            assertDoesNotThrow(()->metrics.transition(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.CONFIRMED));
            assertDoesNotThrow(()->metrics.replay(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.CONFIRMED));
        } finally {broken.close();}
    }
}
