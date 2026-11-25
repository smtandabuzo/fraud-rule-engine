package com.fraudengine.payment.authority;

import org.junit.jupiter.api.*;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SyntheticCompensationAuthorityIntegrationTest {
    static PostgreSQLContainer<?> pg;
    static KeyPair keys;
    PGSimpleDataSource ds;
    SyntheticCompensationAuthority authority;
    @BeforeAll static void start() throws Exception {
        pg = new PostgreSQLContainer<>("postgres:16-alpine");
        pg.start();
        keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }
    @AfterAll static void stop() { if (pg != null) pg.close(); }
    @BeforeEach void setup() throws Exception {
        ds = new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl()); ds.setUser(pg.getUsername()); ds.setPassword(pg.getPassword());
        ds.setConnectTimeout(1); ds.setSocketTimeout(2);
        try (var c=ds.getConnection(); var s=c.createStatement()) {
            s.execute("DROP TABLE IF EXISTS synthetic_compensation");
            s.execute(SyntheticCompensationAuthority.SCHEMA);
        }
        authority = new SyntheticCompensationAuthority(ds, keys.getPrivate());
    }
    static SyntheticCompensationAuthority.Command command() {
        return new SyntheticCompensationAuthority.Command(UUID.randomUUID(), UUID.randomUUID(),
                "a".repeat(64), "1".repeat(42), 10000, "710");
    }
    int count() throws Exception {
        try(var c=ds.getConnection(); var s=c.createStatement();
            var r=s.executeQuery("SELECT count(*) FROM synthetic_compensation")) {
            r.next(); return r.getInt(1);
        }
    }
    @Test void rev01CommittedOutcomeAndIndependentPublicVerification() throws Exception {
        var cmd=command(); var receipt=authority.submit(cmd);
        assertEquals(1,count());
        assertTrue(SyntheticCompensationAuthority.verify(cmd,receipt,keys.getPublic()));
        var reopened=new SyntheticCompensationAuthority(ds,keys.getPrivate());
        assertEquals(receipt,reopened.inquire(cmd.operationId()).orElseThrow());
    }
    @Test void rev02ConcurrentAndSequentialReplay() throws Exception {
        var cmd=command(); var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->{start.await();return authority.submit(cmd);});
            var b=pool.submit(()->{start.await();return authority.submit(cmd);});
            start.countDown();
            var first=a.get(10,TimeUnit.SECONDS);
            assertEquals(first,b.get(10,TimeUnit.SECONDS));
            assertEquals(first,authority.submit(cmd));
            assertEquals(1,count());
        } finally {pool.shutdownNow();}
    }
    @Test void rev03ConflictsPreserveOriginal() throws Exception {
        var cmd=command(); var original=authority.submit(cmd);
        var changed=new SyntheticCompensationAuthority.Command(cmd.operationId(),cmd.paymentId(),
                cmd.fingerprint(),cmd.de90(),cmd.amount()+1,cmd.currency());
        var second=new SyntheticCompensationAuthority.Command(UUID.randomUUID(),cmd.paymentId(),
                cmd.fingerprint(),cmd.de90(),cmd.amount(),cmd.currency());
        assertThrows(SyntheticCompensationAuthority.Conflict.class,()->authority.submit(changed));
        assertThrows(SyntheticCompensationAuthority.Conflict.class,()->authority.submit(second));
        assertEquals(original,authority.inquire(cmd.operationId()).orElseThrow());
        assertEquals(1,count());
    }
    @Test void rev04MissingTamperedAndUnavailableAreNotConfirmation() throws Exception {
        var cmd=command();
        assertTrue(authority.inquire(cmd.operationId()).isEmpty());
        assertEquals(0,count());
        var receipt=authority.submit(cmd);
        var altered=new SyntheticCompensationAuthority.Receipt(receipt.operationId(),receipt.paymentId(),
                receipt.digest(),"ALTERED",receipt.observedAt(),receipt.signature());
        assertFalse(SyntheticCompensationAuthority.verify(cmd,altered,keys.getPublic()));
        assertFalse(SyntheticCompensationAuthority.verify(command(),receipt,keys.getPublic()));
        assertFalse(SyntheticCompensationAuthority.verify(cmd,receipt,
                KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic()));
        var bad=new PGSimpleDataSource(); bad.setURL(pg.getJdbcUrl()); bad.setUser(pg.getUsername());
        bad.setPassword("deliberately-invalid"); bad.setConnectTimeout(1); bad.setSocketTimeout(2);
        var unavailable=new SyntheticCompensationAuthority(bad,keys.getPrivate());
        assertThrows(SyntheticCompensationAuthority.Unavailable.class,()->unavailable.inquire(cmd.operationId()));
        assertThrows(SyntheticCompensationAuthority.Unavailable.class,()->unavailable.submit(command()));
        assertEquals(1,count());
    }
}
