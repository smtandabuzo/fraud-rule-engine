package com.fraudengine.payment.lifecycle;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Process-local diagnostic measurements, never a durable financial ledger. */
final class PaymentIsoMetrics {
    enum Message { AUTHORIZATION, REVERSAL }
    enum Response { APPROVED, FRAUD_DECLINED, ISSUER_DECLINED, UNRESOLVED }
    enum Stage { READ, VALIDATE, AUTHORIZATION, REVERSAL, WRITE }
    enum Failure { TIMEOUT, IO, INVALID_REQUEST, DATABASE, UNCLASSIFIED, UNRESOLVED }
    enum Operation { SUBMIT, INQUIRE }
    enum AuthorityOutcome { RECEIPT, HTTP_REJECTED, MALFORMED, TIMEOUT, TRANSPORT, INTERRUPTED }
    enum Phase { AUTHORIZATION, DISPENSE, REVERSAL }
    enum Reconciliation { CONFIRMED, FAILED, UNRESOLVED, INVALID_EVIDENCE, CONFLICT, DATABASE }
    private final MeterRegistry registry;

    PaymentIsoMetrics(MeterRegistry registry) { this.registry = Objects.requireNonNull(registry); }
    private PaymentIsoMetrics() { registry = null; }
    static PaymentIsoMetrics disabled() { return new PaymentIsoMetrics(); }

    private void safely(Runnable operation) {
        if (registry == null) return;
        try { operation.run(); }
        catch (RuntimeException ignored) { /* Telemetry must not alter payment outcomes. */ }
    }
    private static String mti(Message message) {
        return message == Message.AUTHORIZATION ? "0200" : "0420";
    }
    void authority(Operation operation, AuthorityOutcome outcome, long nanos) {
        safely(() -> registry.counter("payment.authority.operations", "operation", operation.name(),
                "outcome", outcome.name()).increment());
        safely(() -> io.micrometer.core.instrument.Timer.builder("payment.authority.duration")
                .tag("operation", operation.name()).publishPercentileHistogram()
                .register(registry).record(nanos, TimeUnit.NANOSECONDS));
    }
    void reconciliation(Reconciliation outcome) {
        safely(() -> registry.counter("payment.reconciliation", "outcome", outcome.name()).increment());
    }
    void transition(Phase phase, Enum<?> outcome) {
        safely(() -> registry.counter("payment.lifecycle.transitions", "phase", phase.name(),
                "outcome", outcome.name()).increment());
    }
    void replay(Phase phase, Enum<?> outcome) {
        safely(() -> registry.counter("payment.replays", "phase", phase.name(),
                "outcome", outcome.name()).increment());
    }
    void request(Message message) {
        safely(() -> registry.counter("payment.iso.requests", "mti", mti(message)).increment());
    }
    void response(Message message, String code) {
        String bounded = switch (code) {
            case "00", "05", "51", "91" -> code;
            default -> "OTHER";
        };
        safely(() -> registry.counter("payment.iso.responses", "mti",
                mti(message), "response_code", bounded).increment());
    }
    void duration(Message message, long nanos) {
        safely(() -> io.micrometer.core.instrument.Timer.builder("payment.iso.processing")
                .tag("mti", mti(message)).publishPercentileHistogram()
                .register(registry).record(nanos, TimeUnit.NANOSECONDS));
    }
    void failure(Stage stage, Failure failure) {
        safely(() -> registry.counter("payment.failures", "stage", stage.name(),
                "category", failure.name()).increment());
        if (failure == Failure.TIMEOUT)
            safely(() -> registry.counter("payment.timeouts", "dependency", "ISO_SOCKET").increment());
    }
}
