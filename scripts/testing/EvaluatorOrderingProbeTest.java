package com.fraudengine.engine;

import com.fraudengine.authorization.AtmRuleAssessmentService;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.persistence.repository.RuleConfigRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EvaluatorOrderingProbeTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
        .withDatabaseName("ordering_test").withUsername("ordering_test").withPassword("disposable-test");
    @Container static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        r.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        r.add("fraud.outbox.enabled", () -> "false");
        r.add("spring.data.redis.host", redis::getHost);
        r.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        r.add("spring.kafka.bootstrap-servers", () -> "localhost:9999");
        r.add("spring.kafka.properties.security.protocol", () -> "PLAINTEXT");
    }
    @Autowired List<FraudRule> injected;
    @Autowired FraudRuleEngine general;
    @Autowired AtmRuleAssessmentService atm;
    @Autowired RuleConfigService configs;
    @Autowired RuleConfigRepository repository;
    @Autowired CacheManager caches;
    @Autowired javax.sql.DataSource dataSource;

    private void emit(String key, Object value) {
        System.out.println("DFR-ORDER " + key + "=" + value);
    }
    private AtmRuleAssessmentService.Response assess(long amount, String country, Instant time) {
        return atm.assess(new AtmRuleAssessmentService.Request("ATM00001","synthetic-account","synthetic-customer",country,amount,time));
    }
    @Test void captureOrderingAndBehaviour() throws Exception {
        try (var c = dataSource.getConnection()) {
            assertThat(c.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
        }
        var names = injected.stream().map(FraudRule::name).toList();
        var mandatory = names.stream().filter(AtmRuleRegistry.mandatoryNames()::contains).toList();
        assertThat(names).hasSize(8).doesNotHaveDuplicates();
        assertThat(mandatory).hasSize(3);
        assertThat(general.allRules().stream().map(FraudRule::name).toList()).isEqualTo(names);
        assertThat(general.activeRules().stream().map(FraudRule::name).toList()).isEqualTo(names);
        emit("injected", names);
        emit("atm-filtered", mandatory);
        emit("general-all", general.allRules().stream().map(FraudRule::name).toList());
        emit("general-active", general.activeRules().stream().map(FraudRule::name).toList());
        var baseline = configs.loadAll();
        assertThat(baseline).hasSize(8);
        baseline.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e ->
            emit("config-"+e.getKey(), e.getValue().weight()+":"+e.getValue().enabled()+":"+new TreeMap<>(e.getValue().parameters())));
        var normal = assess(10000,"ZA",Instant.parse("2025-01-01T10:00:00Z"));
        assertThat(normal.verdict()).isEqualTo(AtmRuleAssessmentService.Verdict.APPROVED);
        assertThat(normal.ruleResults().stream().map(AtmRuleAssessmentService.RuleOutcome::ruleName).toList()).isEqualTo(mandatory);
        assertThat(normal.ruleResults()).allMatch(r -> !r.triggered());
        emit("atm-normal", normal.verdict()+":"+normal.ruleResults());
        var multi = assess(6000000,"NG",Instant.parse("2025-01-01T00:00:00Z"));
        assertThat(multi.verdict()).isEqualTo(AtmRuleAssessmentService.Verdict.BLOCKED);
        assertThat(multi.ruleResults()).containsExactly(new AtmRuleAssessmentService.RuleOutcome(mandatory.getFirst(),true));
        emit("atm-multi", multi.verdict()+":"+multi.ruleResults());
        var tx = new Transaction("ordering-tx","ordering-ref","synthetic-customer","synthetic-account","synthetic-merchant","5411",new BigDecimal("60000"),"ZAR","NG",null,Instant.parse("2025-01-01T00:00:00Z"));
        var result = general.evaluate(tx);
        assertThat(result.ruleResults().stream().map(RuleResult::ruleName).toList()).isEqualTo(names);
        var triggered = result.ruleResults().stream().filter(RuleResult::triggered).map(RuleResult::ruleName).toList();
        assertThat(triggered).containsExactlyInAnyOrder("AMOUNT_THRESHOLD","COUNTRY_BLOCKLIST","TIME_OF_DAY");
        assertThat(result.totalScore()).isEqualTo(100);
        assertThat(result.decision().decisionName()).isEqualTo("BLOCKED");
        assertThat(result.decision().reason()).isEqualTo(String.join(", ",triggered));
        emit("general-results",result.ruleResults().stream().map(r -> r.ruleName()+":"+r.triggered()+":"+r.score()).toList());
        emit("general-decision",result.totalScore()+":"+result.decision().decisionName()+":"+result.decision().reason());
        var amount = baseline.get("AMOUNT_THRESHOLD");
        configs.update("AMOUNT_THRESHOLD",amount.weight(),false,amount.parameters());
        var disabled = assess(10000,"ZA",Instant.parse("2025-01-01T10:00:00Z"));
        assertThat(disabled.verdict()).isEqualTo(AtmRuleAssessmentService.Verdict.UNAVAILABLE);
        assertThat(disabled.ruleResults()).isEmpty();
        emit("atm-disabled",disabled.verdict()+":"+disabled.ruleResults());
        repository.deleteById("AMOUNT_THRESHOLD");
        Objects.requireNonNull(caches.getCache("rule-configs")).clear();
        assertThat(configs.loadAll()).doesNotContainKey("AMOUNT_THRESHOLD");
        var missing = assess(10000,"ZA",Instant.parse("2025-01-01T10:00:00Z"));
        assertThat(missing.verdict()).isEqualTo(AtmRuleAssessmentService.Verdict.UNAVAILABLE);
        assertThat(missing.ruleResults()).isEmpty();
        emit("atm-missing",missing.verdict()+":"+missing.ruleResults());
        emit("complete","true");
    }
}
