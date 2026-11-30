package com.fraudengine.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import java.sql.DriverManager;
import static org.junit.jupiter.api.Assertions.*;

class FlywayCompatibilityTest {
    @Test
    void explicitMigrationAndValidationOnDisposableDatabase() throws Exception {
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            var flyway = Flyway.configure()
                    .dataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword())
                    .locations("classpath:i1a-probe")
                    .baselineOnMigrate(false)
                    .cleanDisabled(true)
                    .validateOnMigrate(true)
                    .outOfOrder(false)
                    .load();
            assertEquals(1, flyway.migrate().migrationsExecuted);
            assertEquals(0, flyway.migrate().migrationsExecuted);
            flyway.validate();
            try (var connection = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
                 var statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT current_setting('server_version_num')::integer, (SELECT count(*) FROM i1a_probe)")) {
                assertTrue(rows.next());
                assertTrue(rows.getInt(1) >= 160000 && rows.getInt(1) < 170000);
                assertEquals(1, rows.getInt(2));
                System.out.println("I1A PostgreSQL version=" + rows.getInt(1)
                        + "; Flyway=" + Flyway.class.getPackage().getImplementationVersion()
                        + "; JDBC=" + connection.getMetaData().getDriverVersion());
            }
        }
    }
}
