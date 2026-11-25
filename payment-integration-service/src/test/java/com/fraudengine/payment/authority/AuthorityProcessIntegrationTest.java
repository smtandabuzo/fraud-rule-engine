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
    @Test void unavailableTransportDoesNotProduceReceipt()throws Exception{
        try(var socket=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+socket.getLocalPort()+"/authority/inquire/"+UUID.randomUUID()))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            assertThrows(HttpTimeoutException.class,()->send(request));
        }
    }
}
