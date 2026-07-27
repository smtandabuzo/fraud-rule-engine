package com.fraudengine.kafka.consumer;

import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.FraudEvaluationService;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TransactionEventConsumer {

    private final FraudEvaluationService fraudEvaluationService;

    public TransactionEventConsumer(FraudEvaluationService fraudEvaluationService) {
        this.fraudEvaluationService = fraudEvaluationService;
    }

    // POPIA: customer IDs are PII — log only masked form for correlation
    private static String mask(String id) {
        if (id == null || id.length() <= 4) return "***";
        return id.substring(0, 2) + "***" + id.substring(id.length() - 2);
    }

    @KafkaListener(topics = Topics.TRANSACTION_RECEIVED, groupId = "${spring.kafka.consumer.group-id}")
    public void onTransactionReceived(
            TransactionReceived event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {

        MDC.put("transactionId", event.getTransactionId());
        MDC.put("customerId", mask(event.getCustomerId()));
        try {
            log.info("Received transactionId={} partition={} offset={}", event.getTransactionId(), partition, offset);
            fraudEvaluationService.evaluate(Transaction.from(event));
        } catch (TransactionAlreadyProcessedException e) {
            // Idempotent consumer — already processed, safe to ack and continue
            log.warn("Duplicate event skipped transactionId={}", event.getTransactionId());
        } finally {
            MDC.remove("transactionId");
            MDC.remove("customerId");
        }
    }
}
