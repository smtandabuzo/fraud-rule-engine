package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class SyntheticAuthorityClientTest {
    @Test void rejectsOversizedMissingUnauthorizedAndDelayedReceipts() throws Exception {
        var command=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,"1116123000",10000,"710","010000");
        var attempt=new JdbcPaymentReversalAttemptRepository.Attempt(command.paymentId(),UUID.randomUUID(),
                command.requestFingerprint(),"020012345611161230000000000000100000000002","UNKNOWN");
        var registry=new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        try {
        var mode=new AtomicInteger();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),4);
        server.createContext("/authority",exchange->{
            try{
                assertEquals("GET",exchange.getRequestMethod());
                assertEquals("Bearer fixture-token",exchange.getRequestHeaders().getFirst("Authorization"));
                switch(mode.get()){
                    case 0 -> {exchange.sendResponseHeaders(200,0);exchange.getResponseBody().write(new byte[4096]);}
                    case 1 -> exchange.sendResponseHeaders(404,-1);
                    case 2 -> exchange.sendResponseHeaders(401,-1);
                    case 3 -> {exchange.sendResponseHeaders(200,0);exchange.getResponseBody().flush();
                        try{Thread.sleep(3000);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
                    case 4 -> {byte[] body="malformed".getBytes(java.nio.charset.StandardCharsets.US_ASCII);exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);}
                    default -> exchange.sendResponseHeaders(503,-1);
                }
            }finally{exchange.close();}
        });
        server.start();
        var client=new SyntheticAuthorityClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/authority"),"fixture-token",new PaymentIsoMetrics(registry));
        try{
            for(int i=0;i<5;i++){
                mode.set(i);
                assertTrue(client.observe(attempt,command,false).isEmpty());
            }
        }finally{server.stop(0);}
        assertTrue(client.observe(attempt,command,false).isEmpty());
        for(var outcome:java.util.Map.of("TRANSPORT",2,"HTTP_REJECTED",2,"TIMEOUT",1,"MALFORMED",1).entrySet())
            assertEquals(outcome.getValue().doubleValue(),registry.get("payment.authority.operations").tags("operation","INQUIRE","outcome",outcome.getKey()).counter().count());
        assertEquals(6,registry.get("payment.authority.duration").tag("operation","INQUIRE").timer().count());
        } finally {registry.close();}
    }
}
