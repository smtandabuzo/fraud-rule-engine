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
}
