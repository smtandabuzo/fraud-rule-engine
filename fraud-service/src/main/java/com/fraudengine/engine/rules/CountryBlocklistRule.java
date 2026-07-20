package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class CountryBlocklistRule implements FraudRule {

    private final Set<String> blockedCountries;

    public CountryBlocklistRule(@Value("${fraud.rules.blocked-countries:NG,KP,IR}") String countries) {
        this.blockedCountries = Set.of(countries.split(","));
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        boolean triggered = blockedCountries.contains(transaction.countryCode());
        return new RuleResult(
                name(), triggered, triggered ? 80 : 0,
                triggered
                        ? "Transaction originates from blocked jurisdiction: " + transaction.countryCode()
                        : "Country is not on blocklist"
        );
    }

    @Override public String name()        { return "COUNTRY_BLOCKLIST"; }
    @Override public String description() { return "Blocks transactions from high-risk jurisdictions"; }
    @Override public int maxScore()       { return 80; }
}
