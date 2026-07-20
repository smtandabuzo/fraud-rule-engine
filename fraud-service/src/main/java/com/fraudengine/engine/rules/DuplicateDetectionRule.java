package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class DuplicateDetectionRule implements FraudRule {

    private final StringRedisTemplate redisTemplate;
    private final int duplicateWindowSeconds;

    public DuplicateDetectionRule(
            StringRedisTemplate redisTemplate,
            @Value("${fraud.rules.duplicate-window-seconds:300}") int duplicateWindowSeconds) {
        this.redisTemplate = redisTemplate;
        this.duplicateWindowSeconds = duplicateWindowSeconds;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        String fingerprint = transaction.accountId() + ":" + transaction.merchantId() + ":" + transaction.amount().toPlainString();
        String key = "dup:" + fingerprint;

        Boolean exists = redisTemplate.hasKey(key);
        if (Boolean.FALSE.equals(exists)) {
            redisTemplate.opsForValue().set(key, transaction.transactionId(), Duration.ofSeconds(duplicateWindowSeconds));
        }

        boolean triggered = Boolean.TRUE.equals(exists);
        return new RuleResult(
                name(), triggered, triggered ? 55 : 0,
                triggered
                        ? "Duplicate fingerprint detected within " + duplicateWindowSeconds + "s window (merchant+amount+account)"
                        : "No duplicate fingerprint detected"
        );
    }

    @Override public String name()        { return "DUPLICATE_DETECTION"; }
    @Override public String description() { return "Flags transactions with identical merchant+amount+account fingerprint within " + duplicateWindowSeconds + "s"; }
    @Override public int maxScore()       { return 55; }
}
