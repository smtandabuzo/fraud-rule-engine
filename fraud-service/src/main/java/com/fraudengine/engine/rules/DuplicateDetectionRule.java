package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.AbstractFraudRule;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class DuplicateDetectionRule extends AbstractFraudRule {

    private final RedisCircuitBreakerFacade redis;
    private final int defaultWindowSeconds;

    public DuplicateDetectionRule(
            RedisCircuitBreakerFacade redis,
            @Value("${fraud.rules.duplicate-window-seconds:300}") int defaultWindowSeconds,
            RuleConfigService ruleConfigService,
            ObservationRegistry observationRegistry) {
        super(ruleConfigService, observationRegistry);
        this.redis = redis;
        this.defaultWindowSeconds = defaultWindowSeconds;
    }

    @Override
    protected RuleResult doEvaluate(Transaction transaction, int weight) {
        int windowSeconds = ruleConfigService.getParameter(name(), "window-seconds")
                .map(Integer::parseInt).orElse(defaultWindowSeconds);

        String fingerprint = transaction.accountId() + ":" + transaction.merchantId() + ":" + transaction.amount().toPlainString();
        String key = "dup:" + fingerprint;

        boolean triggered = redis.isDuplicate(key, transaction.transactionId(), Duration.ofSeconds(windowSeconds));
        return result(triggered, weight,
                "Duplicate fingerprint detected within " + windowSeconds + "s window (merchant+amount+account)",
                "No duplicate fingerprint detected");
    }

    @Override public String name()        { return "DUPLICATE_DETECTION"; }
    @Override public String description() { return "Flags transactions with identical merchant+amount+account fingerprint within " + defaultWindowSeconds + "s"; }
}
