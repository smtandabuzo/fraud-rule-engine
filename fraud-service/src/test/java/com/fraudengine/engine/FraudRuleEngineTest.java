package com.fraudengine.engine;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.exception.FraudEngineException;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FraudRuleEngineTest {

    private static FraudRule scoringRule(String name, int score) {
        return new FraudRule() {
            @Override public RuleResult evaluate(com.fraudengine.domain.model.Transaction t) {
                return new RuleResult(name, true, score, "triggered");
            }
            @Override public String name()        { return name; }
            @Override public String description() { return name; }
            @Override public int maxScore()       { return score; }
        };
    }

    private static FraudRule silentRule(String name) {
        return new FraudRule() {
            @Override public RuleResult evaluate(com.fraudengine.domain.model.Transaction t) {
                return new RuleResult(name, false, 0, "ok");
            }
            @Override public String name()        { return name; }
            @Override public String description() { return name; }
            @Override public int maxScore()       { return 50; }
        };
    }

    private static FraudRule failingRule() {
        return new FraudRule() {
            @Override public RuleResult evaluate(com.fraudengine.domain.model.Transaction t) {
                throw new RuntimeException("rule explosion");
            }
            @Override public String name()        { return "FAILING"; }
            @Override public String description() { return "FAILING"; }
            @Override public int maxScore()       { return 0; }
        };
    }

    @Test
    void evaluate_noRulesTriggered_approvedDecision() {
        var engine = new FraudRuleEngine(List.of(silentRule("A"), silentRule("B")));

        var result = engine.evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isZero();
        assertThat(result.decision()).isInstanceOf(FraudDecision.Approved.class);
        assertThat(result.ruleResults()).hasSize(2);
    }

    @Test
    void evaluate_scoreBetween30And69_flaggedDecision() {
        var engine = new FraudRuleEngine(List.of(scoringRule("R1", 40)));

        var result = engine.evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(40);
        assertThat(result.decision()).isInstanceOf(FraudDecision.Flagged.class);
    }

    @Test
    void evaluate_score70OrAbove_blockedDecision() {
        var engine = new FraudRuleEngine(List.of(scoringRule("R1", 80)));

        var result = engine.evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(80);
        assertThat(result.decision()).isInstanceOf(FraudDecision.Blocked.class);
    }

    @Test
    void evaluate_sumExceeds100_cappedAt100() {
        var engine = new FraudRuleEngine(List.of(
                scoringRule("R1", 80),
                scoringRule("R2", 60)
        ));

        var result = engine.evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(100);
    }

    @Test
    void evaluate_mixOfTriggeredAndSilent_onlySumsTriggered() {
        var engine = new FraudRuleEngine(List.of(
                scoringRule("TRIGGERED", 40),
                silentRule("SILENT")
        ));

        var result = engine.evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(40);
        assertThat(result.ruleResults()).hasSize(2);
    }

    @Test
    void evaluate_ruleThrowsException_propagatesAsFraudEngineException() {
        var engine = new FraudRuleEngine(List.of(failingRule()));

        assertThatThrownBy(() -> engine.evaluate(TransactionFixtures.standard()))
                .isInstanceOf(FraudEngineException.class)
                .hasMessageContaining("rule explosion");
    }

    @Test
    void activeRules_returnsCopyOfRules() {
        var rule = silentRule("RULE_A");
        var engine = new FraudRuleEngine(List.of(rule));

        assertThat(engine.activeRules()).containsExactly(rule);
    }

    @Test
    void evaluate_multipleRulesConcurrently_allResultsPresent() {
        var rules = List.of(
                scoringRule("R1", 10),
                scoringRule("R2", 15),
                silentRule("R3"),
                silentRule("R4"),
                scoringRule("R5", 20)
        );
        var engine = new FraudRuleEngine(rules);

        var result = engine.evaluate(TransactionFixtures.standard());

        assertThat(result.ruleResults()).hasSize(5);
        assertThat(result.totalScore()).isEqualTo(45);
        assertThat(result.decision()).isInstanceOf(FraudDecision.Flagged.class);
    }
}
