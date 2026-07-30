package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.AbstractFraudRule;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class GeographicAnomalyRule extends AbstractFraudRule {

    private final RedisCircuitBreakerFacade redis;

    public GeographicAnomalyRule(RedisCircuitBreakerFacade redis, RuleConfigService ruleConfigService,
                                 ObservationRegistry observationRegistry) {
        super(ruleConfigService, observationRegistry);
        this.redis = redis;
    }

    @Override
    protected RuleResult doEvaluate(Transaction transaction, int weight) {
        String key = "geo:" + transaction.accountId();
        String lastCountry = redis.getAndSetLocation(key, transaction.countryCode(), Duration.ofDays(30));

        if (lastCountry == null) {
            return new RuleResult(name(), false, 0, "No prior location on record — establishing baseline");
        }

        boolean triggered = !lastCountry.equals(transaction.countryCode());
        return result(triggered, weight,
                "Country changed from " + lastCountry + " to " + transaction.countryCode(),
                "Transaction from known country: " + transaction.countryCode());
    }

    @Override public String name()        { return "GEOGRAPHIC_ANOMALY"; }
    @Override public String description() { return "Flags transactions from a country inconsistent with the account's last known location"; }
}
