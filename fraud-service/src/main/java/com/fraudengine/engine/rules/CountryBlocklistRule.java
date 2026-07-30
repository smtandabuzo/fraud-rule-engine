package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.AbstractFraudRule;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class CountryBlocklistRule extends AbstractFraudRule {

    private final Set<String> defaultBlockedCountries;

    public CountryBlocklistRule(
            @Value("${fraud.rules.blocked-countries:NG,KP,IR}") String countries,
            RuleConfigService ruleConfigService,
            ObservationRegistry observationRegistry) {
        super(ruleConfigService, observationRegistry);
        this.defaultBlockedCountries = Set.of(countries.split(","));
    }

    @Override
    protected RuleResult doEvaluate(Transaction transaction, int weight) {
        Set<String> blockedCountries = ruleConfigService.getParameter(name(), "blocked-countries")
                .map(v -> Set.of(v.split(",")))
                .orElse(defaultBlockedCountries);
        boolean triggered = blockedCountries.contains(transaction.countryCode());
        return result(triggered, weight,
                "Transaction originates from blocked jurisdiction: " + transaction.countryCode(),
                "Country is not on blocklist");
    }

    @Override public String name()        { return "COUNTRY_BLOCKLIST"; }
    @Override public String description() { return "Blocks transactions from high-risk jurisdictions"; }
}
