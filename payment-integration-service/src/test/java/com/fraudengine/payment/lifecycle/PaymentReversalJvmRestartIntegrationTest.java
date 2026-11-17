package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TC-09-013 JVM death/restart: terminate the first child JVM AFTER one durable
 * reversal intent is committed. A separate JVM reopens the same PostgreSQL,
 * fences duplicate registration and applies signed synthetic fixture evidence.
 * Not a real issuer reversal or physical dispense.
 */
class PaymentReversalJvmRestartIntegrationTest {
    @Test void tc09013ReversalIntentSurvivesForcedProcessDeathAndReconcilesOnce()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            try (var connection=DriverManager.getConnection(pg.getJdbcUrl(),
                    pg.getUsername(),pg.getPassword());
                 var statement=connection.createStatement()) {
                statement.execute(Files.readString(
                        Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var folder=Files.createTempDirectory("spec09-reversal-death-");
            var committed=folder.resolve("intent-committed.marker");
            var reconciled=folder.resolve("restart-reconciled.marker");
            Process first=null;
            Process second=null;
            try {
                first=start(pg,"crash",committed,folder.resolve("first.log"));
                awaitMarker(committed,first,Duration.ofSeconds(15));
                var ds=new PGSimpleDataSource();
                ds.setURL(pg.getJdbcUrl());
                ds.setUser(pg.getUsername());
                ds.setPassword(pg.getPassword());
                var attempts=new JdbcPaymentReversalAttemptRepository(ds);
                var payment=new SyntheticPaymentCommand("ATM00001","SYN000000001",
                        123456,"1116123000",10000,"710","010000");
                var before=attempts.find(payment.paymentId()).orElseThrow();
                assertEquals("PENDING",before.status());

                first.destroyForcibly();
                assertTrue(first.waitFor(10,TimeUnit.SECONDS),
                        "Initial payment JVM must terminate");
                assertFalse(first.isAlive());

                second=start(pg,"restart",reconciled,folder.resolve("restart.log"));
                assertTrue(second.waitFor(20,TimeUnit.SECONDS),
                        "Fresh JVM must complete inspection/reconciliation");
                assertEquals(0,second.exitValue(),
                        ()->"Reversal restart probe failed: "+
                                readLog(folder.resolve("restart.log")));
                assertEquals("RESTART_RECONCILED_ONCE",Files.readString(reconciled));

                var after=attempts.find(payment.paymentId()).orElseThrow();
                assertEquals(before.paymentId(),after.paymentId());
                assertEquals(before.token(),after.token(),
                        "Reversal attempt identity must survive JVM termination");
                assertEquals(before.fingerprint(),after.fingerprint());
                assertEquals(before.originalDe90(),after.originalDe90());
                assertEquals("CONFIRMED",after.status());
                try(var connection=DriverManager.getConnection(pg.getJdbcUrl(),
                        pg.getUsername(),pg.getPassword());
                    var statement=connection.prepareStatement("""
                            SELECT COUNT(*) FROM payment_reversal_outcome_evidence
                             WHERE payment_id=?
                            """)) {
                    statement.setObject(1,payment.paymentId());
                    try(var result=statement.executeQuery()) {
                        assertTrue(result.next());
                        assertEquals(1,result.getInt(1),
                                "Restart must retain only one signed fixture receipt");
                    }
                }
            } finally {
                if(first!=null && first.isAlive())
                    first.destroyForcibly().waitFor(10,TimeUnit.SECONDS);
                if(second!=null && second.isAlive())
                    second.destroyForcibly().waitFor(10,TimeUnit.SECONDS);
            }
        }
    }

    private static Process start(PostgreSQLContainer<?> pg,String mode,Path marker,Path log)
            throws Exception {
        var java=Path.of(System.getProperty("java.home"),"bin","java").toString();
        var cp=System.getProperty("surefire.test.class.path",
                System.getProperty("java.class.path"));
        return new ProcessBuilder(List.of(java,"-cp",cp,
                PaymentReversalJvmCrashProbeMain.class.getName(),mode,pg.getJdbcUrl(),
                pg.getUsername(),pg.getPassword(),marker.toString()))
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private static void awaitMarker(Path marker,Process process,Duration deadline)
            throws Exception {
        long until=System.nanoTime()+deadline.toNanos();
        while(System.nanoTime()<until) {
            if(Files.exists(marker)) return;
            if(!process.isAlive())
                fail("Initial reversal JVM exited before committing attempt");
            Thread.sleep(50);
        }
        fail("Initial reversal JVM did not reach committed-intent marker");
    }

    private static String readLog(Path log) {
        try {return Files.readString(log);}
        catch(Exception ignored) {return "Child process log unavailable";}
    }
}
