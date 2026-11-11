package com.fraudengine.persistence.repository;

import com.fraudengine.persistence.entity.SystemAuditEventEntity;
import com.fraudengine.security.CurrentActorContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Testcontainers(disabledWithoutDocker = true)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(com.fraudengine.config.SystemAuditEventSchemaInitializer.class)
class SystemAuditEventAppendOnlyTest {

    @Container
    @SuppressWarnings("resource")
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("testdb")
            .withUsername("testuser")
            .withPassword("testpass");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired SystemAuditEventRepository repository;
    @Autowired TestEntityManager entityManager;
    @Autowired JdbcTemplate jdbcTemplate;

    @Test
    void preventsUpdatingAuditEvents() {
        UUID id = createEvent();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE system_audit_events SET actor_id = 'tampered' WHERE id = ?", id))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void preventsDeletingAuditEvents() {
        UUID id = createEvent();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM system_audit_events WHERE id = ?", id))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void preventsTruncatingAuditEvents() {
        createEvent();

        assertThatThrownBy(() -> jdbcTemplate.execute("TRUNCATE TABLE system_audit_events"))
                .isInstanceOf(DataAccessException.class);
    }

    private UUID createEvent() {
        SystemAuditEventEntity event = SystemAuditEventEntity.create(
                new CurrentActorContext.Actor("admin-1", List.of("ADMIN"), "correlation-1"),
                "RULE_PROPOSED",
                "AMOUNT_THRESHOLD",
                Map.of(),
                Map.of("status", "PENDING"));
        UUID id = repository.save(event).getId();
        entityManager.flush();
        return id;
    }
}
