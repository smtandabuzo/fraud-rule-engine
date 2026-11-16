package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.*;

/** The executable CLI's core smoke path against real disposable PostgreSQL. */
class SyntheticAtmLocalDemoMainIntegrationTest {
    @Test void tcReleaseLocalSmokeChecksApprovedBlockedAndUnavailablePersistentOutcomes()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            try (var c=DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
                 var st=c.createStatement()) {
                st.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var ds=new PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl());
            ds.setUser(pg.getUsername());
            ds.setPassword(pg.getPassword());

            var approved=SyntheticAtmLocalDemoMain.run(ds,
                    SyntheticAtmFraudGate.Verdict.APPROVED,"SYN000000001","00");
            assertTrue(approved.contains("persistedAuthorization=APPROVED"));
            // Same identity is a durable replay. No second issuer/fraud outcome.
            assertEquals(approved,SyntheticAtmLocalDemoMain.run(ds,
                    SyntheticAtmFraudGate.Verdict.BLOCKED,"SYN000000001","00"));
            var blocked=SyntheticAtmLocalDemoMain.run(ds,
                    SyntheticAtmFraudGate.Verdict.BLOCKED,"SYN000000002","05");
            assertTrue(blocked.contains("persistedIssuerCode=NONE"));
            var unavailable=SyntheticAtmLocalDemoMain.run(ds,
                    SyntheticAtmFraudGate.Verdict.UNAVAILABLE,"SYN000000003","91");
            assertTrue(unavailable.contains("persistedAuthorization=UNKNOWN"));
            assertThrows(IllegalStateException.class,() ->
                    SyntheticAtmLocalDemoMain.run(ds,
                            SyntheticAtmFraudGate.Verdict.BLOCKED,"SYN000000004","00"),
                    "A mismatched expected response must fail the smoke command");
        }
    }

    @Test void tcReleaseLocalSmokeRejectsInvalidFixtureInputsBeforeDatabaseAccess() {
        assertThrows(NullPointerException.class,() -> SyntheticAtmLocalDemoMain.run(
                null,SyntheticAtmFraudGate.Verdict.APPROVED,"SYN000000005","00"));
        var ds=new PGSimpleDataSource();
        assertThrows(IllegalArgumentException.class,() -> SyntheticAtmLocalDemoMain.run(
                ds,SyntheticAtmFraudGate.Verdict.APPROVED,"bad","00"));
        assertThrows(IllegalArgumentException.class,() -> SyntheticAtmLocalDemoMain.run(
                ds,SyntheticAtmFraudGate.Verdict.APPROVED,"SYN000000005","XX"));
    }
}
