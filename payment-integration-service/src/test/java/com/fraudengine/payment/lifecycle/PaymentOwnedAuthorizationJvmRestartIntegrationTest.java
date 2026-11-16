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
 * TC-09-009-JVM-DEATH: true child-JVM forced process death after the durable
 * original processing claim but before fraud completes; restart is a NEW JVM
 * using the same PostgreSQL, with only inspection permitted after expiry.
 */
class PaymentOwnedAuthorizationJvmRestartIntegrationTest {
    @Test void tc09009OwnedAuthorizationProcessDeathRestartsOnlyForInspection() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            try(var connection=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var statement=connection.createStatement()) {
                statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var folder=Files.createTempDirectory("spec09-process-death-");
            var entered=folder.resolve("fraud-entered.marker");
            var inspected=folder.resolve("restart-inspected.marker");
            Process first=null;
            Process second=null;
            try {
                first=start(pg,"crash",entered,folder.resolve("first.log"));
                awaitMarker(entered,first,Duration.ofSeconds(15));
                var source=new PGSimpleDataSource();
                source.setURL(pg.getJdbcUrl());
                source.setUser(pg.getUsername());
                source.setPassword(pg.getPassword());
                var owners=new JdbcPaymentRecoveryRepository(source);
                var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(source));
                var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                        "1115131025",10000,"710","010000");
                var before=payments.findRecordedAuthorization(command.paymentId()).orElseThrow();
                assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,before.payment().authorization());
                assertEquals(0,before.payment().version());
                assertNull(before.issuerResponseCode());
                assertTrue(owners.claimNext(Duration.ofSeconds(1)).isEmpty(),
                        "Alive original JVM owns processing, recovery may not inspect");

                first.destroyForcibly();
                assertTrue(first.waitFor(10,TimeUnit.SECONDS),"Original JVM must actually terminate");
                assertFalse(first.isAlive());
                // Use DB clock at claim time, then bounded wait to let the 500ms lease expire.
                Thread.sleep(850);
                second=start(pg,"restart",inspected,folder.resolve("restart.log"));
                assertTrue(second.waitFor(15,TimeUnit.SECONDS),"Restarted JVM must finish its inspection");
                assertEquals(0,second.exitValue(),
                        ()->"Restart probe failed: "+readLog(folder.resolve("restart.log")));
                assertEquals("RESTART_INSPECTED_NO_REPLAY",Files.readString(inspected));
                var after=payments.findRecordedAuthorization(command.paymentId()).orElseThrow();
                assertEquals(before,after,"Restart must not mutate payment or fabricate issuer response");
                assertEquals(JdbcPaymentRecoveryRepository.Status.REVIEW,
                        owners.status(command.paymentId()).orElseThrow());
            } finally {
                if(first!=null && first.isAlive()) first.destroyForcibly().waitFor(10,TimeUnit.SECONDS);
                if(second!=null && second.isAlive()) second.destroyForcibly().waitFor(10,TimeUnit.SECONDS);
            }
        }
    }

    private static Process start(PostgreSQLContainer<?> pg,String mode,Path marker,Path log)
            throws Exception {
        var java=Path.of(System.getProperty("java.home"),"bin","java").toString();
        var cp=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
        return new ProcessBuilder(List.of(java,"-cp",cp,
                PaymentOwnedAuthorizationCrashProbeMain.class.getName(),mode,pg.getJdbcUrl(),
                pg.getUsername(),pg.getPassword(),marker.toString()))
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private static void awaitMarker(Path marker,Process process,Duration deadline) throws Exception {
        long until=System.nanoTime()+deadline.toNanos();
        while(System.nanoTime()<until) {
            if(Files.exists(marker)) return;
            if(!process.isAlive()) throw new AssertionError("Child JVM exited before owned-fraud marker");
            Thread.sleep(50);
        }
        fail("Original JVM did not reach owned fraud within deadline");
    }

    private static String readLog(Path file) {
        try {return Files.readString(file);} catch(Exception ex) {return "No child log available";}
    }
}
