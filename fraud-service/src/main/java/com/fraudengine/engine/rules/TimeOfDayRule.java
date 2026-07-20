package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.stereotype.Component;

import java.time.ZoneId;

@Component
public class TimeOfDayRule implements FraudRule {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    @Override
    public RuleResult evaluate(Transaction transaction) {
        int hour = transaction.occurredAt().atZone(SAST).getHour();
        boolean triggered = hour < 5;
        return new RuleResult(
                name(), triggered, triggered ? 20 : 0,
                triggered
                        ? "Transaction at unusual hour " + hour + ":00 SAST (outside 05:00-23:59)"
                        : "Transaction within normal trading hours"
        );
    }

    @Override public String name()        { return "TIME_OF_DAY"; }
    @Override public String description() { return "Flags transactions occurring between 00:00 and 05:00 SAST"; }
    @Override public int maxScore()       { return 20; }
}
