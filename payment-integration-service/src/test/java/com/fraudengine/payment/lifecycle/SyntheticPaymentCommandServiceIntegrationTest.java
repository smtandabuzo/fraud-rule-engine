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

class SyntheticPaymentCommandServiceIntegrationTest {
    private static SyntheticPaymentCommand command(long amount) {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001", 123456,
                "1115131025", amount, "710", "010000");
    }
    private static SyntheticPaymentCommandService service(PostgreSQLContainer<?> postgres) {
        var dataSource = new PGSimpleDataSource();
        dataSource.setURL(postgres.getJdbcUrl());
        dataSource.setUser(postgres.getUsername());
        dataSource.setPassword(postgres.getPassword());
        return new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(dataSource));
    }
    private static void initialize(PostgreSQLContainer<?> postgres) throws Exception {
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                postgres.getUsername(), postgres.getPassword());
             var statement = connection.createStatement()) {
            statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    @Test void tc09005CommandReplayAcrossServiceInstancesPreservesRecordedOutcome() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var firstService = service(postgres);
            var command = command(10000);
            var first = firstService.submit(command);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED, first.status());
            var approved = firstService.resolveAuthorization(command.paymentId(), 0,
                    SyntheticPaymentLifecycle.Authorization.APPROVED);
            assertEquals(1, approved.version());

            var secondService = service(postgres);
            var replayed = secondService.submit(command);
            assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED, replayed.status());
            assertEquals(approved, replayed.payment());
            assertThrows(JdbcPaymentLifecycleRepository.ConflictingRequestException.class,
                    () -> secondService.submit(command(9999)));
            assertEquals(approved, secondService.find(command.paymentId()).orElseThrow());
        }
    }

    @Test void tc09001ServiceEnforcesVersionAndNoDispenseForUnknown() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var first = service(postgres);
            var competing = service(postgres);
            var command = command(10000);
            first.submit(command);
            var unknown = first.resolveAuthorization(command.paymentId(), 0,
                    SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            assertEquals(SyntheticPaymentLifecycle.Authorization.UNKNOWN, unknown.authorization());
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    () -> competing.resolveAuthorization(command.paymentId(), 0,
                            SyntheticPaymentLifecycle.Authorization.DECLINED));
            assertThrows(IllegalStateException.class,
                    () -> first.beginDispense(command.paymentId(), 1));
            assertThrows(IllegalStateException.class,
                    () -> competing.resolveAuthorization(command.paymentId(), 1,
                            SyntheticPaymentLifecycle.Authorization.APPROVED));
            assertEquals(unknown, competing.find(command.paymentId()).orElseThrow());
        }
    }

    @Test void tc09005ConcurrentIdenticalSubmissionsHaveOneCreatorAndSevenReplays() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var executor = java.util.concurrent.Executors.newFixedThreadPool(8);
            try {
                var start = new java.util.concurrent.CountDownLatch(1);
                var ready = new java.util.concurrent.CountDownLatch(8);
                var tasks = new java.util.ArrayList<java.util.concurrent.Future<JdbcPaymentLifecycleRepository.CreateResult>>();
                for (int i = 0; i < 8; i++) {
                    tasks.add(executor.submit(() -> {
                        ready.countDown();
                        if (!start.await(10, java.util.concurrent.TimeUnit.SECONDS))
                            throw new IllegalStateException("Concurrent test start expired");
                        return service(postgres).submit(command(10000));
                    }));
                }
                assertTrue(ready.await(10, java.util.concurrent.TimeUnit.SECONDS));
                start.countDown();
                int created = 0;
                int replayed = 0;
                for (var task : tasks) {
                    var result = task.get(30, java.util.concurrent.TimeUnit.SECONDS);
                    assertEquals(command(10000).paymentId(), result.payment().paymentId());
                    if (result.status() == JdbcPaymentLifecycleRepository.CreateStatus.CREATED) created++;
                    else if (result.status() == JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED) replayed++;
                }
                assertEquals(1, created);
                assertEquals(7, replayed);
                assertEquals(SyntheticPaymentLifecycle.Authorization.PENDING,
                        service(postgres).find(command(10000).paymentId()).orElseThrow().authorization());
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Test void tc09005ConcurrentConflictingSubmissionsDoNotReplaceWinner() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            initialize(postgres);
            var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                var start = new java.util.concurrent.CountDownLatch(1);
                var first = executor.submit(() -> {
                    start.await();
                    return service(postgres).submit(command(10000));
                });
                var second = executor.submit(() -> {
                    start.await();
                    return service(postgres).submit(command(20000));
                });
                start.countDown();
                var success = 0;
                var conflicts = 0;
                long winnerAmount = 0;
                for (var future : java.util.List.of(first,second)) {
                    try {
                        var result = future.get(30, java.util.concurrent.TimeUnit.SECONDS);
                        assertEquals(JdbcPaymentLifecycleRepository.CreateStatus.CREATED, result.status());
                        winnerAmount = result.payment().amountMinorUnits();
                        success++;
                    } catch (java.util.concurrent.ExecutionException error) {
                        if (error.getCause() instanceof JdbcPaymentLifecycleRepository.ConflictingRequestException)
                            conflicts++;
                        else throw error;
                    }
                }
                assertEquals(1, success);
                assertEquals(1, conflicts);
                assertEquals(winnerAmount, service(postgres)
                        .find(command(10000).paymentId()).orElseThrow().amountMinorUnits());
            } finally {
                executor.shutdownNow();
            }
        }
    }
}
