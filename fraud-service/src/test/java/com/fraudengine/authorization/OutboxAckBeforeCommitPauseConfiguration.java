package com.fraudengine.authorization;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Test-classpath-only process crash boundary: Kafka acknowledgement was recorded
 * by the real worker, but its enclosing PostgreSQL transaction has not committed.
 * Never register this configuration in a production application.
 */
@TestConfiguration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "spec05.ack.pause.marker")
public class OutboxAckBeforeCommitPauseConfiguration {
    @Bean
    @Primary
    TransactionTemplate outboxAckPauseTransactionTemplate(
            PlatformTransactionManager manager, MeterRegistry registry) {
        return new TransactionTemplate(manager) {
            @Override
            public void executeWithoutResult(Consumer<TransactionStatus> action) {
                super.executeWithoutResult(status -> {
                    boolean fromWorker = StackWalker.getInstance()
                            .walk(frames -> frames.anyMatch(frame ->
                                    frame.getClassName().equals(
                                            "com.fraudengine.kafka.producer.FraudEvaluationOutboxWorker")
                                            && frame.getMethodName().equals("publishDue")));
                    double before = registry.counter("fraud.outbox.acknowledged").count();
                    action.accept(status);
                    if (!fromWorker || registry.counter("fraud.outbox.acknowledged").count() <= before) {
                        return;
                    }
                    String marker = System.getProperty("spec05.ack.pause.marker");
                    try {
                        Files.writeString(Path.of(marker), "kafka-acknowledged-db-uncommitted");
                        while (true) TimeUnit.SECONDS.sleep(1);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Test JVM ack pause interrupted", interrupted);
                    } catch (java.io.IOException failure) {
                        throw new IllegalStateException("Cannot signal ack-before-commit boundary", failure);
                    }
                });
            }
        };
    }
}
