package com.fraudengine.engine;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;

public interface FraudRule {
    RuleResult evaluate(Transaction transaction);
    String name();
    String description();
    int maxScore();
}
