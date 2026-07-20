package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class VelocityRule implements FraudRule {

    private final StringRedisTemplate redisTemplate;
    private final int windowSeconds;
    private final int maxTransactions;

    public VelocityRule(
            StringRedisTemplate redisTemplate,
            @Value("${fraud.rules.velocity-window-seconds:60}") int windowSeconds,
            @Value("${fraud.rules.velocity-max-transactions:5}") int maxTransactions) {
        this.redisTemplate = redisTemplate;
        this.windowSeconds = windowSeconds;
        this.maxTransactions = maxTransactions;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        String key = "velocity:" + transaction.accountId();
        long nowMs = transaction.occurredAt().toEpochMilli();
        long windowStartMs = nowMs - ((long) windowSeconds * 1000);

        redisTemplate.opsForZSet().add(key, transaction.transactionId(), nowMs);
        redisTemplate.opsForZSet().removeRangeByScore(key, 0, windowStartMs);
        redisTemplate.expire(key, Duration.ofSeconds((long) windowSeconds * 2));

        Long count = redisTemplate.opsForZSet().zCard(key);
        boolean triggered = count != null && count > maxTransactions;

        return new RuleResult(
                name(), triggered, triggered ? 40 : 0,
                triggered
                        ? "Velocity exceeded: " + count + " transactions in " + windowSeconds + "s for accountId=" + transaction.accountId()
                        : "Velocity within acceptable limits"
        );
    }

    @Override public String name()        { return "VELOCITY_CHECK"; }
    @Override public String description() { return "Flags accounts exceeding " + maxTransactions + " transactions within " + windowSeconds + "s"; }
    @Override public int maxScore()       { return 40; }
}
