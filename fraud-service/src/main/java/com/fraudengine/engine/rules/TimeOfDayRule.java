package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.stereotype.Component;

import java.time.ZoneId;

@Component
public class TimeOfDayRule implements FraudRule {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final RuleConfigService ruleConfigService;

    public TimeOfDayRule(RuleConfigService ruleConfigService) {
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        int startHour = ruleConfigService.getParameter(name(), "start-hour")
                .map(Integer::parseInt).orElse(0);
        int endHour = ruleConfigService.getParameter(name(), "end-hour")
                .map(Integer::parseInt).orElse(5);
        int weight = ruleConfigService.getWeight(name());
        int hour = transaction.occurredAt().atZone(SAST).getHour();
        boolean triggered = hour >= startHour && hour < endHour;
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Transaction at unusual hour " + hour + ":00 SAST (outside " + String.format("%02d", endHour) + ":00-23:59)"
                        : "Transaction within normal trading hours"
        );
    }

    @Override public String name()        { return "TIME_OF_DAY"; }
    @Override public String description() { return "Flags transactions occurring between 00:00 and 05:00 SAST"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}
