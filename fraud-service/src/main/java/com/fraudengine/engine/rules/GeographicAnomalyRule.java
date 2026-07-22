package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class GeographicAnomalyRule implements FraudRule {

    private final RedisCircuitBreakerFacade redis;

    public GeographicAnomalyRule(RedisCircuitBreakerFacade redis) {
        this.redis = redis;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        String key = "geo:" + transaction.accountId();
        String lastCountry = redis.getAndSetLocation(key, transaction.countryCode(), Duration.ofDays(30));

        if (lastCountry == null) {
            return new RuleResult(name(), false, 0, "No prior location on record — establishing baseline");
        }

        boolean triggered = !lastCountry.equals(transaction.countryCode());
        return new RuleResult(
                name(), triggered, triggered ? 45 : 0,
                triggered
                        ? "Country changed from " + lastCountry + " to " + transaction.countryCode()
                        : "Transaction from known country: " + transaction.countryCode()
        );
    }

    @Override public String name()        { return "GEOGRAPHIC_ANOMALY"; }
    @Override public String description() { return "Flags transactions from a country inconsistent with the account's last known location"; }
    @Override public int maxScore()       { return 45; }
}
