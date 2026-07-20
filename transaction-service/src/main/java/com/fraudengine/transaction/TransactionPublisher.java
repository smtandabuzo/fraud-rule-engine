package com.fraudengine.transaction;

import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.common.kafka.Topics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class TransactionPublisher {

    private final KafkaTemplate<String, TransactionReceived> kafkaTemplate;
    private final Random random = new Random();

    private static final List<String> ACCOUNTS   = List.of("ACC001", "ACC002", "ACC003", "ACC004", "ACC005");
    private static final List<String> CUSTOMERS  = List.of("CUST001", "CUST002", "CUST003", "CUST004", "CUST005");
    private static final List<String> MERCHANTS  = List.of("MERCH001", "MERCH002", "MERCH003", "MERCH004");
    private static final List<String> NORMAL_MCC = List.of("5411", "5812", "5912", "7011", "5944");
    private static final List<String> HIGH_RISK_MCC    = List.of("7995", "6211", "4829");
    private static final List<String> NORMAL_COUNTRIES = List.of("ZA", "ZA", "ZA", "GB", "US");
    private static final List<String> BLOCKED_COUNTRIES = List.of("NG", "KP", "IR");

    @Scheduled(fixedRateString = "${transaction-service.publish-interval-ms:2000}")
    public void publishTransaction() {
        int profile = random.nextInt(10);
        TransactionReceived event;
        if (profile < 7)      event = buildStandardTransaction();
        else if (profile < 9) event = buildSuspiciousTransaction();
        else                  event = buildHighRiskTransaction();
        kafkaTemplate.send(Topics.TRANSACTION_RECEIVED, event.transactionId(), event);
        log.info("Published transactionId={} profile={}", event.transactionId(),
                profile < 7 ? "STANDARD" : profile < 9 ? "SUSPICIOUS" : "HIGH_RISK");
    }

    private TransactionReceived buildStandardTransaction() {
        return new TransactionReceived(
                UUID.randomUUID().toString(),
                "EXT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                pick(CUSTOMERS), pick(ACCOUNTS), pick(MERCHANTS),
                pick(NORMAL_MCC),
                BigDecimal.valueOf(50 + random.nextInt(4950)),
                "ZAR", "ZA",
                "196.21." + random.nextInt(255) + "." + random.nextInt(255),
                Instant.now()
        );
    }

    private TransactionReceived buildSuspiciousTransaction() {
        return new TransactionReceived(
                UUID.randomUUID().toString(),
                "EXT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                pick(CUSTOMERS), pick(ACCOUNTS), pick(MERCHANTS),
                pick(HIGH_RISK_MCC),
                BigDecimal.valueOf(15000 + random.nextInt(35000)),
                "ZAR", pick(NORMAL_COUNTRIES),
                "45.33." + random.nextInt(255) + "." + random.nextInt(255),
                Instant.now()
        );
    }

    private TransactionReceived buildHighRiskTransaction() {
        return new TransactionReceived(
                UUID.randomUUID().toString(),
                "EXT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                pick(CUSTOMERS), pick(ACCOUNTS), "MERCH-HIGHRISK-001",
                pick(HIGH_RISK_MCC),
                BigDecimal.valueOf(75000 + random.nextInt(25000)),
                "ZAR", pick(BLOCKED_COUNTRIES),
                "104.21." + random.nextInt(255) + "." + random.nextInt(255),
                Instant.now()
        );
    }

    private <T> T pick(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }
}
