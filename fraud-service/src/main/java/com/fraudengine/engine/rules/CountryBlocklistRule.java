package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class CountryBlocklistRule implements FraudRule {

    private final Set<String> defaultBlockedCountries;
    private final RuleConfigService ruleConfigService;

    public CountryBlocklistRule(
            @Value("${fraud.rules.blocked-countries:NG,KP,IR}") String countries,
            RuleConfigService ruleConfigService) {
        this.defaultBlockedCountries = Set.of(countries.split(","));
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        Set<String> blockedCountries = ruleConfigService.getParameter(name(), "blocked-countries")
                .map(v -> Set.of(v.split(",")))
                .orElse(defaultBlockedCountries);
        int weight = ruleConfigService.getWeight(name());
        boolean triggered = blockedCountries.contains(transaction.countryCode());
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Transaction originates from blocked jurisdiction: " + transaction.countryCode()
                        : "Country is not on blocklist"
        );
    }

    @Override public String name()        { return "COUNTRY_BLOCKLIST"; }
    @Override public String description() { return "Blocks transactions from high-risk jurisdictions"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}
