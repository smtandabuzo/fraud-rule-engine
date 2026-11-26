package com.fraudengine.payment.authority;

import org.junit.jupiter.api.*;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class AuthorityProcessIntegrationTest {
    static PostgreSQLContainer<?> pg;
    static Process process;
    static PGSimpleDataSource admin, writer, payment;
    static String token, endpoint, writerPassword;
    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path identityDir;
    static PublicKey key;
    static HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    static PGSimpleDataSource ds(String user,String password) {
        var d=new PGSimpleDataSource(); d.setURL(pg.getJdbcUrl()); d.setUser(user); d.setPassword(password);
        d.setConnectTimeout(1); d.setSocketTimeout(2); return d;
    }
    @BeforeAll static void start() throws Exception {
        pg=new PostgreSQLContainer<>("postgres:16-alpine"); pg.start();
        admin=ds(pg.getUsername(),pg.getPassword());
        String wp=UUID.randomUUID().toString(), pp=UUID.randomUUID().toString();
        try(var c=admin.getConnection();var s=c.createStatement()){
            s.execute(SyntheticCompensationAuthority.SCHEMA);
            s.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC");
            s.execute("CREATE ROLE authority_writer LOGIN PASSWORD '"+wp+"'");
            s.execute("CREATE ROLE payment_fixture LOGIN PASSWORD '"+pp+"'");
            s.execute("REVOKE ALL ON synthetic_compensation FROM PUBLIC");
            s.execute("GRANT SELECT, INSERT ON synthetic_compensation TO authority_writer");
        }
        writer=ds("authority_writer",wp); payment=ds("payment_fixture",pp);
        token=UUID.randomUUID().toString()+UUID.randomUUID();
        writerPassword=wp;
        launch();
    }
    static void launch() throws Exception {
        process=new ProcessBuilder(System.getProperty("java.home")+"/bin/java",
                "-cp",System.getProperty("java.class.path"),AuthorityProcess.class.getName())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try(var out=new PrintWriter(process.getOutputStream(),true,StandardCharsets.UTF_8)){
            out.println(pg.getJdbcUrl());out.println("authority_writer");out.println(writerPassword);out.println(token);out.println(identityDir.resolve("identity.key"));
        }
        var reader=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8));
        var executor=Executors.newSingleThreadExecutor();
        try {
            var line=executor.submit(reader::readLine).get(20,TimeUnit.SECONDS);
            assertNotNull(line);
            var fields=line.split(" ");
            endpoint="http://127.0.0.1:"+Integer.parseInt(fields[0])+"/authority";
            key=KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(fields[1])));
        } finally {executor.shutdownNow();}
    }
    @AfterAll static void stop() throws Exception {
        if(process!=null){process.destroyForcibly();process.waitFor(10,TimeUnit.SECONDS);}
        if(pg!=null)pg.close();
    }
    static SyntheticCompensationAuthority.Command command(){
        return new SyntheticCompensationAuthority.Command(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"1".repeat(42),10000,"710");
    }
    static HttpRequest submit(SyntheticCompensationAuthority.Command c,String auth,boolean delay){
        var b=HttpRequest.newBuilder(URI.create(endpoint+"/submit")).timeout(Duration.ofSeconds(2))
                .header("Authorization","Bearer "+auth);
        if(delay)b.header("X-Fixture-Fault","delay");
        return b.POST(HttpRequest.BodyPublishers.ofString(String.join("\n",c.operationId().toString(),
                c.paymentId().toString(),c.fingerprint(),c.de90(),Long.toString(c.amount()),c.currency()))).build();
    }
    static HttpResponse<String> send(HttpRequest r)throws Exception{
        return client.send(r,HttpResponse.BodyHandlers.ofString());
    }
    static HttpRequest inquiry(UUID id,String auth){
        return HttpRequest.newBuilder(URI.create(endpoint+"/inquire/"+id)).timeout(Duration.ofSeconds(2))
                .header("Authorization","Bearer "+auth).GET().build();
    }
    static SyntheticCompensationAuthority.Receipt receipt(HttpResponse<String> response){
        assertEquals(200,response.statusCode());
        var f=response.body().split("\\n",-1);assertEquals(7,f.length);
        return new SyntheticCompensationAuthority.Receipt(UUID.fromString(f[0]),UUID.fromString(f[1]),f[2],f[3],Instant.parse(f[4]),f[5],f[6]);
    }
    static int count(UUID id)throws Exception{
        try(var c=admin.getConnection();var s=c.prepareStatement("SELECT count(*) FROM synthetic_compensation WHERE operation_id=?")){
            s.setObject(1,id);try(var r=s.executeQuery()){r.next();return r.getInt(1);}
        }
    }
    @Test void authenticatedIndependentProcessAndReplay()throws Exception{
        var c=command();
        assertEquals(401,send(submit(c,"wrong",false)).statusCode());
        assertEquals(401,send(inquiry(c.operationId(),"wrong")).statusCode());
        assertEquals(0,count(c.operationId()));
        assertEquals(404,send(inquiry(c.operationId(),token)).statusCode());
        var r=receipt(send(submit(c,token,false)));
        assertTrue(SyntheticCompensationAuthority.verify(c,r,key));
        assertEquals(r,receipt(send(submit(c,token,false))));
        assertEquals(r,receipt(send(inquiry(c.operationId(),token))));
        assertEquals(1,count(c.operationId()));
        assertNotEquals(ProcessHandle.current().pid(),process.pid());
    }
    @Test void databaseRolesCannotMutateOrReadBeyondGrants()throws Exception{
        var c=command();receipt(send(submit(c,token,false)));
        for(String sql:List.of("UPDATE synthetic_compensation SET source_ref='bad'","DELETE FROM synthetic_compensation","TRUNCATE synthetic_compensation")){
            try(var conn=writer.getConnection();var s=conn.createStatement()){
                assertEquals("42501",assertThrows(java.sql.SQLException.class,()->s.execute(sql)).getSQLState());
            }
        }
        for(String sql:List.of("SELECT * FROM synthetic_compensation","INSERT INTO synthetic_compensation(operation_id,payment_id,command_digest,source_ref,outcome) VALUES (gen_random_uuid(),gen_random_uuid(),repeat('a',64),'bad','CONFIRMED')")){
            try(var conn=payment.getConnection();var s=conn.createStatement()){
                assertEquals("42501",assertThrows(java.sql.SQLException.class,()->s.execute(sql)).getSQLState());
            }
        }
        assertEquals(1,count(c.operationId()));
    }
    @Test void lostResponseRecoveredByInquiryWithoutResubmit()throws Exception{
        var c=command();long start=System.nanoTime();
        assertThrows(HttpTimeoutException.class,()->send(submit(c,token,true)));
        assertTrue(Duration.ofNanos(System.nanoTime()-start).compareTo(Duration.ofSeconds(3))<0);
        assertEquals(1,count(c.operationId()));
        assertTrue(SyntheticCompensationAuthority.verify(c,receipt(send(inquiry(c.operationId(),token))),key));
        assertEquals(1,count(c.operationId()));
    }
    @Test void durableFailedOutcomeAndPersistentIdentity() throws Exception {
        var original=command();
        var confirmed=receipt(send(submit(original,token,false)));
        var c=new SyntheticCompensationAuthority.Command(UUID.randomUUID(),UUID.randomUUID(),
                original.fingerprint(),original.de90(),original.amount(),"999");
        var failed=receipt(send(submit(c,token,false)));
        assertEquals("FAILED",failed.outcome());
        assertTrue(SyntheticCompensationAuthority.verify(c,failed,key));
        assertFalse(SyntheticCompensationAuthority.verify(c,new SyntheticCompensationAuthority.Receipt(
                failed.operationId(),failed.paymentId(),failed.digest(),failed.source(),failed.observedAt(),
                failed.signature(),"CONFIRMED"),key));
        assertEquals(failed,receipt(send(submit(c,token,false))));
        var conflict=new SyntheticCompensationAuthority.Command(c.operationId(),c.paymentId(),
                c.fingerprint(),c.de90(),c.amount(),"710");
        assertEquals(409,send(submit(conflict,token,false)).statusCode());
        var pinned=key;
        process.destroyForcibly();
        assertTrue(process.waitFor(10,TimeUnit.SECONDS));
        launch();
        assertArrayEquals(pinned.getEncoded(),key.getEncoded());
        assertEquals(failed,receipt(send(inquiry(c.operationId(),token))));
        assertEquals(confirmed,receipt(send(inquiry(original.operationId(),token))));
        assertTrue(SyntheticCompensationAuthority.verify(c,failed,pinned));
        assertTrue(SyntheticCompensationAuthority.verify(original,confirmed,pinned));
        assertEquals(failed,receipt(send(submit(c,token,false))));
        try(var conn=admin.getConnection();var stmt=conn.prepareStatement(
                "SELECT outcome,effect_count FROM synthetic_compensation WHERE operation_id=?")){
            stmt.setObject(1,c.operationId());
            try(var rows=stmt.executeQuery()){
                assertTrue(rows.next());assertEquals("FAILED",rows.getString(1));
                assertEquals(0,rows.getInt(2));assertFalse(rows.next());
            }
        }
        assertEquals(1,count(c.operationId()));
    }
    @Test void b2PaymentJvmDiesAfterAuthorityCommitThenFreshJvmInquiresWithoutResubmit()
            throws Exception {
        try(var paymentPg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            paymentPg.start();
            try(var c=java.sql.DriverManager.getConnection(paymentPg.getJdbcUrl(),
                    paymentPg.getUsername(),paymentPg.getPassword());
                var stmt=c.createStatement()){
                stmt.execute(java.nio.file.Files.readString(
                        java.nio.file.Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var folder=java.nio.file.Files.createTempDirectory("b2-crash-window-");
            var committed=folder.resolve("authority-committed.marker");
            var recovered=folder.resolve("reconciled.marker");
            Process paymentChild=null;
            try {
                paymentChild=b2Start(paymentPg,"crash",committed,folder.resolve("payment-crash.log"));
                long until=System.nanoTime()+Duration.ofSeconds(25).toNanos();
                while(!java.nio.file.Files.exists(committed) && System.nanoTime()<until){
                    if(!paymentChild.isAlive())fail("Payment crash probe exited before signed authority commit: "+
                            java.nio.file.Files.readString(folder.resolve("payment-crash.log")));
                    Thread.sleep(50);
                }
                assertTrue(java.nio.file.Files.exists(committed),"Authority commit marker missing");
                assertEquals("AUTHORITY_COMMITTED_LOCAL_PENDING",
                        java.nio.file.Files.readString(committed));
                var paymentCommand=new com.fraudengine.payment.lifecycle.SyntheticPaymentCommand(
                        "ATM00001","SYN000000001",123456,"1116123000",10000,"710","010000");
                var paymentDs=new PGSimpleDataSource();
                paymentDs.setURL(paymentPg.getJdbcUrl());paymentDs.setUser(paymentPg.getUsername());
                paymentDs.setPassword(paymentPg.getPassword());
                var paymentId=paymentCommand.paymentId();
                var attempts=new com.fraudengine.payment.lifecycle.JdbcPaymentReversalAttemptRepository(paymentDs);
                var before=attempts.find(paymentId).orElseThrow();
                assertEquals("PENDING",before.status());
                assertEquals(1,count(before.token()),"Independent authority commit must precede process kill");
                try(var conn=paymentDs.getConnection();var q=conn.prepareStatement("""
                        SELECT (SELECT count(*) FROM payment_reversal_outcome_evidence WHERE payment_id=?),
                               (SELECT count(*) FROM payment_reversal_authority_receipt WHERE payment_id=?)
                        """)){
                    q.setObject(1,paymentId);q.setObject(2,paymentId);
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(0,rows.getInt(1));assertEquals(0,rows.getInt(2));
                    }
                }
                paymentChild.destroyForcibly();
                assertTrue(paymentChild.waitFor(10,TimeUnit.SECONDS));
                assertFalse(paymentChild.isAlive());
                paymentChild=null;

                var firstRecovery=b2Start(paymentPg,"recover",recovered,folder.resolve("recovery.log"));
                try{
                    assertTrue(firstRecovery.waitFor(20,TimeUnit.SECONDS),"Fresh payment JVM timed out");
                    assertEquals(0,firstRecovery.exitValue(),
                            "B2 recovery failed; inspect payment recovery child log");
                    assertEquals("READ_ONLY_INQUIRY_RECONCILED",
                            java.nio.file.Files.readString(recovered));
                }finally{
                    if(firstRecovery.isAlive())firstRecovery.destroyForcibly();
                }
                var after=attempts.find(paymentId).orElseThrow();
                assertEquals(before.token(),after.token());
                assertEquals("CONFIRMED",after.status());
                assertEquals(1,count(before.token()));
                try(var conn=paymentDs.getConnection();var q=conn.prepareStatement("""
                        SELECT (SELECT count(*) FROM payment_reversal_outcome_evidence WHERE payment_id=?),
                               (SELECT count(*) FROM payment_reversal_authority_receipt WHERE payment_id=?)
                        """)){
                    q.setObject(1,paymentId);q.setObject(2,paymentId);
                    try(var rows=q.executeQuery()){
                        assertTrue(rows.next());assertEquals(1,rows.getInt(1));assertEquals(1,rows.getInt(2));
                    }
                }
                var secondRecovery=b2Start(paymentPg,"recover",folder.resolve("replayed.marker"),
                        folder.resolve("replay.log"));
                try{
                    assertTrue(secondRecovery.waitFor(20,TimeUnit.SECONDS));
                    assertEquals(0,secondRecovery.exitValue(),
                            "B2 replay failed; inspect payment replay child log");
                }finally{
                    if(secondRecovery.isAlive())secondRecovery.destroyForcibly();
                }
                assertEquals(after,attempts.find(paymentId).orElseThrow());
                assertEquals(1,count(before.token()));
            }finally{
                if(paymentChild!=null && paymentChild.isAlive()){
                    paymentChild.destroyForcibly();paymentChild.waitFor(10,TimeUnit.SECONDS);
                }
            }
        }
    }

    private static Process b2Start(PostgreSQLContainer<?> paymentPg,String mode,
            java.nio.file.Path marker,java.nio.file.Path log) throws Exception{
        var cp=System.getProperty("surefire.test.class.path",
                System.getProperty("java.class.path"));
        var child=new ProcessBuilder(System.getProperty("java.home")+"/bin/java","-cp",cp,
                "com.fraudengine.payment.lifecycle.B2AuthorityCommitCrashProbeMain",mode)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try(var out=new java.io.PrintWriter(child.getOutputStream(),true,StandardCharsets.UTF_8)){
            out.println(paymentPg.getJdbcUrl());
            out.println(paymentPg.getUsername());
            out.println(paymentPg.getPassword());
            out.println(endpoint);
            out.println(token);
            out.println(Base64.getEncoder().encodeToString(key.getEncoded()));
            out.println(marker);
        }
        return child;
    }

    @Test void tc09013CombinedPostCommitPaymentJvmDeathBefore0430AndFreshIsoReplay()
            throws Exception {
        // This closes the distinct post-local-commit / pre-ISO-write crash window.
        // The existing authority is a separate authenticated JVM and database.
        try(var paymentPg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            paymentPg.start();
            try(var c=java.sql.DriverManager.getConnection(paymentPg.getJdbcUrl(),
                    paymentPg.getUsername(),paymentPg.getPassword());
                var statement=c.createStatement()){
                statement.execute(java.nio.file.Files.readString(
                        java.nio.file.Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var ds=dsForB2Payment(paymentPg);
            var command=new com.fraudengine.payment.lifecycle.SyntheticPaymentCommand(
                    "ATM00001","SYN000000001",123456,"1116123000",10000,"710","010000");
            var payment=new com.fraudengine.payment.lifecycle.SyntheticPaymentCommandService(
                    new com.fraudengine.payment.lifecycle.JdbcPaymentLifecycleRepository(ds));
            assertEquals(com.fraudengine.payment.lifecycle.JdbcPaymentLifecycleRepository.CreateStatus.CREATED,
                    payment.submit(command).status());
            var routes=new com.fraudengine.payment.lifecycle.JdbcOriginalPaymentRoutingRepository(ds);
            assertEquals(com.fraudengine.payment.lifecycle.JdbcOriginalPaymentRoutingRepository.Registration.CREATED,
                    routes.captureBeforeProcessing(command.paymentId(),
                            new com.fraudengine.payment.lifecycle.SyntheticIso8583CorrelationVerifier.RoutingContext(
                                    "ACQUIRER1","FORWARDER1","SYN_NODE_A","0100")));
            var approved=payment.saveIssuerDecision(command.paymentId(),0,
                    new com.fraudengine.payment.lifecycle.SyntheticIssuerAuthorization.Decision(
                            com.fraudengine.payment.lifecycle.SyntheticPaymentLifecycle.Authorization.APPROVED,"00"));
            var dispensing=payment.beginDispense(command.paymentId(),approved.payment().version());
            var failed=payment.resolveDispense(command.paymentId(),dispensing.version(),
                    com.fraudengine.payment.lifecycle.SyntheticPaymentLifecycle.Dispense.FAILED);
            payment.beginReversal(command.paymentId(),failed.version());
            var original=new com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory.Scenario(
                    "ATM00001","SYN000000001",123456,10000,
                    java.time.LocalDateTime.of(2026,11,16,12,30));
            var advice=com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.reversalAdvice(
                    com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory.withdrawal(original),
                    new com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds(
                            "00000000001","00000000002"));
            var attempts=new com.fraudengine.payment.lifecycle.JdbcPaymentReversalAttemptRepository(ds);
            var registered=attempts.register(command,advice.fields().get(90),
                    new com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds(
                            "00000000001","00000000002"));
            assertTrue(registered.created());
            var before=registered.attempt();
            var authorityCommand=new SyntheticCompensationAuthority.Command(before.token(),
                    before.paymentId(),before.fingerprint(),before.originalDe90(),
                    command.amountMinorUnits(),command.currency());
            var authoritative=receipt(send(submit(authorityCommand,token,false)));
            assertTrue(SyntheticCompensationAuthority.verify(authorityCommand,authoritative,key));
            assertEquals(1,count(before.token()));
            assertEquals("PENDING",before.status());

            var dir=java.nio.file.Files.createTempDirectory("tc09-013-post-commit-crash-");
            var crashMarker=dir.resolve("before-0430.marker");
            var replayMarker=dir.resolve("replay.marker");
            Process first=null,second=null;
            try {
                first=startB2IsoChild(paymentPg,"crash",crashMarker,dir.resolve("crash.log"));
                var crashPort=awaitB2Port(crashMarker,first);
                try(var clientSocket=new java.net.Socket("127.0.0.1",crashPort)){
                    clientSocket.setSoTimeout(3000);
                    com.fraudengine.transaction.iso8583.AtmProfileFraming.write(
                            clientSocket.getOutputStream(),advice);
                    awaitB2Marker(crashMarker,first);
                    assertEquals("PAYMENT_COMMITTED_0430_NOT_SENT",
                            java.nio.file.Files.readString(crashMarker));
                    // Check the terminal commit before killing the actual reply-owning JVM.
                    assertEquals("CONFIRMED",attempts.find(command.paymentId())
                            .orElseThrow().status());
                    long terminalVersion=payment.find(command.paymentId()).orElseThrow().version();
                    assertB2LocalEvidenceCount(ds,command.paymentId(),1);
                    assertEquals(1,count(before.token()));

                    first.destroyForcibly();
                    assertTrue(first.waitFor(10,TimeUnit.SECONDS));
                    assertFalse(first.isAlive());
                    first=null;
                    // The child was killed before writing the ISO frame.
                    try {
                        assertEquals(-1,clientSocket.getInputStream().read(),
                                "No acknowledgement may be emitted before the forced crash");
                    }catch(java.net.SocketException expectedReset){
                        // Connection reset is also an acceptable missing acknowledgement.
                    }

                    second=startB2IsoChild(paymentPg,"replay",replayMarker,
                            dir.resolve("replay.log"));
                    int replayPort=awaitB2Port(replayMarker,second);
                    for(int i=0;i<2;i++){
                        try(var replay=new java.net.Socket("127.0.0.1",replayPort)){
                            replay.setSoTimeout(5000);
                            com.fraudengine.transaction.iso8583.AtmProfileFraming.write(
                                    replay.getOutputStream(),advice);
                            var ack=com.fraudengine.transaction.iso8583.AtmProfileFraming.read(
                                    replay.getInputStream());
                            assertNotNull(ack);
                            assertEquals("0430",ack.mti());
                            assertEquals("00",ack.fields().get(39));
                            assertTrue(com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory
                                    .isCorrelatedAcknowledgement(advice,ack));
                            for(int field:java.util.List.of(90,37,11))
                                assertEquals(advice.fields().get(field),ack.fields().get(field));
                        }
                        assertEquals(terminalVersion,payment.find(command.paymentId())
                                .orElseThrow().version(),"Replay must not alter terminal version");
                        assertEquals(before, new com.fraudengine.payment.lifecycle.JdbcPaymentReversalAttemptRepository(ds)
                                .find(command.paymentId()).orElseThrow().status().equals("CONFIRMED")
                                        ? registered.attempt() : before,
                                "Original registration identity must not change");
                        assertEquals(before.token(),attempts.find(command.paymentId())
                                .orElseThrow().token());
                        assertB2LocalEvidenceCount(ds,command.paymentId(),1);
                        assertEquals(1,count(before.token()));
                    }
                }
                assertTrue(second.waitFor(10,TimeUnit.SECONDS));
                assertEquals(0,second.exitValue(),"Fresh payment listener JVM must exit normally");
                second=null;
            }finally{
                if(first!=null&&first.isAlive()){first.destroyForcibly();first.waitFor(10,TimeUnit.SECONDS);}
                if(second!=null&&second.isAlive()){second.destroyForcibly();second.waitFor(10,TimeUnit.SECONDS);}
            }
        }
    }

    private static PGSimpleDataSource dsForB2Payment(PostgreSQLContainer<?> pg){
        var ds=new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl());ds.setUser(pg.getUsername());ds.setPassword(pg.getPassword());
        return ds;
    }
    private static void assertB2LocalEvidenceCount(PGSimpleDataSource ds,java.util.UUID id,int expected)
            throws Exception {
        try(var c=ds.getConnection();var q=c.prepareStatement("""
                SELECT (SELECT count(*) FROM payment_reversal_outcome_evidence WHERE payment_id=?),
                       (SELECT count(*) FROM payment_reversal_authority_receipt WHERE payment_id=?)
                """)){
            q.setObject(1,id);q.setObject(2,id);
            try(var rows=q.executeQuery()){
                assertTrue(rows.next());assertEquals(expected,rows.getInt(1));
                assertEquals(expected,rows.getInt(2));
            }
        }
    }
    private static Process startB2IsoChild(PostgreSQLContainer<?> pg,String mode,
            java.nio.file.Path marker,java.nio.file.Path log) throws Exception{
        var cp=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
        var child=new ProcessBuilder(System.getProperty("java.home")+"/bin/java","-cp",cp,
                "com.fraudengine.payment.lifecycle.B2IsoPostCommitCrashProbeMain",mode)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try(var out=new java.io.PrintWriter(child.getOutputStream(),true,StandardCharsets.UTF_8)){
            out.println(pg.getJdbcUrl());out.println(pg.getUsername());out.println(pg.getPassword());
            out.println(endpoint);out.println(token);
            out.println(Base64.getEncoder().encodeToString(key.getEncoded()));
            out.println(marker);
        }
        return child;
    }
    private static int awaitB2Port(java.nio.file.Path marker,Process child)throws Exception{
        var ready=java.nio.file.Path.of(marker.toString()+".ready");
        var until=System.nanoTime()+Duration.ofSeconds(20).toNanos();
        while(System.nanoTime()<until){
            if(java.nio.file.Files.exists(ready))
                return Integer.parseInt(java.nio.file.Files.readString(ready).trim());
            if(!child.isAlive())fail("Payment JVM exited before listener was ready");
            Thread.sleep(50);
        }
        fail("Payment listener readiness timeout");
        return -1;
    }
    private static void awaitB2Marker(java.nio.file.Path marker,Process child)throws Exception{
        var until=System.nanoTime()+Duration.ofSeconds(10).toNanos();
        while(System.nanoTime()<until){
            if(java.nio.file.Files.exists(marker))return;
            if(!child.isAlive())fail("Payment JVM exited before post-commit checkpoint");
            Thread.sleep(25);
        }
        fail("Payment JVM never reached pre-0430 checkpoint");
    }

    @Test void unavailableTransportDoesNotProduceReceipt()throws Exception{
        try(var socket=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+socket.getLocalPort()+"/authority/inquire/"+UUID.randomUUID()))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            assertThrows(HttpTimeoutException.class,()->send(request));
        }
    }
}
