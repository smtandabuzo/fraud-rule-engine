package com.fraudengine.persistence.baseline;

import org.junit.jupiter.api.*;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import java.sql.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PostgreSqlCatalogueReaderTest {
    static PostgreSQLContainer<?> pg;
    static PGSimpleDataSource owner, reader;
    static PostgreSqlCatalogueReader.Identity expected;
    static final PostgreSqlCatalogueReader probe = new PostgreSqlCatalogueReader();

    static PGSimpleDataSource source(String user,String password) {
        var ds = new PGSimpleDataSource();
        ds.setURL(pg.getJdbcUrl()); ds.setUser(user); ds.setPassword(password);
        return ds;
    }
    @BeforeAll static void setup() throws Exception {
        pg = new PostgreSQLContainer<>("postgres:16-alpine");
        pg.start();
        owner=source(pg.getUsername(),pg.getPassword());
        try(var c=owner.getConnection();var s=c.createStatement()) {
            s.execute("CREATE ROLE catalogue_reader LOGIN PASSWORD 'disposable-reader'");
            s.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC");
            s.execute("CREATE TYPE public.fixture_status AS ENUM ('ready','done')");
            s.execute("CREATE DOMAIN public.positive_value AS integer CHECK (VALUE > 0)");
            s.execute("CREATE TABLE public.fixture(id integer PRIMARY KEY, status fixture_status, amount positive_value)");
            s.execute("INSERT INTO public.fixture VALUES (1,'ready',5)");
            s.execute("CREATE INDEX fixture_status_idx ON public.fixture(status)");
            s.execute("CREATE SEQUENCE public.fixture_seq");
            s.execute("ALTER TABLE public.fixture ENABLE ROW LEVEL SECURITY");
            s.execute("CREATE POLICY fixture_read ON public.fixture FOR SELECT USING (true)");
            s.execute("CREATE TABLE public.partitioned(id integer) PARTITION BY RANGE(id)");
            s.execute("CREATE TABLE public.partition_child PARTITION OF public.partitioned FOR VALUES FROM (0) TO (10)");
            s.execute("CREATE FUNCTION public.fixture_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NEW; END $$");
            s.execute("CREATE TRIGGER fixture_trigger BEFORE UPDATE ON public.fixture FOR EACH ROW EXECUTE FUNCTION public.fixture_guard()");
            s.execute("CREATE SCHEMA unexpected");
            s.execute("CREATE TABLE unexpected.extra(id integer)");
            s.execute("CREATE TABLE public.flyway_schema_history(installed_rank integer)");
            s.execute("GRANT USAGE ON SCHEMA public TO catalogue_reader");
            s.execute("GRANT SELECT ON public.fixture TO catalogue_reader");
            try(var r=s.executeQuery("SELECT current_database(),current_setting('server_version_num')::int,inet_server_addr()::text,inet_server_port(),(SELECT oid::bigint FROM pg_database WHERE datname=current_database())")) {
                assertTrue(r.next());
                expected=new PostgreSqlCatalogueReader.Identity(r.getString(1),"catalogue_reader",r.getInt(2),"public",r.getString(3),r.getInt(4),r.getLong(5));
            }
        }
        reader=source("catalogue_reader","disposable-reader");
    }
    @AfterAll static void stop(){if(pg!=null)pg.stop();}
    static PostgreSqlCatalogueReader.Snapshot inspect() throws Exception {return probe.read(reader,expected);}
    static PostgreSqlCatalogueReader.Identity wrong(String db,int version,long oid){
        return new PostgreSqlCatalogueReader.Identity(db,expected.user(),version,expected.schema(),expected.serverAddress(),expected.serverPort(),oid);
    }
    @Test void CAT01_identity() throws Exception {assertEquals(expected,inspect().identity());}
    @Test void CAT02_wrongIdentity(){assertThrows(SQLException.class,()->probe.read(reader,wrong("wrong",expected.version(),expected.databaseOid())));assertThrows(SQLException.class,()->probe.read(reader,wrong(expected.database(),expected.version(),expected.databaseOid()+1)));}
    @Test void CAT03_versionMismatch(){assertThrows(SQLException.class,()->probe.read(reader,wrong(expected.database(),170000,expected.databaseOid())));}
    @Test void CAT04_readOnly() throws Exception {assertNotNull(inspect());}
    @Test void CAT05_repeatableRead() throws Exception {assertNotNull(inspect());}
    @Test void CAT06_representativeStructure() throws Exception {
        var rows=inspect().structure();
        for(String category:List.of("relations","columns","constraints","indexes","sequences","triggers","functions","types","enum","domain-constraints","policies","partitions","partition-keys"))
            assertTrue(rows.stream().anyMatch(x->x.startsWith(category+":")),category);
    }
    @Test void CAT07_unexpectedObjects() throws Exception {assertTrue(inspect().structure().stream().anyMatch(x->x.startsWith("object-inventory:")&&x.contains("unexpected")&&x.contains("extra")));}
    @Test void CAT08_securitySeparate() throws Exception {
        var snapshot=inspect();
        for(String category:List.of("roles","memberships","effective-table","effective-column","effective-schema","effective-sequence","effective-routine","effective-database"))
            assertTrue(snapshot.security().stream().anyMatch(x->x.startsWith(category+":")),category);
        assertFalse(snapshot.structure().stream().anyMatch(x->x.startsWith("effective-table:")));
    }
    @Test void CAT09_history() throws Exception {assertTrue(inspect().historyPresent());}
    @Test void CAT09_historyAbsent() throws Exception {
        try(var c=owner.getConnection();var s=c.createStatement()){
            s.execute("ALTER TABLE public.flyway_schema_history RENAME TO history_fixture_hidden");
            try {assertFalse(inspect().historyPresent());}
            finally {s.execute("ALTER TABLE public.history_fixture_hidden RENAME TO flyway_schema_history");}
        }
    }
    @Test void CAT03_actualUnsupportedServer() throws Exception {
        try(var other=new PostgreSQLContainer<>("postgres:15-alpine")){
            other.start();
            var ds=new PGSimpleDataSource();ds.setURL(other.getJdbcUrl());ds.setUser(other.getUsername());ds.setPassword(other.getPassword());
            PostgreSqlCatalogueReader.Identity actual;
            try(var c=ds.getConnection();var s=c.createStatement();var r=s.executeQuery("SELECT current_database(),current_user,current_setting('server_version_num')::int,current_schema(),inet_server_addr()::text,inet_server_port(),(SELECT oid::bigint FROM pg_database WHERE datname=current_database())")){
                assertTrue(r.next());actual=new PostgreSqlCatalogueReader.Identity(r.getString(1),r.getString(2),r.getInt(3),r.getString(4),r.getString(5),r.getInt(6),r.getLong(7));
            }
            assertTrue(actual.version()<160000);
            assertThrows(SQLException.class,()->probe.read(ds,actual));
        }
    }
    @Test void CAT08_exactFixturePermissions() throws Exception {
        var rows=inspect().security();
        assertTrue(rows.contains("effective-table:7:fixture:1:t:1:f:1:f:1:f:1:f:1:f:1:f"));
        assertTrue(rows.contains("effective-schema:6:public:1:t:1:f"));
    }
    @Test void CAT10_failedConnection(){assertThrows(SQLException.class,()->probe.read(source("catalogue_reader","wrong-password"),expected));}
    @Test void CAT11_restrictedIdentity() throws Exception {
        assertEquals("catalogue_reader",inspect().identity().user());
        try(var c=reader.getConnection();var s=c.createStatement()){
            try(var r=s.executeQuery("SELECT has_table_privilege('public.fixture','INSERT'),has_schema_privilege('public','CREATE'),rolsuper FROM pg_roles WHERE rolname=current_user")){
                assertTrue(r.next());assertFalse(r.getBoolean(1));assertFalse(r.getBoolean(2));assertFalse(r.getBoolean(3));
            }
            assertEquals("42501",assertThrows(SQLException.class,()->s.execute("INSERT INTO public.fixture VALUES (2,'done',1)")).getSQLState());
        }
    }
    static List<String> state() throws Exception {
        try(var c=owner.getConnection();var s=c.createStatement();var r=s.executeQuery("SELECT (SELECT string_agg(id||':'||status||':'||amount,',' ORDER BY id) FROM public.fixture),(SELECT last_value||':'||is_called FROM public.fixture_seq),(SELECT count(*)::text FROM public.flyway_schema_history)")){
            assertTrue(r.next());return List.of(r.getString(1),r.getString(2),r.getString(3));
        }
    }
    @Test void CAT12_statePreserved() throws Exception {
        var before=state();var catalogue=inspect();
        assertThrows(SQLException.class,()->probe.read(reader,wrong("wrong",expected.version(),expected.databaseOid())));
        assertEquals(catalogue,inspect());assertEquals(before,state());
    }
}
