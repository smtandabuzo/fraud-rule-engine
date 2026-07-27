package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class VelocityRule implements FraudRule {

    private final RedisCircuitBreakerFacade redis;
    private final int defaultWindowSeconds;
    private final int defaultMaxTransactions;
    private final RuleConfigService ruleConfigService;

    public VelocityRule(
            RedisCircuitBreakerFacade redis,
            @Value("${fraud.rules.velocity-window-seconds:60}") int defaultWindowSeconds,
            @Value("${fraud.rules.velocity-max-transactions:5}") int defaultMaxTransactions,
            RuleConfigService ruleConfigService) {
        this.redis = redis;
        this.defaultWindowSeconds = defaultWindowSeconds;
        this.defaultMaxTransactions = defaultMaxTransactions;
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        int windowSeconds = ruleConfigService.getParameter(name(), "window-seconds")
                .map(Integer::parseInt).orElse(defaultWindowSeconds);
        int maxTransactions = ruleConfigService.getParameter(name(), "max-transactions")
                .map(Integer::parseInt).orElse(defaultMaxTransactions);
        int weight = ruleConfigService.getWeight(name());

        String key = "velocity:" + transaction.accountId();
        long nowMs = transaction.occurredAt().toEpochMilli();
        long windowStartMs = nowMs - ((long) windowSeconds * 1000);

        Long count = redis.velocityRecord(key, transaction.transactionId(), nowMs, windowStartMs,
                Duration.ofSeconds((long) windowSeconds * 2));

        boolean triggered = count != null && count > maxTransactions;
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Velocity exceeded: " + count + " transactions in " + windowSeconds + "s for accountId=" + transaction.accountId()
                        : "Velocity within acceptable limits"
        );
    }

    @Override public String name()        { return "VELOCITY_CHECK"; }
    @Override public String description() { return "Flags accounts exceeding " + defaultMaxTransactions + " transactions within " + defaultWindowSeconds + "s"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}
