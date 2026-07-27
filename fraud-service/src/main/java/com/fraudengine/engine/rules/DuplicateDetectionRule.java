package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class DuplicateDetectionRule implements FraudRule {

    private final RedisCircuitBreakerFacade redis;
    private final int defaultWindowSeconds;
    private final RuleConfigService ruleConfigService;

    public DuplicateDetectionRule(
            RedisCircuitBreakerFacade redis,
            @Value("${fraud.rules.duplicate-window-seconds:300}") int defaultWindowSeconds,
            RuleConfigService ruleConfigService) {
        this.redis = redis;
        this.defaultWindowSeconds = defaultWindowSeconds;
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        int windowSeconds = ruleConfigService.getParameter(name(), "window-seconds")
                .map(Integer::parseInt).orElse(defaultWindowSeconds);
        int weight = ruleConfigService.getWeight(name());

        String fingerprint = transaction.accountId() + ":" + transaction.merchantId() + ":" + transaction.amount().toPlainString();
        String key = "dup:" + fingerprint;

        boolean triggered = redis.isDuplicate(key, transaction.transactionId(), Duration.ofSeconds(windowSeconds));
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Duplicate fingerprint detected within " + windowSeconds + "s window (merchant+amount+account)"
                        : "No duplicate fingerprint detected"
        );
    }

    @Override public String name()        { return "DUPLICATE_DETECTION"; }
    @Override public String description() { return "Flags transactions with identical merchant+amount+account fingerprint within " + defaultWindowSeconds + "s"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}
