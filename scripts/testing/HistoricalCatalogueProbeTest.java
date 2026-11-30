package com.fraudengine.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** DFR-B02-01A: fresh schema evidence only, before create-drop teardown. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class HistoricalCatalogueProbeTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(org.testcontainers.utility.DockerImageName.parse(
            System.getProperty("catalogue.postgres.image", "postgres:16-alpine")).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("dfr_catalogue_test").withUsername("catalogue_test").withPassword("disposable-test");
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

    @Autowired DataSource dataSource;

    @Test
    void captureFreshCatalogueBeforeContextShutdown() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            assertThat(c.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            c.setReadOnly(true);
            c.setAutoCommit(false);
            try {
                System.out.println("DFR-B02-01A BEGIN fresh catalogue; image=" + postgres.getDockerImageName()
                        + "; revision=" + System.getenv().getOrDefault("GITHUB_SHA", "local-unrecorded"));
                capture(c, "identity", "SELECT current_database(), current_user, current_schema(), version(), current_setting('transaction_read_only')");
                Set<String> tables = capture(c, "tables", "SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY 1");
                assertThat(tables).contains("rule_config", "rule_config_parameters");
                if (Boolean.getBoolean("catalogue.legacy")) {
                    assertThat(tables).doesNotContain("simulated_authorization_replays");
                } else {
                    assertThat(tables).contains("simulated_authorization_replays");
                }
                capture(c, "columns", "SELECT table_name,column_name,ordinal_position,data_type,udt_name,character_maximum_length,numeric_precision,numeric_scale,is_nullable,column_default,is_identity FROM information_schema.columns WHERE table_schema='public' ORDER BY 1,3");
                capture(c, "constraints", "SELECT c.relname,k.conname,k.convalidated,pg_get_constraintdef(k.oid) FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' ORDER BY 1,2");
                capture(c, "indexes", "SELECT tablename,indexname,indexdef FROM pg_indexes WHERE schemaname='public' ORDER BY 1,2");
                capture(c, "sequences", "SELECT sequencename,data_type,start_value,min_value,max_value,increment_by,cycle,cache_size FROM pg_sequences WHERE schemaname='public' ORDER BY 1");
                Set<String> triggers = capture(c, "triggers", "SELECT t.tgname,c.relname,t.tgenabled,pg_get_triggerdef(t.oid) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE NOT t.tgisinternal AND n.nspname='public' ORDER BY 1");
                
                Set<String> functions = capture(c, "functions", "SELECT p.proname,pg_get_function_identity_arguments(p.oid),pg_get_functiondef(p.oid),pg_get_userbyid(p.proowner),p.proacl,p.prosecdef FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND p.prokind='f' ORDER BY 1,2");
                
                capture(c, "ownership", "SELECT c.relname,c.relkind,pg_get_userbyid(c.relowner),c.relacl FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' ORDER BY 1,2");
                capture(c, "schemas", "SELECT nspname,pg_get_userbyid(nspowner),nspacl FROM pg_namespace ORDER BY 1");
                capture(c, "extensions", "SELECT extname,extversion FROM pg_extension ORDER BY 1");
                capture(c, "roles", "SELECT rolname,rolsuper,rolinherit,rolcreaterole,rolcreatedb,rolcanlogin,rolbypassrls FROM pg_roles ORDER BY 1");
                capture(c, "memberships", "SELECT pg_get_userbyid(roleid),pg_get_userbyid(member),admin_option,inherit_option,set_option FROM pg_auth_members ORDER BY 1,2");
                capture(c, "default-acl", "SELECT pg_get_userbyid(defaclrole),defaclnamespace,defaclobjtype,defaclacl FROM pg_default_acl ORDER BY 1,2,3");
                c.commit();
                var dump = postgres.execInContainer("pg_dump", "--schema-only", "--no-owner", "--no-privileges", "-U", postgres.getUsername(), postgres.getDatabaseName());
                assertThat(dump.getExitCode()).isZero();
                java.nio.file.Path output = java.nio.file.Path.of(System.getProperty("catalogue.output"));
                java.nio.file.Files.createDirectories(output);
                java.nio.file.Files.writeString(output.resolve("schema-only.sql"), dump.getStdout());
                java.nio.file.Files.writeString(output.resolve("image-id.txt"), postgres.getContainerInfo().getImageId());
                System.out.println("DFR-B02-01A END fresh catalogue");
            } finally {
                c.rollback();
            }
        }
    }

    private static Set<String> capture(Connection c, String label, String sql) throws Exception {
        Set<String> firstColumn = new TreeSet<>();
        System.out.println("DFR-CATALOGUE " + label);
        try (var statement = c.createStatement(); ResultSet rs = statement.executeQuery(sql)) {
            int count = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                firstColumn.add(rs.getString(1));
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= count; i++) {
                    if (i > 1) row.append(" | ");
                    row.append(rs.getMetaData().getColumnLabel(i)).append('=').append(rs.getString(i));
                }
                System.out.println(row);
            }
        }
        return firstColumn;
    }
}
