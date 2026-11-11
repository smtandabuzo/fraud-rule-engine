package com.fraudengine.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@DependsOn("entityManagerFactory")
@RequiredArgsConstructor
public class SystemAuditEventSchemaInitializer {

    private final JdbcTemplate jdbcTemplate;

    @PostConstruct
    void installAppendOnlyTriggers() {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION prevent_system_audit_event_mutation() RETURNS trigger AS $$
                BEGIN
                    RAISE EXCEPTION 'system_audit_events is append-only';
                END;
                $$ LANGUAGE plpgsql
                """);
        jdbcTemplate.execute("""
                DO $$
                BEGIN
                    IF NOT EXISTS (
                        SELECT 1 FROM pg_trigger
                        WHERE tgrelid = 'system_audit_events'::regclass
                          AND tgname = 'system_audit_events_append_only'
                          AND NOT tgisinternal
                    ) THEN
                        CREATE TRIGGER system_audit_events_append_only
                            BEFORE UPDATE OR DELETE ON system_audit_events
                            FOR EACH ROW EXECUTE FUNCTION prevent_system_audit_event_mutation();
                    END IF;
                END
                $$
                """);
        jdbcTemplate.execute("""
                DO $$
                BEGIN
                    IF NOT EXISTS (
                        SELECT 1 FROM pg_trigger
                        WHERE tgrelid = 'system_audit_events'::regclass
                          AND tgname = 'system_audit_events_no_truncate'
                          AND NOT tgisinternal
                    ) THEN
                        CREATE TRIGGER system_audit_events_no_truncate
                            BEFORE TRUNCATE ON system_audit_events
                            FOR EACH STATEMENT EXECUTE FUNCTION prevent_system_audit_event_mutation();
                    END IF;
                END
                $$
                """);
    }
}
