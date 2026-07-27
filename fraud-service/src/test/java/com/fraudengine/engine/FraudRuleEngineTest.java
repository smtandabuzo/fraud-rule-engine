package com.fraudengine.engine;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.exception.FraudEngineException;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class FraudRuleEngineTest {

    @Mock RuleConfigService ruleConfigService;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.isEnabled(anyString())).thenReturn(true);
    }

    private FraudRuleEngine engine(FraudRule... rules) {
        return new FraudRuleEngine(List.of(rules), ruleConfigService);
    }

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
        var result = engine(silentRule("A"), silentRule("B")).evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isZero();
        assertThat(result.decision()).isInstanceOf(FraudDecision.Approved.class);
        assertThat(result.ruleResults()).hasSize(2);
    }

    @Test
    void evaluate_scoreBetween30And69_flaggedDecision() {
        var result = engine(scoringRule("R1", 40)).evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(40);
        assertThat(result.decision()).isInstanceOf(FraudDecision.Flagged.class);
    }

    @Test
    void evaluate_score70OrAbove_blockedDecision() {
        var result = engine(scoringRule("R1", 80)).evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(80);
        assertThat(result.decision()).isInstanceOf(FraudDecision.Blocked.class);
    }

    @Test
    void evaluate_sumExceeds100_cappedAt100() {
        var result = engine(scoringRule("R1", 80), scoringRule("R2", 60)).evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(100);
    }

    @Test
    void evaluate_mixOfTriggeredAndSilent_onlySumsTriggered() {
        var result = engine(scoringRule("TRIGGERED", 40), silentRule("SILENT"))
                .evaluate(TransactionFixtures.standard());

        assertThat(result.totalScore()).isEqualTo(40);
        assertThat(result.ruleResults()).hasSize(2);
    }

    @Test
    void evaluate_ruleThrowsException_propagatesAsFraudEngineException() {
        assertThatThrownBy(() -> engine(failingRule()).evaluate(TransactionFixtures.standard()))
                .isInstanceOf(FraudEngineException.class)
                .hasMessageContaining("rule explosion");
    }

    @Test
    void activeRules_returnsCopyOfRules() {
        var rule = silentRule("RULE_A");
        assertThat(engine(rule).activeRules()).containsExactly(rule);
    }

    @Test
    void evaluate_multipleRulesConcurrently_allResultsPresent() {
        var result = engine(
                scoringRule("R1", 10), scoringRule("R2", 15),
                silentRule("R3"), silentRule("R4"), scoringRule("R5", 20))
                .evaluate(TransactionFixtures.standard());

        assertThat(result.ruleResults()).hasSize(5);
        assertThat(result.totalScore()).isEqualTo(45);
        assertThat(result.decision()).isInstanceOf(FraudDecision.Flagged.class);
    }

    @Test
    void evaluate_disabledRule_isSkippedAndNotInResults() {
        lenient().when(ruleConfigService.isEnabled("SCORING")).thenReturn(false);
        lenient().when(ruleConfigService.isEnabled("SILENT")).thenReturn(true);

        var result = engine(scoringRule("SCORING", 80), silentRule("SILENT"))
                .evaluate(TransactionFixtures.standard());

        assertThat(result.ruleResults()).hasSize(1);
        assertThat(result.ruleResults().get(0).ruleName()).isEqualTo("SILENT");
        assertThat(result.totalScore()).isZero();
        assertThat(result.decision()).isInstanceOf(FraudDecision.Approved.class);
    }

    @Test
    void activeRules_excludesDisabledRules() {
        lenient().when(ruleConfigService.isEnabled("DISABLED")).thenReturn(false);
        lenient().when(ruleConfigService.isEnabled("ENABLED")).thenReturn(true);

        var active = engine(scoringRule("DISABLED", 80), silentRule("ENABLED")).activeRules();

        assertThat(active).hasSize(1);
        assertThat(active.get(0).name()).isEqualTo("ENABLED");
    }
}
