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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SyntheticPaymentReplayCoordinatorIntegrationTest {
    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001",
                123456, "1115131025", 10000, "710", "010000");
    }

    private static SyntheticPaymentCommandService payments(PostgreSQLContainer<?> pg) {
        var ds = new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
    }

    private static void schema(PostgreSQLContainer<?> pg) throws Exception {
        try (var c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
             var statement = c.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    @Test void tc09005ReplayWaitObservesOriginalCommittedIssuerResponseWithoutReprocessing() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            schema(pg);
            var original = payments(pg);
            original.submit(command());
            var pool = Executors.newSingleThreadExecutor();
            try {
                var started = new CountDownLatch(1);
                var waiting = pool.submit(() -> {
                    started.countDown();
                    return new SyntheticPaymentReplayCoordinator(
                            payments(pg), Duration.ofSeconds(3), Duration.ofMillis(20))
                            .awaitCommitted(command().paymentId());
                });
                assertTrue(started.await(2, TimeUnit.SECONDS));
                // Commit using a separate repository instance after the reader has started.
                Thread.sleep(80);
                var result = original.saveIssuerDecision(command().paymentId(), 0,
                        new SyntheticIssuerAuthorization.Decision(
                                SyntheticPaymentLifecycle.Authorization.APPROVED, "00"));
                var observed = waiting.get(5, TimeUnit.SECONDS);
                assertEquals(result, observed);
                assertEquals("00", observed.issuerResponseCode());
                assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,
                        observed.payment().authorization());
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test void tc09005ReplayWaitDeadlineKeepsUnresolvedPendingWithoutInventingApproval() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            schema(pg);
            var original = payments(pg);
            original.submit(command());
            var snapshot = new SyntheticPaymentReplayCoordinator(
                    payments(pg), Duration.ofMillis(70), Duration.ofMillis(10))
                    .awaitCommitted(command().paymentId());
            assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                    snapshot.payment().authorization());
            assertNull(snapshot.issuerResponseCode());
            assertEquals(snapshot.payment(), original.find(command().paymentId()).orElseThrow());
        }
    }

    @Test void tc09005OrchestratorReplayWaitReturnsOriginalIssuer00WithoutSecondCalls() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg = new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            schema(pg);
            var original = payments(pg);
            original.submit(command());
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            var replay = new SyntheticPaymentAuthorizationOrchestrator(
                    new SyntheticPaymentFraudAssessmentService(payments(pg), (a,d) -> {
                        calls.incrementAndGet();
                        return SyntheticAtmFraudGate.Verdict.APPROVED;
                    }, Duration.ofMillis(250)),
                    payments(pg), terminal -> {
                        calls.incrementAndGet();
                        return new SyntheticIssuerAuthorization.TrustedFundsFixture("v1",10000);
                    }, Duration.ofSeconds(3), Duration.ofMillis(20));
            var pool = Executors.newSingleThreadExecutor();
            try {
                var submitted = new CountDownLatch(1);
                var future = pool.submit(() -> {
                    submitted.countDown();
                    return replay.authorize(command(), new SyntheticAtmFraudGate.TrustedAtmContext(
                            "synthetic-account-1", "synthetic-customer-1", "ZA", "fixture-v1"));
                });
                assertTrue(submitted.await(2, TimeUnit.SECONDS));
                Thread.sleep(100);
                original.saveIssuerDecision(command().paymentId(), 0,
                        new SyntheticIssuerAuthorization.Decision(
                                SyntheticPaymentLifecycle.Authorization.APPROVED, "00"));
                var response = future.get(5, TimeUnit.SECONDS);
                assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED, response.status());
                assertEquals("00", response.simulatedIssuerResponseCode());
                assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,
                        response.payment().authorization());
                assertEquals(0, calls.get(), "Replay must not re-invoke fraud or issuer dependencies");
            } finally {
                pool.shutdownNow();
            }
        }
    }
}
