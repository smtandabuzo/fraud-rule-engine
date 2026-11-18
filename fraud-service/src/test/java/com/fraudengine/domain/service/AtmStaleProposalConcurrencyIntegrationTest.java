package com.fraudengine.domain.service;

import com.fraudengine.api.dto.request.RuleConfigUpdateRequest;
import com.fraudengine.persistence.entity.ProposalStatus;
import com.fraudengine.persistence.repository.SystemChangeProposalRepository;
import com.fraudengine.security.CurrentActorContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.DriverManager;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.when;

/**
 * TC-ATM-OPS-009: exercise the actual PostgreSQL row lock and transaction
 * boundary with two different pending proposals for the same ATM rule.
 *
 * Real Hibernate/JPA, PostgreSQL, rule row lock, proposal rows, and audit.
 * Only CurrentActorContext is mocked; identity/SSO routing is a separate test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class AtmStaleProposalConcurrencyIntegrationTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("atm_stale_test")
            .withUsername("testuser")
            .withPassword("testpass");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("fraud.outbox.enabled", () -> "false");
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9999");
        registry.add("spring.kafka.properties.security.protocol", () -> "PLAINTEXT");
    }

    @Autowired SystemChangeProposalService proposals;
    @Autowired SystemChangeProposalRepository proposalRepository;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean CurrentActorContext actors;

    @Test
    void concurrentSameRuleApprovalsSerializeAndOnlyOneCanCommit() throws Exception {
        // SSO actor identity/permission checks are separately tested. This test
        // isolates real DB concurrency and records a distinct maker/checker.
        var identity = new java.util.concurrent.atomic.AtomicReference<>("maker");
        when(actors.currentActor()).thenAnswer(inv -> new CurrentActorContext.Actor(
                identity.get(), List.of("RISK_MANAGER"), "atm-stale-it"));
        var first = proposals.propose("AMOUNT_THRESHOLD",
                new RuleConfigUpdateRequest(50, true, Map.of("threshold", "70000")));
        var second = proposals.propose("AMOUNT_THRESHOLD",
                new RuleConfigUpdateRequest(50, true, Map.of("threshold", "80000")));
        assertThat(first.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(second.status()).isEqualTo(ProposalStatus.PENDING);
        identity.set("checker");

        CountDownLatch firstHasApprovedButNotCommitted = new CountDownLatch(1);
        CountDownLatch releaseFirstCommit = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var firstApproval = pool.submit(() -> transactions.execute(status -> {
                var outcome = proposals.approve(first.proposalId());
                firstHasApprovedButNotCommitted.countDown();
                try {
                    if (!releaseFirstCommit.await(20, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to commit first approval");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted before commit", e);
                }
                return outcome;
            }));
            try {
                assertThat(firstHasApprovedButNotCommitted.await(20, TimeUnit.SECONDS)).isTrue();

                var secondApproval = pool.submit(() -> {
                    try {
                        return transactions.execute(status -> {
                            // Tag this connection so an external PostgreSQL session
                            // can prove it is actually waiting for a DB lock.
                            jdbc.execute("SET LOCAL application_name = 'atm-stale-approval-contender'");
                            secondStarted.countDown();
                            return proposals.approve(second.proposalId());
                        });
                    } catch (ResponseStatusException conflict) {
                        return conflict;
                    }
                });

                assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
                awaitPostgresRowLockWait();
                assertThat(secondApproval.isDone()).isFalse();

                // The transaction holding the rule lock can now commit. The
                // contender must wake, reread authoritative state and conflict.
                releaseFirstCommit.countDown();
                assertThat(firstApproval.get(20, TimeUnit.SECONDS).status())
                        .isEqualTo(ProposalStatus.APPROVED);
                var competingResult = secondApproval.get(20, TimeUnit.SECONDS);
                assertThat(competingResult).isInstanceOf(ResponseStatusException.class);
                assertThat(((ResponseStatusException) competingResult).getStatusCode().value())
                        .isEqualTo(409);
            } finally {
                // Always release the held transaction, including assertion failures.
                releaseFirstCommit.countDown();
            }
        }

        assertThat(proposalRepository.findById(first.proposalId()).orElseThrow().getStatus())
                .isEqualTo(ProposalStatus.APPROVED);
        assertThat(proposalRepository.findById(second.proposalId()).orElseThrow().getStatus())
                .isEqualTo(ProposalStatus.PENDING);
        assertThat(jdbc.queryForObject(
                "select param_value from rule_config_parameters where rule_name = ? and param_key = ?",
                String.class, "AMOUNT_THRESHOLD", "threshold")).isEqualTo("70000");
        assertThat(jdbc.queryForObject(
                "select count(*) from system_audit_events where action_type = 'RULE_APPROVED' and target_resource_id in (?, ?)",
                Long.class, first.proposalId().toString(), second.proposalId().toString())).isEqualTo(1L);
    }

    private static void awaitPostgresRowLockWait() throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(12).toNanos();
        try (var connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var query = connection.prepareStatement("""
                     select count(*) from pg_stat_activity
                     where application_name = 'atm-stale-approval-contender'
                       and wait_event_type = 'Lock'
                     """)) {
            while (System.nanoTime() < deadline) {
                try (var rows = query.executeQuery()) {
                    if (rows.next() && rows.getLong(1) > 0) return;
                }
                Thread.sleep(75);
            }
        }
        fail("Contending approval did not reach a PostgreSQL lock wait");
    }
}
