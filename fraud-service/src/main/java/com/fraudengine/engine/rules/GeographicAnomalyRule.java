package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class GeographicAnomalyRule implements FraudRule {

    private final RedisCircuitBreakerFacade redis;
    private final RuleConfigService ruleConfigService;

    public GeographicAnomalyRule(RedisCircuitBreakerFacade redis, RuleConfigService ruleConfigService) {
        this.redis = redis;
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        int weight = ruleConfigService.getWeight(name());
        String key = "geo:" + transaction.accountId();
        String lastCountry = redis.getAndSetLocation(key, transaction.countryCode(), Duration.ofDays(30));

        if (lastCountry == null) {
            return new RuleResult(name(), false, 0, "No prior location on record — establishing baseline");
        }

        boolean triggered = !lastCountry.equals(transaction.countryCode());
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Country changed from " + lastCountry + " to " + transaction.countryCode()
                        : "Transaction from known country: " + transaction.countryCode()
        );
    }

    @Override public String name()        { return "GEOGRAPHIC_ANOMALY"; }
    @Override public String description() { return "Flags transactions from a country inconsistent with the account's last known location"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}
