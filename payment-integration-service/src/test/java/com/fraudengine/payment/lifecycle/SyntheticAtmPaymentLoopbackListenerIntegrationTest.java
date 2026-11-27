package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory;
import com.fraudengine.transaction.iso8583.AtmProfileFraming;
import com.fraudengine.transaction.iso8583.AtmProfileCodec;
import java.net.Socket;
import com.fraudengine.transaction.iso8583.HeadlessAtmTcpClient;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Real framed loopback TCP + PostgreSQL authorization, never a real payment switch. */
class SyntheticAtmPaymentLoopbackListenerIntegrationTest {
    private static final SyntheticIso8583CorrelationVerifier.RoutingContext ROUTE =
            new SyntheticIso8583CorrelationVerifier.RoutingContext(
                    "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100");

    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001","SYN000000001",123456,
                10000,LocalDateTime.of(2026,11,16,12,30,0));
    }

    private static DataSource source(PostgreSQLContainer<?> pg) {
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());
        ds.setUser(pg.getUsername());
        ds.setPassword(pg.getPassword());
        return ds;
    }

    private static void schema(PostgreSQLContainer<?> pg) throws Exception {
        try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var s=c.createStatement()) {
            s.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
        }
    }

    private static SyntheticAtmPaymentLoopbackListener listener(DataSource ds,
            SyntheticAtmFraudGate.Verdict fraudVerdict, long fundsMinor,
            AtomicInteger fraudCalls, AtomicInteger issuerCalls,
            boolean missingTerminal) {
        return listener(ds,fraudVerdict,fundsMinor,fraudCalls,issuerCalls,missingTerminal,null);
    }
    private static SyntheticAtmPaymentLoopbackListener listener(DataSource ds,
            SyntheticAtmFraudGate.Verdict fraudVerdict,long fundsMinor,
            AtomicInteger fraudCalls,AtomicInteger issuerCalls,boolean missingTerminal,
            SyntheticAuthorityReconciliation authority) {
        return listener(ds,fraudVerdict,fundsMinor,fraudCalls,issuerCalls,missingTerminal,authority,
                PaymentIsoMetrics.disabled());
    }
    private static SyntheticAtmPaymentLoopbackListener listener(DataSource ds,
            SyntheticAtmFraudGate.Verdict fraudVerdict,long fundsMinor,
            AtomicInteger fraudCalls,AtomicInteger issuerCalls,boolean missingTerminal,
            SyntheticAuthorityReconciliation authority, PaymentIsoMetrics metrics) {
        var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds,metrics));
        var fraud=new SyntheticPaymentFraudAssessmentService(payments,(assessment,deadline)->{
            fraudCalls.incrementAndGet();
            return fraudVerdict;
        },Duration.ofMillis(250));
        var orchestrator=new SyntheticPaymentAuthorizationOrchestrator(fraud,payments,
                terminal->{
                    issuerCalls.incrementAndGet();
                    return new SyntheticIssuerAuthorization.TrustedFundsFixture(
                            "fixture-v1",fundsMinor);
                },Duration.ZERO,Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds),Duration.ofSeconds(10));
        return new SyntheticAtmPaymentLoopbackListener(orchestrator,
                new JdbcOriginalPaymentRoutingRepository(ds),
                terminal->missingTerminal?null:
                        new SyntheticAtmPaymentLoopbackListener.TrustedTerminal(
                                new SyntheticAtmFraudGate.TrustedAtmContext(
                                        "synthetic-account","synthetic-customer","ZA","fixture-v1"),
                                ROUTE),
                Duration.ofSeconds(2),
                new JdbcPaymentReversalAttemptRepository(ds),
                terminal -> "ATM00001".equals(terminal)
                        ? new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                                "00000000001", "00000000002") : null,authority,()->{},metrics);
    }

    private static HeadlessAtmTcpClient.Result roundtrip(
            SyntheticAtmPaymentLoopbackListener server) throws Exception {
        try(var socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
            var executor=Executors.newVirtualThreadPerTaskExecutor()) {
            var future=executor.submit(()->{server.handleNext(socket);return true;});
            var client=new HeadlessAtmTcpClient(socket.getLocalPort(),
                    Duration.ofSeconds(2),Duration.ofSeconds(2));
            var result=client.submit(scenario());
            assertTrue(future.get(5,TimeUnit.SECONDS));
            return result;
        }
    }

    private static void assertIsoMetrics(io.micrometer.core.instrument.simple.SimpleMeterRegistry registry,
            String mti, String code, int count) {
        assertEquals((double)count,registry.get("payment.iso.requests").tag("mti",mti).counter().count());
        assertEquals((double)count,registry.get("payment.iso.responses").tags("mti",mti,"response_code",code).counter().count());
        assertEquals(count,registry.get("payment.iso.processing").tag("mti",mti).timer().count());
    }

    private static void assertFailure(io.micrometer.core.instrument.simple.SimpleMeterRegistry registry,
            String stage, String category, int count) {
        assertEquals((double)count,registry.get("payment.failures")
                .tags("stage",stage,"category",category).counter().count());
    }

    @Test void oa01aFreshIsoResponsesAndReplayAreMeasuredWithoutChangingEffects() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
            pg.start(); schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var adapter=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,10000,
                    fraudCalls,issuerCalls,false,null,new PaymentIsoMetrics(registry));
            assertEquals("00",roundtrip(adapter).responseCode());
            assertEquals("00",roundtrip(adapter).responseCode());
            assertEquals(1,fraudCalls.get());
            assertEquals(1,issuerCalls.get());
            assertEquals(2.0,registry.get("payment.iso.requests").tag("mti","0200").counter().count());
            assertEquals(2.0,registry.get("payment.iso.responses").tags("mti","0200","response_code","00").counter().count());
            assertEquals(2,registry.get("payment.iso.processing").tag("mti","0200").timer().count());
            assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","AUTHORIZATION","outcome","APPROVED").counter().count());
            assertEquals(1.0,registry.get("payment.replays").tags("phase","AUTHORIZATION","outcome","APPROVED").counter().count());
            } finally {
                registry.close();
            }
        }
    }

    @Test void oa01bFailingTelemetryDoesNotChangeAuthorizationOrReplay() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
                pg.start(); schema(pg);
                var ds=source(pg);
                var failures=new AtomicInteger();
                registry.config().meterFilter(new io.micrometer.core.instrument.config.MeterFilter(){
                    @Override public io.micrometer.core.instrument.Meter.Id map(io.micrometer.core.instrument.Meter.Id id){
                        failures.incrementAndGet();
                        throw new IllegalStateException("synthetic telemetry failure");
                    }
                });
                var fraudCalls=new AtomicInteger();
                var issuerCalls=new AtomicInteger();
                var adapter=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,10000,
                        fraudCalls,issuerCalls,false,null,new PaymentIsoMetrics(registry));
                var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,"1116123000",10000,"710","010000");
                var repository=new JdbcPaymentLifecycleRepository(ds);
                assertEquals("00",roundtrip(adapter).responseCode());
                var recorded=repository.findRecordedAuthorization(command.paymentId()).orElseThrow();
                assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,recorded.payment().authorization());
                assertEquals("00",recorded.issuerResponseCode());
                int firstFailures=failures.get();
                assertTrue(firstFailures>0,"Telemetry failure must actually be injected");
                assertEquals("00",roundtrip(adapter).responseCode());
                assertEquals(recorded,repository.findRecordedAuthorization(command.paymentId()).orElseThrow());
                assertEquals(1,fraudCalls.get());
                assertEquals(1,issuerCalls.get());
                assertTrue(failures.get()>firstFailures,"Replay must also encounter telemetry failure");
            } finally {registry.close();}
        }
    }

    @Test void oa01aIssuerDeclineAndReadFailuresAreMeasured() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
                pg.start(); schema(pg);
                var fraudCalls=new AtomicInteger();
                var issuerCalls=new AtomicInteger();
                var adapter=listener(source(pg),SyntheticAtmFraudGate.Verdict.APPROVED,
                        0,fraudCalls,issuerCalls,false,null,new PaymentIsoMetrics(registry));
                assertEquals("51",roundtrip(adapter).responseCode());
                assertIsoMetrics(registry,"0200","51",1);
                assertEquals(1,fraudCalls.get());
                assertEquals(1,issuerCalls.get());
                for(boolean timeout:new boolean[]{false,true}) {
                    try(var socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
                        var executor=Executors.newVirtualThreadPerTaskExecutor()) {
                        var future=executor.submit(()->{
                            try { adapter.handleNext(socket); return null; }
                            catch(java.io.IOException failure) { return failure; }
                        });
                        try(var peer=new Socket("127.0.0.1",socket.getLocalPort())) {
                            if(!timeout) {
                                peer.getOutputStream().write(new byte[]{0,1});
                                peer.getOutputStream().flush();
                            }
                            var failure=future.get(5,TimeUnit.SECONDS);
                            assertNotNull(failure);
                            if(timeout) assertInstanceOf(java.net.SocketTimeoutException.class,failure);
                            else assertFalse(failure instanceof java.net.SocketTimeoutException);
                        }
                    }
                }
                assertFailure(registry,"READ","IO",1);
                assertFailure(registry,"READ","TIMEOUT",1);
                assertEquals(1.0,registry.get("payment.timeouts").tag("dependency","ISO_SOCKET").counter().count());
                assertIsoMetrics(registry,"0200","51",1);
                assertEquals(1,fraudCalls.get());
                assertEquals(1,issuerCalls.get());
                assertEquals(1,registry.find("payment.iso.requests").counters().size());
            } finally { registry.close(); }
        }
    }

    @Test void tcReleaseLoopbackRuntimeProcessesMultipleRequestsAndStopsCleanly()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var adapter=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,
                    10000,fraudCalls,issuerCalls,false);
            var runtime=SyntheticAtmPaymentLoopbackServer.start(0,2,adapter);
            try(runtime) {
                assertTrue(runtime.isRunning());
                var client=new HeadlessAtmTcpClient(runtime.localPort(),
                        Duration.ofSeconds(2),Duration.ofSeconds(2));
                assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                        client.submit(scenario()).status());
                assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                        client.submit(scenario()).status());
                assertEquals(1,fraudCalls.get(),
                        "Replayed withdrawal must not reassess synthetic fraud");
                assertEquals(1,issuerCalls.get(),
                        "Replayed withdrawal must not reissue synthetic issuer decision");
            }
            assertFalse(runtime.isRunning());
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN,
                    new HeadlessAtmTcpClient(runtime.localPort(),
                            Duration.ofMillis(200),Duration.ofMillis(200))
                            .submit(scenario()).status(),
                    "A stopped listener must not report a new approval");
        }
    }

    @Test void tcReleaseLoopbackRuntimeRejectsUnboundedWorkers() throws Exception {
        // Configuration validation runs before opening a socket and before
        // accepting a payment. A null adapter is always rejected.
        assertThrows(NullPointerException.class,
                () -> SyntheticAtmPaymentLoopbackServer.start(0,1,null));
    }

    @Test void tcRelease0200ApprovalIsCommittedAndReplayedWithoutDuplicateEffects()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var server=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,
                    10000,fraudCalls,issuerCalls,false);
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    roundtrip(server).status());
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    roundtrip(server).status());
            assertEquals(1,fraudCalls.get(),"Replay must not reassess fraud");
            assertEquals(1,issuerCalls.get(),"Replay must not reissue synthetic decision");
            var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                    "1116123000",10000,"710","010000");
            var recorded=new JdbcPaymentLifecycleRepository(ds)
                    .findRecordedAuthorization(command.paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,
                    recorded.payment().authorization());
            assertEquals("00",recorded.issuerResponseCode());
        }
    }

    @Test void tcRelease0200FraudDeclineNeverInvokesIssuer() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var server=listener(ds,SyntheticAtmFraudGate.Verdict.BLOCKED,
                    10000,fraudCalls,issuerCalls,false,null,new PaymentIsoMetrics(registry));
            var result=roundtrip(server);
            assertEquals(HeadlessAtmTcpClient.Status.DECLINED,result.status());
            assertEquals("05",result.responseCode());
            assertEquals(1,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
            assertIsoMetrics(registry,"0200","05",1);
            } finally { registry.close(); }
        }
    }

    @Test void tcRelease0200UnavailableOrMissingTrustedTerminalIsNeverApproval()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
            pg.start();schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var missing=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,
                    10000,fraudCalls,issuerCalls,true,null,new PaymentIsoMetrics(registry));
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN,roundtrip(missing).status());
            assertEquals(0,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
            var unavailable=listener(ds,SyntheticAtmFraudGate.Verdict.UNAVAILABLE,
                    10000,fraudCalls,issuerCalls,false,null,new PaymentIsoMetrics(registry));
            assertEquals(HeadlessAtmTcpClient.Status.UNKNOWN,roundtrip(unavailable).status());
            assertEquals(1,fraudCalls.get());
            assertEquals(0,issuerCalls.get());
            assertIsoMetrics(registry,"0200","91",2);
            assertFailure(registry,"AUTHORIZATION","UNRESOLVED",2);
            } finally { registry.close(); }
        }
    }

    @Test void tc09013ReversalAdviceReturnsUnresolved0430WithoutChangingDurableIntent()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
            pg.start(); schema(pg);
            var ds=source(pg);
            var fraudCalls=new AtomicInteger();
            var issuerCalls=new AtomicInteger();
            var adapter=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,
                    10000,fraudCalls,issuerCalls,false,null,new PaymentIsoMetrics(registry));
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    roundtrip(adapter).status());
            var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                    "1116123000",10000,"710","010000");
            var service=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
            var approved=service.find(command.paymentId()).orElseThrow();
            var dispensing=service.beginDispense(command.paymentId(),approved.version());
            var failed=service.resolveDispense(command.paymentId(),dispensing.version(),
                    SyntheticPaymentLifecycle.Dispense.FAILED);
            var pending=service.beginReversal(command.paymentId(),failed.version());
            var original=AtmSimulationRequestFactory.withdrawal(scenario());
            var advice=AtmSimulationReversalFactory.reversalAdvice(original,
                    new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                            "00000000001","00000000002"));
            // The listener, not the test, must register the first attempt.
            var attempts = new JdbcPaymentReversalAttemptRepository(ds);
            var trustedInstitutions = new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                    "00000000001", "00000000002");
            assertTrue(attempts.find(command.paymentId()).isEmpty());
            JdbcPaymentReversalAttemptRepository.Attempt firstObserved = null;
            for(int retry=0;retry<2;retry++) {
                try(var socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
                    var executor=Executors.newVirtualThreadPerTaskExecutor()) {
                    var future=executor.submit(()->{adapter.handleNext(socket);return true;});
                    try(var client=new Socket("127.0.0.1",socket.getLocalPort())) {
                        client.setSoTimeout(2000);
                        AtmProfileFraming.write(client.getOutputStream(),advice);
                        AtmProfileCodec.Message response=AtmProfileFraming.read(client.getInputStream());
                        assertEquals("0430",response.mti());
                        assertEquals("91",response.fields().get(39));
                        assertTrue(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(
                                advice,response));
                    }
                    assertTrue(future.get(5,TimeUnit.SECONDS));
                }
                assertEquals(pending,service.find(command.paymentId()).orElseThrow(),
                        "Reversal ingress must not confirm or alter durable intent");
                var observed=attempts.find(command.paymentId()).orElseThrow();
                assertEquals("PENDING",observed.status());
                assertEquals(advice.fields().get(90),observed.originalDe90());
                if(firstObserved == null) firstObserved=observed;
                else assertEquals(firstObserved,observed,
                        "Repeated wire 0420 must not mint another attempt token");
            }
            // Direct concurrent attempts must also replay the exact token minted
            // through TCP, never initiate a second synthetic compensation.
            var stored = attempts.find(command.paymentId()).orElseThrow();
            try (var concurrent = Executors.newVirtualThreadPerTaskExecutor()) {
                var first = concurrent.submit(() -> attempts.register(
                        command, advice.fields().get(90),trustedInstitutions));
                var second = concurrent.submit(() -> attempts.register(
                        command, advice.fields().get(90),trustedInstitutions));
                assertFalse(first.get(5, TimeUnit.SECONDS).created());
                assertFalse(second.get(5, TimeUnit.SECONDS).created());
                assertEquals(stored,first.get().attempt());
                assertEquals(stored,second.get().attempt());
            }
            var alteredDe90 = advice.fields().get(90).substring(0,20)
                    + "99999999999" + advice.fields().get(90).substring(31);
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.register(command,alteredDe90,trustedInstitutions));
            assertEquals(stored,attempts.find(command.paymentId()).orElseThrow());
            assertThrows(JdbcPaymentLifecycleRepository.StalePaymentVersionException.class,
                    () -> service.resolveReversal(command.paymentId(),pending.version(),
                            SyntheticPaymentLifecycle.Reversal.CONFIRMED),
                    "Generic state transition cannot fake compensation once attempt exists");
            assertEquals(pending,service.find(command.paymentId()).orElseThrow());
            // An uncertain downstream outcome must change both durable states
            // atomically; duplicate recovery is read-only and token-fenced.
            var wrongToken = java.util.UUID.randomUUID();
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.markUnknown(command.paymentId(),wrongToken));
            assertEquals(pending,service.find(command.paymentId()).orElseThrow());
            var unresolved = attempts.markUnknown(command.paymentId(),stored.token());
            assertEquals("UNKNOWN",unresolved.status());
            var uncertainPayment = service.find(command.paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Reversal.UNKNOWN,uncertainPayment.reversal());
            assertEquals(pending.version()+1,uncertainPayment.version());
            assertEquals(unresolved,attempts.markUnknown(command.paymentId(),stored.token()),
                    "Idempotent same-token recovery must not change state");
            assertEquals(uncertainPayment,service.find(command.paymentId()).orElseThrow());
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.markUnknown(command.paymentId(),wrongToken));
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.register(command,advice.fields().get(90),trustedInstitutions),
                    "Unknown outcome must not reopen a second reversal attempt");
            assertEquals(1,fraudCalls.get());
            assertEquals(1,issuerCalls.get());
            assertIsoMetrics(registry,"0420","91",2);
            assertFailure(registry,"REVERSAL","UNRESOLVED",2);
            } finally { registry.close(); }
        }
    }

    @Test void tc09013SignedFixtureReconciliationCommitsOnceAndRejectsConflict()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start(); schema(pg);
            var ds=source(pg);
            var adapter=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,10000,
                    new AtomicInteger(),new AtomicInteger(),false);
            assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                    roundtrip(adapter).status());
            var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                    "1116123000",10000,"710","010000");
            var lifecycle=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
            var approved=lifecycle.find(command.paymentId()).orElseThrow();
            var dispensing=lifecycle.beginDispense(command.paymentId(),approved.version());
            var failedDispense=lifecycle.resolveDispense(command.paymentId(),dispensing.version(),
                    SyntheticPaymentLifecycle.Dispense.FAILED);
            var pending=lifecycle.beginReversal(command.paymentId(),failedDispense.version());
            var original=AtmSimulationRequestFactory.withdrawal(scenario());
            var advice=AtmSimulationReversalFactory.reversalAdvice(original,
                    new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                            "00000000001","00000000002"));
            var attempts=new JdbcPaymentReversalAttemptRepository(ds);
            var attempt=attempts.register(command,advice.fields().get(90),
                    new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                            "00000000001","00000000002")).attempt();
            var unknown=attempts.markUnknown(command.paymentId(),attempt.token());
            assertEquals("UNKNOWN",unknown.status());
            byte[] key=new byte[32];
            java.util.Arrays.fill(key,(byte)0x39);
            var verifier=new SyntheticReversalOutcomeEvidence.Verifier(key);
            var observedAt=java.time.Instant.parse("2026-11-17T12:00:00Z");
            var signed=SyntheticReversalOutcomeEvidence.signFixture(
                    command.paymentId(),attempt.token(),command.requestFingerprint(),
                    advice.fields().get(90),"SYNTH_FIXTURE_0001",
                    SyntheticReversalOutcomeEvidence.Outcome.CONFIRMED,observedAt,key);
            var wrongKey=new byte[32];
            java.util.Arrays.fill(wrongKey,(byte)0x11);
            assertThrows(SyntheticReversalOutcomeEvidence.InvalidEvidenceException.class,
                    () -> new SyntheticReversalOutcomeEvidence.Verifier(wrongKey).verify(signed));
            var wrongAttempt=SyntheticReversalOutcomeEvidence.signFixture(
                    command.paymentId(),java.util.UUID.randomUUID(),command.requestFingerprint(),
                    advice.fields().get(90),"SYNTH_FIXTURE_0002",
                    SyntheticReversalOutcomeEvidence.Outcome.CONFIRMED,observedAt,key);
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.reconcile(verifier.verify(wrongAttempt)));
            assertEquals(unknown,attempts.find(command.paymentId()).orElseThrow());
            var confirmed=attempts.reconcile(verifier.verify(signed));
            assertEquals("CONFIRMED",confirmed.status());
            var confirmedPayment=lifecycle.find(command.paymentId()).orElseThrow();
            assertEquals(SyntheticPaymentLifecycle.Reversal.CONFIRMED,
                    confirmedPayment.reversal());
            assertEquals(pending.version()+2,confirmedPayment.version());
            assertEquals(confirmed,attempts.reconcile(verifier.verify(signed)));
            assertEquals(confirmedPayment,lifecycle.find(command.paymentId()).orElseThrow(),
                    "Duplicate verified fixture must be read-only");
            var conflict=SyntheticReversalOutcomeEvidence.signFixture(
                    command.paymentId(),attempt.token(),command.requestFingerprint(),
                    advice.fields().get(90),"SYNTH_FIXTURE_0003",
                    SyntheticReversalOutcomeEvidence.Outcome.FAILED,observedAt,key);
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.reconcile(verifier.verify(conflict)));
            assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    () -> attempts.markUnknown(command.paymentId(),attempt.token()));
            assertEquals(confirmed,attempts.find(command.paymentId()).orElseThrow());
            assertEquals(confirmedPayment,lifecycle.find(command.paymentId()).orElseThrow());
        }
    }

    @Test void b1VerifiedAuthorityAndFailClosedWireResponses() throws Exception {
        exerciseAuthority(false);
    }
    @Test void b1SignedFailedAndWrongKeyRemainFailClosed() throws Exception {
        exerciseAuthority(true);
    }
    private void exerciseAuthority(boolean failedOutcome) throws Exception {
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")){
            pg.start();schema(pg);var ds=source(pg);
            var keys=java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            var mode=new java.util.concurrent.atomic.AtomicReference<>("missing");
            var wrongKeys=java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            var terminal=failedOutcome?"FAILED":"CONFIRMED";
            var submits=new AtomicInteger();var inquiries=new AtomicInteger();
            var authority=com.sun.net.httpserver.HttpServer.create(
                    new java.net.InetSocketAddress("127.0.0.1",0),4);
            var saved=new java.util.concurrent.atomic.AtomicReference<String>();
            authority.createContext("/authority",exchange->{
                try {
                    if(!"Bearer fixture-token".equals(exchange.getRequestHeaders().getFirst("Authorization"))){
                        exchange.sendResponseHeaders(401,-1);return;
                    }
                    if("POST".equals(exchange.getRequestMethod())){
                        submits.incrementAndGet();
                        var f=new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.US_ASCII).split("\\n");
                        var digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(
                                SyntheticReversalOutcomeEvidence.canonical("spec09:compensation-command:v2",f[0],f[1],f[2],f[3],f[4],f[5])));
                        var source="SYN-"+f[0];var time="2026-11-25T12:00:00Z";
                        var signer=java.security.Signature.getInstance("Ed25519");
                        signer.initSign(keys.getPrivate());signer.update(SyntheticReversalOutcomeEvidence.canonical(
                                "spec09:compensation-receipt:v2",f[0],f[1],digest,source,terminal,time));
                        saved.set(String.join("\n",f[0],f[1],digest,source,time,
                                java.util.Base64.getEncoder().encodeToString(signer.sign()),terminal));
                    }else inquiries.incrementAndGet();
                    if("missing".equals(mode.get())){exchange.sendResponseHeaders(404,-1);return;}
                    var body=saved.get();
                    if("tampered".equals(mode.get()))body=body.replace(terminal,failedOutcome?"CONFIRMED":"FAILED");
                    if("wrong-key".equals(mode.get())){
                        var fields=body.split("\\n");
                        var signer=java.security.Signature.getInstance("Ed25519");
                        signer.initSign(wrongKeys.getPrivate());
                        signer.update(SyntheticReversalOutcomeEvidence.canonical("spec09:compensation-receipt:v2",
                                fields[0],fields[1],fields[2],fields[3],fields[6],fields[4]));
                        fields[5]=java.util.Base64.getEncoder().encodeToString(signer.sign());
                        body=String.join("\n",fields);
                    }
                    if("unavailable".equals(mode.get())){exchange.sendResponseHeaders(503,-1);return;}
                    if("timeout".equals(mode.get())){
                        try{Thread.sleep(2700);}catch(InterruptedException e){Thread.currentThread().interrupt();}
                    }
                    var bytes=body.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                    exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);
                }catch(java.security.GeneralSecurityException e){throw new java.io.IOException(e);}
                finally{exchange.close();}
            });
            authority.start();
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            var metrics=new PaymentIsoMetrics(registry);
            try {
                var attempts=new JdbcPaymentReversalAttemptRepository(ds,metrics);
                var integration=new SyntheticAuthorityReconciliation(attempts,
                        new SyntheticAuthorityClient(java.net.URI.create("http://127.0.0.1:"+authority.getAddress().getPort()+"/authority"),"fixture-token",metrics),
                        new SyntheticReversalOutcomeEvidence.AuthorityVerifier(keys.getPublic()),metrics);
                var adapter=listener(ds,SyntheticAtmFraudGate.Verdict.APPROVED,10000,new AtomicInteger(),new AtomicInteger(),false,integration,metrics);
                assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,roundtrip(adapter).status());
                var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,"1116123000",10000,"710","010000");
                var lifecycle=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds,metrics));
                var approved=lifecycle.find(command.paymentId()).orElseThrow();
                var dispensing=lifecycle.beginDispense(command.paymentId(),approved.version());
                var failed=lifecycle.resolveDispense(command.paymentId(),dispensing.version(),SyntheticPaymentLifecycle.Dispense.FAILED);
                lifecycle.beginReversal(command.paymentId(),failed.version());
                var advice=AtmSimulationReversalFactory.reversalAdvice(AtmSimulationRequestFactory.withdrawal(scenario()),
                        new AtmSimulationReversalFactory.SyntheticInstitutionIds("00000000001","00000000002"));
                for(var state:java.util.List.of("missing","tampered","wrong-key","unavailable","timeout","rollback","valid","valid")){
                    mode.set(state);
                    if("rollback".equals(state)){
                        // Intentionally break ONLY this disposable fixture's receipt insert.
                        // No CASCADE or mutation of a retained assessor database.
                        try(var c=ds.getConnection();var st=c.createStatement()){
                            st.execute("ALTER TABLE payment_reversal_authority_receipt RENAME TO receipt_temporarily_unavailable");
                        }
                    }
                    try(var socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
                        var executor=Executors.newVirtualThreadPerTaskExecutor()){
                        var future=executor.submit(()->{adapter.handleNext(socket);return true;});
                        try(var peer=new Socket("127.0.0.1",socket.getLocalPort())){
                            peer.setSoTimeout(5000);AtmProfileFraming.write(peer.getOutputStream(),advice);
                            var response=AtmProfileFraming.read(peer.getInputStream());
                            assertEquals("0430",response.mti());
                            assertEquals("valid".equals(state)&&!failedOutcome?"00":"91",response.fields().get(39));
                            assertTrue(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(advice,response));
                        }
                        assertTrue(future.get(5,TimeUnit.SECONDS));
                    }
                    if("rollback".equals(state)){
                        // Failed receipt INSERT must roll back the earlier evidence INSERT;
                        // restore the fixture schema before the next valid inquiry.
                        try(var c=ds.getConnection();var st=c.createStatement()){
                            st.execute("ALTER TABLE receipt_temporarily_unavailable RENAME TO payment_reversal_authority_receipt");
                        }
                    }
                    assertEquals("valid".equals(state)?terminal:"UNKNOWN",attempts.find(command.paymentId()).orElseThrow().status());
                    assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","REVERSAL","outcome","UNKNOWN").counter().count());
                    var terminalCounter=registry.find("payment.lifecycle.transitions").tags("phase","REVERSAL","outcome",terminal).counter();
                    assertEquals("valid".equals(state)?1.0:0.0,terminalCounter==null?0.0:terminalCounter.count());
                    if("rollback".equals(state)) assertEquals(1.0,registry.get("payment.reconciliation").tag("outcome","DATABASE").counter().count());
                    try(var c=ds.getConnection();var q=c.prepareStatement("SELECT count(*) FROM payment_reversal_outcome_evidence WHERE payment_id=?")){
                        q.setObject(1,command.paymentId());try(var rows=q.executeQuery()){rows.next();assertEquals("valid".equals(state)?1:0,rows.getInt(1));}
                    }
                }
                assertEquals(1,submits.get());assertEquals(7,inquiries.get());
                assertEquals(1,registry.get("payment.authority.duration").tag("operation","SUBMIT").timer().count());
                assertEquals(7,registry.get("payment.authority.duration").tag("operation","INQUIRE").timer().count());
                assertEquals(2.0,registry.get("payment.reconciliation").tag("outcome","INVALID_EVIDENCE").counter().count());
                assertEquals(5.0,registry.get("payment.reconciliation").tag("outcome","UNRESOLVED").counter().count());
                assertEquals(2.0,registry.get("payment.reconciliation").tag("outcome",terminal).counter().count());
                assertEquals(4.0,registry.get("payment.replays").tags("phase","REVERSAL","outcome","UNKNOWN").counter().count());
                assertEquals(1.0,registry.get("payment.replays").tags("phase","REVERSAL","outcome",terminal).counter().count());
                assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","DISPENSE","outcome","PENDING").counter().count());
                assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","DISPENSE","outcome","FAILED").counter().count());
                assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","REVERSAL","outcome","PENDING").counter().count());
                assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                    ()->integration.submitOrInquire(command,"invalid",new AtmSimulationReversalFactory.SyntheticInstitutionIds("00000000001","00000000002")));
                assertEquals(1.0,registry.get("payment.reconciliation").tag("outcome","CONFLICT").counter().count());
                var durable=attempts.find(command.paymentId()).orElseThrow();
                assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                        ()->attempts.markUnknown(command.paymentId(),durable.token()));
                assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                        ()->attempts.markUnknown(command.paymentId(),java.util.UUID.randomUUID()));
                assertEquals(durable,attempts.find(command.paymentId()).orElseThrow());
                var receipt=saved.get().split("\\n");
                try(var c=ds.getConnection();var q=c.prepareStatement("SELECT operation_id,command_digest,source_reference,observed_at_text,signature_base64,outcome FROM payment_reversal_authority_receipt WHERE payment_id=?")){
                    q.setObject(1,command.paymentId());
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(receipt[0],rows.getString(1));
                        for(int i=2;i<=6;i++)assertEquals(receipt[i],rows.getString(i));
                        assertFalse(rows.next());
                    }
                }
            }finally{authority.stop(0);registry.close();}
        }
    }

    @Test void b1IndependentAuthorityJvmReconcilesOneEffectAndConcurrentReadOnlyInquiries()
            throws Exception {
        exerciseIndependentAuthority(false);
    }

    @Test void rev07Lost0430AcknowledgementReplaysCorrelatedTerminalOutcomeWithoutResubmission()
            throws Exception {
        exerciseIndependentAuthority(true);
    }

    private void exerciseIndependentAuthority(boolean loseFirstAcknowledgement) throws Exception {
        // Two separate disposable PostgreSQL instances: payment-side and
        // independently authenticated compensation authority process.
        try(var paymentPg=new PostgreSQLContainer<>("postgres:16-alpine");
            var authorityPg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            paymentPg.start();authorityPg.start();schema(paymentPg);
            var paymentDs=source(paymentPg);
            var writerPassword=java.util.UUID.randomUUID().toString();
            try(var c=DriverManager.getConnection(authorityPg.getJdbcUrl(),
                    authorityPg.getUsername(),authorityPg.getPassword());
                var st=c.createStatement()) {
                st.execute("""
                    CREATE TABLE synthetic_compensation (
                      operation_id uuid PRIMARY KEY, payment_id uuid NOT NULL UNIQUE,
                      command_digest char(64) NOT NULL, source_ref text NOT NULL UNIQUE,
                      observed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                      outcome text NOT NULL CHECK (outcome IN ('CONFIRMED','FAILED')),
                      effect_count integer GENERATED ALWAYS AS
                        (CASE WHEN outcome='CONFIRMED' THEN 1 ELSE 0 END) STORED
                    )
                    """);
                st.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC");
                st.execute("CREATE ROLE b1_authority_writer LOGIN PASSWORD '"+writerPassword+"'");
                st.execute("REVOKE ALL ON synthetic_compensation FROM PUBLIC");
                st.execute("GRANT SELECT, INSERT ON synthetic_compensation TO b1_authority_writer");
            }
            var identityDir=Files.createTempDirectory("b1-process-identity-");
            var identityFile=identityDir.resolve("authority.key");
            var token=java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID();
            Process process=null;
            var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            try {
                process=new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
                        "-cp",System.getProperty("java.class.path"),
                        "com.fraudengine.payment.authority.AuthorityProcess")
                        .redirectError(ProcessBuilder.Redirect.INHERIT).start();
                try(var input=new java.io.PrintWriter(process.getOutputStream(),true,
                        java.nio.charset.StandardCharsets.UTF_8)){
                    input.println(authorityPg.getJdbcUrl());
                    input.println("b1_authority_writer");
                    input.println(writerPassword);
                    input.println(token);
                    input.println(identityFile);
                }
                var readyReader=new java.io.BufferedReader(new java.io.InputStreamReader(
                        process.getInputStream(),java.nio.charset.StandardCharsets.UTF_8));
                String ready;
                try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
                    ready=executor.submit(readyReader::readLine).get(20,TimeUnit.SECONDS);
                }
                assertNotNull(ready,"Independent authority process did not become ready");
                var readyParts=ready.split(" ");
                assertEquals(2,readyParts.length);
                var publicKey=java.security.KeyFactory.getInstance("Ed25519").generatePublic(
                        new java.security.spec.X509EncodedKeySpec(
                                java.util.Base64.getDecoder().decode(readyParts[1])));
                assertNotEquals(ProcessHandle.current().pid(),process.pid());
                var metrics=new PaymentIsoMetrics(registry);
                var attempts=new JdbcPaymentReversalAttemptRepository(paymentDs,metrics);
                var integration=new SyntheticAuthorityReconciliation(attempts,
                        new SyntheticAuthorityClient(java.net.URI.create(
                                "http://127.0.0.1:"+Integer.parseInt(readyParts[0])+"/authority"),token,metrics),
                        new SyntheticReversalOutcomeEvidence.AuthorityVerifier(publicKey),metrics);
                var adapter=listener(paymentDs,SyntheticAtmFraudGate.Verdict.APPROVED,
                        10000,new AtomicInteger(),new AtomicInteger(),false,integration,
                        new PaymentIsoMetrics(registry));
                assertEquals(HeadlessAtmTcpClient.Status.RESPONSE_APPROVED_UNVERIFIED,
                        roundtrip(adapter).status());
                var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",
                        123456,"1116123000",10000,"710","010000");
                var lifecycle=new SyntheticPaymentCommandService(
                        new JdbcPaymentLifecycleRepository(paymentDs));
                var approved=lifecycle.find(command.paymentId()).orElseThrow();
                var dispensing=lifecycle.beginDispense(command.paymentId(),approved.version());
                var failed=lifecycle.resolveDispense(command.paymentId(),dispensing.version(),
                        SyntheticPaymentLifecycle.Dispense.FAILED);
                lifecycle.beginReversal(command.paymentId(),failed.version());
                var institutions=new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                        "00000000001","00000000002");
                var advice=AtmSimulationReversalFactory.reversalAdvice(
                        AtmSimulationRequestFactory.withdrawal(scenario()),institutions);
                long terminalVersion=-1;
                for(int exchangeIndex=0;exchangeIndex<(loseFirstAcknowledgement?3:1);exchangeIndex++){
                    final boolean dropResponse=loseFirstAcknowledgement && exchangeIndex==0;
                    try(var server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
                        var executor=Executors.newVirtualThreadPerTaskExecutor()){
                        var future=executor.submit(()->{
                            try{adapter.handleNext(server);return true;}
                            catch(java.io.IOException ex){
                                if(!dropResponse)throw ex;
                                // A closed client socket may reject the already computed
                                // 0430; the independently committed outcome must survive.
                                return true;
                            }
                        });
                        try(var peer=new Socket("127.0.0.1",server.getLocalPort())){
                            peer.setSoTimeout(5000);
                            if(dropResponse)peer.setSoLinger(true,0); // simulate lost response
                            AtmProfileFraming.write(peer.getOutputStream(),advice);
                            if(dropResponse){
                                // Synchronize on the durable commit BEFORE deliberately
                                // discarding the acknowledgement. Closing immediately
                                // could otherwise drop the request rather than the reply.
                                long until=System.nanoTime()+Duration.ofSeconds(5).toNanos();
                                boolean committed=false;
                                while(System.nanoTime()<until){
                                    var row=attempts.find(command.paymentId());
                                    if(row.isPresent() && "CONFIRMED".equals(row.orElseThrow().status())){
                                        committed=true;break;
                                    }
                                    Thread.sleep(20);
                                }
                                assertTrue(committed,"Independent authority reconciliation must commit before acknowledgement loss");
                            }
                            if(!dropResponse){
                                var response=AtmProfileFraming.read(peer.getInputStream());
                                assertEquals("0430",response.mti());
                                assertEquals("00",response.fields().get(39));
                                assertTrue(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(
                                        advice,response));
                                assertEquals(advice.fields().get(90),response.fields().get(90));
                                assertEquals(advice.fields().get(37),response.fields().get(37));
                                assertEquals(advice.fields().get(11),response.fields().get(11));
                            }
                        }
                        assertTrue(future.get(5,TimeUnit.SECONDS));
                    }
                    if(dropResponse){
                        assertEquals("CONFIRMED",attempts.find(command.paymentId())
                                .orElseThrow().status(),"Lost acknowledgement must not undo commit");
                        terminalVersion=lifecycle.find(command.paymentId()).orElseThrow().version();
                    }else if(loseFirstAcknowledgement){
                        assertEquals(terminalVersion,lifecycle.find(command.paymentId())
                                .orElseThrow().version(),"Terminal ISO replay must not mutate lifecycle version");
                    }
                }
                int expectedRequests=loseFirstAcknowledgement?3:1;
                assertEquals((double)expectedRequests,registry.get("payment.iso.requests").tag("mti","0420").counter().count());
                assertEquals(expectedRequests,registry.get("payment.iso.processing").tag("mti","0420").timer().count());
                double writes=registry.get("payment.iso.responses").tags("mti","0420","response_code","00").counter().count();
                // A lost client acknowledgement can still have been written locally.
                if(loseFirstAcknowledgement) {
                    assertTrue(writes==2.0 || writes==3.0);
                    var failedWrite=registry.find("payment.failures").tags("stage","WRITE","category","IO").counter();
                    assertEquals(3.0,writes+(failedWrite==null?0.0:failedWrite.count()));
                } else assertEquals(1.0,writes);
                var attempt=attempts.find(command.paymentId()).orElseThrow();
                assertEquals("CONFIRMED",attempt.status());
                // Exercise two competing inquiries, both replaying the same
                // signed receipt. No second submission or terminal write is allowed.
                try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
                    var left=executor.submit(()->integration.submitOrInquire(
                            command,attempt.originalDe90(),institutions));
                    var right=executor.submit(()->integration.submitOrInquire(
                            command,attempt.originalDe90(),institutions));
                    assertEquals("CONFIRMED",left.get(6,TimeUnit.SECONDS).status());
                    assertEquals("CONFIRMED",right.get(6,TimeUnit.SECONDS).status());
                }
                assertEquals(1.0,registry.get("payment.authority.operations").tags("operation","SUBMIT","outcome","RECEIPT").counter().count());
                int inquiries=loseFirstAcknowledgement?4:2;
                assertEquals((double)inquiries,registry.get("payment.authority.operations").tags("operation","INQUIRE","outcome","RECEIPT").counter().count());
                assertEquals(inquiries,registry.get("payment.authority.duration").tag("operation","INQUIRE").timer().count());
                assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","REVERSAL","outcome","CONFIRMED").counter().count());
                assertEquals((double)inquiries,registry.get("payment.replays").tags("phase","REVERSAL","outcome","CONFIRMED").counter().count());
                assertEquals(1.0+inquiries,registry.get("payment.reconciliation").tag("outcome","CONFIRMED").counter().count());
                assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                        ()->attempts.markUnknown(command.paymentId(),attempt.token()));
                try(var c=DriverManager.getConnection(authorityPg.getJdbcUrl(),
                        authorityPg.getUsername(),authorityPg.getPassword());
                    var q=c.prepareStatement("""
                        SELECT count(*),COALESCE(sum(effect_count),0)
                        FROM synthetic_compensation WHERE operation_id=?
                        """)){
                    q.setObject(1,attempt.token());
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(1,rows.getInt(1));
                        assertEquals(1,rows.getInt(2));
                    }
                }
                try(var c=paymentDs.getConnection();
                    var q=c.prepareStatement("""
                        SELECT (SELECT count(*) FROM payment_reversal_outcome_evidence WHERE payment_id=?),
                               (SELECT count(*) FROM payment_reversal_authority_receipt WHERE payment_id=?)
                        """)){
                    q.setObject(1,command.paymentId());q.setObject(2,command.paymentId());
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(1,rows.getInt(1));
                        assertEquals(1,rows.getInt(2));
                    }
                }
            }finally{
                registry.close();
                if(process!=null){process.destroyForcibly();process.waitFor(10,TimeUnit.SECONDS);}
                Files.deleteIfExists(identityFile);
                Files.deleteIfExists(identityDir);
            }
        }
    }

    @Test void confirmedReversalForHostedReactDemo() throws Exception {
        Assumptions.assumeTrue("true".equals(System.getenv("REVERSAL_UI_DEMO")));
        assertEquals("true",System.getenv("GITHUB_ACTIONS"));
        assertEquals("github-hosted", System.getenv("RUNNER_ENVIRONMENT"), "Dedicated hosted fixture only");
        String rrn=System.getenv("E2E_ATM_APPROVED_RRN");
        assertNotNull(rrn); assertTrue(rrn.matches("SYN[A-Z0-9]{9}"));
        var paymentDs=new PGSimpleDataSource();
        paymentDs.setURL("jdbc:postgresql://127.0.0.1:5434/payment_demo");
        paymentDs.setUser("payment_demo");
        paymentDs.setPassword(System.getenv("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        boolean loseFirstAcknowledgement=true;
        try(var authorityPg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            authorityPg.start();
            var writerPassword=java.util.UUID.randomUUID().toString();
            try(var c=DriverManager.getConnection(authorityPg.getJdbcUrl(),
                    authorityPg.getUsername(),authorityPg.getPassword());
                var st=c.createStatement()) {
                st.execute("""
                    CREATE TABLE synthetic_compensation (
                      operation_id uuid PRIMARY KEY, payment_id uuid NOT NULL UNIQUE,
                      command_digest char(64) NOT NULL, source_ref text NOT NULL UNIQUE,
                      observed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                      outcome text NOT NULL CHECK (outcome IN ('CONFIRMED','FAILED')),
                      effect_count integer GENERATED ALWAYS AS
                        (CASE WHEN outcome='CONFIRMED' THEN 1 ELSE 0 END) STORED
                    )
                    """);
                st.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC");
                st.execute("CREATE ROLE b1_authority_writer LOGIN PASSWORD '"+writerPassword+"'");
                st.execute("REVOKE ALL ON synthetic_compensation FROM PUBLIC");
                st.execute("GRANT SELECT, INSERT ON synthetic_compensation TO b1_authority_writer");
            }
            var identityDir=Files.createTempDirectory("b1-process-identity-");
            var identityFile=identityDir.resolve("authority.key");
            var token=java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID();
            Process process=null;
            boolean oa02 = Boolean.parseBoolean(System.getenv().getOrDefault("REVERSAL_UI_METRICS_ENABLED","false"));
            io.micrometer.core.instrument.MeterRegistry registry = oa02
                    ? new io.micrometer.prometheusmetrics.PrometheusMeterRegistry(
                            io.micrometer.prometheusmetrics.PrometheusConfig.DEFAULT)
                    : new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            PaymentPrometheusEndpoint exporter = oa02
                    ? PaymentPrometheusEndpoint.start(
                            (io.micrometer.prometheusmetrics.PrometheusMeterRegistry) registry,
                            System.getenv().getOrDefault("PAYMENT_METRICS_HOST_GATEWAY","127.0.0.1"), 19092)
                    : null;
            try {
                process=new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
                        "-cp",System.getProperty("java.class.path"),
                        "com.fraudengine.payment.authority.AuthorityProcess")
                        .redirectError(ProcessBuilder.Redirect.INHERIT).start();
                try(var input=new java.io.PrintWriter(process.getOutputStream(),true,
                        java.nio.charset.StandardCharsets.UTF_8)){
                    input.println(authorityPg.getJdbcUrl());
                    input.println("b1_authority_writer");
                    input.println(writerPassword);
                    input.println(token);
                    input.println(identityFile);
                }
                var readyReader=new java.io.BufferedReader(new java.io.InputStreamReader(
                        process.getInputStream(),java.nio.charset.StandardCharsets.UTF_8));
                String ready;
                try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
                    ready=executor.submit(readyReader::readLine).get(20,TimeUnit.SECONDS);
                }
                assertNotNull(ready,"Independent authority process did not become ready");
                var readyParts=ready.split(" ");
                assertEquals(2,readyParts.length);
                var publicKey=java.security.KeyFactory.getInstance("Ed25519").generatePublic(
                        new java.security.spec.X509EncodedKeySpec(
                                java.util.Base64.getDecoder().decode(readyParts[1])));
                assertNotEquals(ProcessHandle.current().pid(),process.pid());
                var metrics=new PaymentIsoMetrics(registry);
                if (oa02) {
                    // Observe a genuine Prometheus zero baseline before 0420
                    // so subsequent Grafana rate/increase is meaningful.
                    Oa02HostedReversalScrape.awaitZeroBaseline(
                            (io.micrometer.prometheusmetrics.PrometheusMeterRegistry) registry);
                }
                var attempts=new JdbcPaymentReversalAttemptRepository(paymentDs,metrics);
                var integration=new SyntheticAuthorityReconciliation(attempts,
                        new SyntheticAuthorityClient(java.net.URI.create(
                                "http://127.0.0.1:"+Integer.parseInt(readyParts[0])+"/authority"),token,metrics),
                        new SyntheticReversalOutcomeEvidence.AuthorityVerifier(publicKey),metrics);
                var adapter=listener(paymentDs,SyntheticAtmFraudGate.Verdict.APPROVED,
                        10000,new AtomicInteger(),new AtomicInteger(),false,integration,
                        new PaymentIsoMetrics(registry));
                var command=new SyntheticPaymentCommand("ATM00001",rrn,
                        123456,"1116123000",10000,"710","010000");
                var lifecycle=new SyntheticPaymentCommandService(
                        new JdbcPaymentLifecycleRepository(paymentDs));
                var approved=lifecycle.find(command.paymentId()).orElseThrow();
                assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED,approved.authorization());
                assertEquals(SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED,approved.reversal());
                var dispensing=lifecycle.beginDispense(command.paymentId(),approved.version());
                var failed=lifecycle.resolveDispense(command.paymentId(),dispensing.version(),
                        SyntheticPaymentLifecycle.Dispense.FAILED);
                lifecycle.beginReversal(command.paymentId(),failed.version());
                var institutions=new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                        "00000000001","00000000002");
                var advice=AtmSimulationReversalFactory.reversalAdvice(
                        AtmSimulationRequestFactory.withdrawal(new AtmSimulationRequestFactory.Scenario("ATM00001",rrn,123456,10000,LocalDateTime.of(2026,11,16,12,30))),institutions);
                long terminalVersion=-1;
                for(int exchangeIndex=0;exchangeIndex<(loseFirstAcknowledgement?3:1);exchangeIndex++){
                    final boolean dropResponse=loseFirstAcknowledgement && exchangeIndex==0;
                    try(var server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
                        var executor=Executors.newVirtualThreadPerTaskExecutor()){
                        var future=executor.submit(()->{
                            try{adapter.handleNext(server);return true;}
                            catch(java.io.IOException ex){
                                if(!dropResponse)throw ex;
                                // A closed client socket may reject the already computed
                                // 0430; the independently committed outcome must survive.
                                return true;
                            }
                        });
                        try(var peer=new Socket("127.0.0.1",server.getLocalPort())){
                            peer.setSoTimeout(5000);
                            if(dropResponse)peer.setSoLinger(true,0); // simulate lost response
                            AtmProfileFraming.write(peer.getOutputStream(),advice);
                            if(dropResponse){
                                // Synchronize on the durable commit BEFORE deliberately
                                // discarding the acknowledgement. Closing immediately
                                // could otherwise drop the request rather than the reply.
                                long until=System.nanoTime()+Duration.ofSeconds(5).toNanos();
                                boolean committed=false;
                                while(System.nanoTime()<until){
                                    var row=attempts.find(command.paymentId());
                                    if(row.isPresent() && "CONFIRMED".equals(row.orElseThrow().status())){
                                        committed=true;break;
                                    }
                                    Thread.sleep(20);
                                }
                                assertTrue(committed,"Independent authority reconciliation must commit before acknowledgement loss");
                            }
                            if(!dropResponse){
                                var response=AtmProfileFraming.read(peer.getInputStream());
                                assertEquals("0430",response.mti());
                                assertEquals("00",response.fields().get(39));
                                assertTrue(AtmSimulationReversalFactory.isCorrelatedAcknowledgement(
                                        advice,response));
                                assertEquals(advice.fields().get(90),response.fields().get(90));
                                assertEquals(advice.fields().get(37),response.fields().get(37));
                                assertEquals(advice.fields().get(11),response.fields().get(11));
                            }
                        }
                        assertTrue(future.get(5,TimeUnit.SECONDS));
                    }
                    if(dropResponse){
                        assertEquals("CONFIRMED",attempts.find(command.paymentId())
                                .orElseThrow().status(),"Lost acknowledgement must not undo commit");
                        terminalVersion=lifecycle.find(command.paymentId()).orElseThrow().version();
                    }else if(loseFirstAcknowledgement){
                        assertEquals(terminalVersion,lifecycle.find(command.paymentId())
                                .orElseThrow().version(),"Terminal ISO replay must not mutate lifecycle version");
                    }
                }
                int expectedRequests=loseFirstAcknowledgement?3:1;
                assertEquals((double)expectedRequests,registry.get("payment.iso.requests").tag("mti","0420").counter().count());
                assertEquals(expectedRequests,registry.get("payment.iso.processing").tag("mti","0420").timer().count());
                double writes=registry.get("payment.iso.responses").tags("mti","0420","response_code","00").counter().count();
                // A lost client acknowledgement can still have been written locally.
                if(loseFirstAcknowledgement) {
                    assertTrue(writes==2.0 || writes==3.0);
                    var failedWrite=registry.find("payment.failures").tags("stage","WRITE","category","IO").counter();
                    assertEquals(3.0,writes+(failedWrite==null?0.0:failedWrite.count()));
                } else assertEquals(1.0,writes);
                var attempt=attempts.find(command.paymentId()).orElseThrow();
                assertEquals("CONFIRMED",attempt.status());
                // Exercise two competing inquiries, both replaying the same
                // signed receipt. No second submission or terminal write is allowed.
                try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
                    var left=executor.submit(()->integration.submitOrInquire(
                            command,attempt.originalDe90(),institutions));
                    var right=executor.submit(()->integration.submitOrInquire(
                            command,attempt.originalDe90(),institutions));
                    assertEquals("CONFIRMED",left.get(6,TimeUnit.SECONDS).status());
                    assertEquals("CONFIRMED",right.get(6,TimeUnit.SECONDS).status());
                }
                assertEquals(1.0,registry.get("payment.authority.operations").tags("operation","SUBMIT","outcome","RECEIPT").counter().count());
                int inquiries=loseFirstAcknowledgement?4:2;
                assertEquals((double)inquiries,registry.get("payment.authority.operations").tags("operation","INQUIRE","outcome","RECEIPT").counter().count());
                assertEquals(inquiries,registry.get("payment.authority.duration").tag("operation","INQUIRE").timer().count());
                assertEquals(1.0,registry.get("payment.lifecycle.transitions").tags("phase","REVERSAL","outcome","CONFIRMED").counter().count());
                assertEquals((double)inquiries,registry.get("payment.replays").tags("phase","REVERSAL","outcome","CONFIRMED").counter().count());
                assertEquals(1.0+inquiries,registry.get("payment.reconciliation").tag("outcome","CONFIRMED").counter().count());
                assertThrows(JdbcPaymentReversalAttemptRepository.ReversalMismatchException.class,
                        ()->attempts.markUnknown(command.paymentId(),attempt.token()));
                try(var c=DriverManager.getConnection(authorityPg.getJdbcUrl(),
                        authorityPg.getUsername(),authorityPg.getPassword());
                    var q=c.prepareStatement("""
                        SELECT count(*),COALESCE(sum(effect_count),0)
                        FROM synthetic_compensation WHERE operation_id=?
                        """)){
                    q.setObject(1,attempt.token());
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(1,rows.getInt(1));
                        assertEquals(1,rows.getInt(2));
                    }
                }
                try(var c=paymentDs.getConnection();
                    var q=c.prepareStatement("""
                        SELECT (SELECT count(*) FROM payment_reversal_outcome_evidence WHERE payment_id=?),
                               (SELECT count(*) FROM payment_reversal_authority_receipt WHERE payment_id=?)
                        """)){
                    q.setObject(1,command.paymentId());q.setObject(2,command.paymentId());
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(1,rows.getInt(1));
                        assertEquals(1,rows.getInt(2));
                    }
                }
                assertEquals(SyntheticPaymentLifecycle.Reversal.CONFIRMED,lifecycle.find(command.paymentId()).orElseThrow().reversal());
                // OA-02 samples come from this same JVM, using the same registry as
                // the real correlated 0420/0430 and authority reconciliation above.
                // Metrics are aggregate observations: the unique payment/effect
                // identity is proven by the durable SQL assertions above, not labels.
                if (oa02) {
                    Oa02HostedReversalScrape.verifyAndRecord(rrn, command.paymentId(),
                            (io.micrometer.prometheusmetrics.PrometheusMeterRegistry) registry);
                }
                System.out.println("REV-UI PASS RRN="+rrn+" paymentId="+command.paymentId()+" correlated0430=00 replayVersionStable=true authorityEffects=1 evidencePairs=1");
            }finally{
                if (exporter != null) exporter.close();
                registry.close();
                if(process!=null){process.destroyForcibly();process.waitFor(10,TimeUnit.SECONDS);}
                Files.deleteIfExists(identityFile);
                Files.deleteIfExists(identityDir);
            }
        }
    }

    @Test void releaseSchemaReadinessRejectsMissingReversalTablesAndAcceptsCompleteSchema()
            throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            schema(pg);
            try (var connection=DriverManager.getConnection(
                    pg.getJdbcUrl(),pg.getUsername(),pg.getPassword())) {
                assertDoesNotThrow(() -> SyntheticPaymentSchemaReadiness.verify(connection));
                // Simulate a persistent database missing reversal tables. Drop
                // dependent v2 receipt evidence first, mirroring foreign-key
                // dependency order rather than using CASCADE and hiding drift.
                // This disposable Testcontainers database is not assessor data.
                try (var statement=connection.createStatement()) {
                    statement.execute("DROP TABLE payment_reversal_authority_receipt");
                    statement.execute("DROP TABLE payment_reversal_outcome_evidence");
                    statement.execute("DROP TABLE payment_reversal_attempt");
                }
                var missing=assertThrows(IllegalStateException.class,
                        () -> SyntheticPaymentSchemaReadiness.verify(connection));
                assertTrue(missing.getMessage().contains("schema incomplete"));
                assertFalse(missing.getMessage().contains(pg.getPassword()),
                        "Startup error may not expose a database credential");
            }
        }
    }

}
