package com.fraudengine.transaction;

import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.common.kafka.Topics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.UUID;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "transaction-service.demo-publisher", name = "enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
/** Synthetic demonstration traffic only. Disabled unless explicitly enabled. */
public class TransactionPublisher {

    private final KafkaTemplate<String, TransactionReceived> kafkaTemplate;
    private final TransactionPublisherProperties props;
    private Random random = new Random();

    @Scheduled(fixedRateString = "${transaction-service.publish-interval-ms:2000}")
    public void publishTransaction() {
        int profile = random.nextInt(10);
        TransactionReceived event;
        if (profile < 7)      event = buildStandardTransaction();
        else if (profile < 9) event = buildSuspiciousTransaction();
        else                  event = buildHighRiskTransaction();
        kafkaTemplate.send(Topics.TRANSACTION_RECEIVED, event.getTransactionId(), event);
        log.info("Published transactionId={} profile={}", event.getTransactionId(),
                profile < 7 ? "STANDARD" : profile < 9 ? "SUSPICIOUS" : "HIGH_RISK");
    }

    private TransactionReceived buildStandardTransaction() {
        return TransactionReceived.newBuilder()
                .setTransactionId(UUID.randomUUID().toString())
                .setExternalRef("EXT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .setCustomerId(pick(props.customers()))
                .setAccountId(pick(props.accounts()))
                .setMerchantId(pick(props.merchants()))
                .setMerchantCategory(pick(props.normalMcc()))
                .setAmount(String.valueOf(50 + random.nextInt(4950)))
                .setCurrency("ZAR")
                .setCountryCode("ZA")
                .setIpAddress("196.21." + random.nextInt(255) + "." + random.nextInt(255))
                .setOccurredAt(Instant.now())
                .build();
    }

    private TransactionReceived buildSuspiciousTransaction() {
        return TransactionReceived.newBuilder()
                .setTransactionId(UUID.randomUUID().toString())
                .setExternalRef("EXT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .setCustomerId(pick(props.customers()))
                .setAccountId(pick(props.accounts()))
                .setMerchantId(pick(props.merchants()))
                .setMerchantCategory(pick(props.highRiskMcc()))
                .setAmount(String.valueOf(15000 + random.nextInt(35000)))
                .setCurrency("ZAR")
                .setCountryCode(pick(props.normalCountries()))
                .setIpAddress("45.33." + random.nextInt(255) + "." + random.nextInt(255))
                .setOccurredAt(Instant.now())
                .build();
    }

    private TransactionReceived buildHighRiskTransaction() {
        return TransactionReceived.newBuilder()
                .setTransactionId(UUID.randomUUID().toString())
                .setExternalRef("EXT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .setCustomerId(pick(props.customers()))
                .setAccountId(pick(props.accounts()))
                .setMerchantId("MERCH-HIGHRISK-001")
                .setMerchantCategory(pick(props.highRiskMcc()))
                .setAmount(String.valueOf(75000 + random.nextInt(25000)))
                .setCurrency("ZAR")
                .setCountryCode(pick(props.blockedCountries()))
                .setIpAddress("104.21." + random.nextInt(255) + "." + random.nextInt(255))
                .setOccurredAt(Instant.now())
                .build();
    }

    private <T> T pick(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }
}
