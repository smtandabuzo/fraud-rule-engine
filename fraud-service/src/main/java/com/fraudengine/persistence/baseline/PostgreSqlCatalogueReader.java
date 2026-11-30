package com.fraudengine.persistence.baseline;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

/** Standalone inspection; deliberately not wired into application startup. */
public final class PostgreSqlCatalogueReader {
    public record Identity(String database, String user, int version, String schema) {}
    public record Snapshot(Identity identity, List<String> structure, List<String> security,
                           boolean historyPresent) {
        public Snapshot {
            structure = List.copyOf(structure);
            security = List.copyOf(security);
        }
    }
    public Snapshot read(DataSource source, String expectedDatabase, String expectedUser) throws SQLException {
        try (Connection c = source.getConnection()) {
            if (!c.getAutoCommit()) throw new SQLException("Dedicated idle connection required");
            c.setReadOnly(true);
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            c.setAutoCommit(false);
            try {
                Identity identity;
                try (var s = c.createStatement(); var r = s.executeQuery(
                        "SELECT current_database(), current_user, current_setting('server_version_num')::int, current_schema(), current_setting('transaction_read_only'), current_setting('transaction_isolation')")) {
                    if (!r.next()) throw new SQLException("Missing identity");
                    identity = new Identity(r.getString(1),r.getString(2),r.getInt(3),r.getString(4));
                    if (!Objects.equals(expectedDatabase,identity.database()) ||
                        !Objects.equals(expectedUser,identity.user()) ||
                        identity.version()<160000 || identity.version()>=170000 ||
                        !"public".equals(identity.schema()) || !"on".equals(r.getString(5)) ||
                        !"repeatable read".equals(r.getString(6))) throw new SQLException("Unverified database identity or transaction");
                }
                List<String> structure = new ArrayList<>(), security = new ArrayList<>();
                capture(c,structure,"schemas","SELECT nspname FROM pg_namespace WHERE nspname NOT IN ('pg_catalog','information_schema') AND nspname NOT LIKE 'pg_toast%' AND nspname NOT LIKE 'pg_temp_%'");
                capture(c,structure,"relations","SELECT n.nspname,c.relname,c.relkind,c.relpersistence,c.relrowsecurity,c.relforcerowsecurity,CASE WHEN c.relkind IN ('v','m') THEN pg_get_viewdef(c.oid) END FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'");
                capture(c,structure,"columns","SELECT c.relname,a.attname,a.attnum,format_type(a.atttypid,a.atttypmod),a.attnotnull,a.attidentity,a.attgenerated,pg_get_expr(d.adbin,d.adrelid) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum WHERE n.nspname='public' AND a.attnum>0 AND NOT a.attisdropped");
                capture(c,structure,"constraints","SELECT c.relname,k.conname,k.convalidated,pg_get_constraintdef(k.oid) FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'");
                capture(c,structure,"indexes","SELECT c.relname,i.indisvalid,i.indisready,pg_get_indexdef(c.oid) FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'");
                capture(c,structure,"sequences","SELECT sequencename,data_type,start_value,min_value,max_value,increment_by,cycle,cache_size FROM pg_sequences WHERE schemaname='public'");
                capture(c,structure,"triggers","SELECT c.relname,t.tgname,t.tgenabled,pg_get_triggerdef(t.oid) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND NOT t.tgisinternal");
                capture(c,structure,"functions","SELECT p.proname,pg_get_function_identity_arguments(p.oid),pg_get_functiondef(p.oid),p.prosecdef FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND p.prokind IN ('f','p','w')");
                capture(c,structure,"extensions","SELECT extname,extversion FROM pg_extension");
                capture(c,security,"relations","SELECT c.relname,pg_get_userbyid(c.relowner),c.relacl FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'");
                capture(c,security,"functions","SELECT p.proname,pg_get_function_identity_arguments(p.oid),pg_get_userbyid(p.proowner),p.proacl FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public'");
                capture(c,security,"schemas","SELECT nspname,pg_get_userbyid(nspowner),nspacl FROM pg_namespace WHERE nspname='public'");
                boolean history;
                try(var s=c.createStatement();var r=s.executeQuery("SELECT EXISTS (SELECT 1 FROM pg_class WHERE relname='flyway_schema_history')")) {
                    if(!r.next()) throw new SQLException("Missing history detection");
                    history=r.getBoolean(1);
                }
                Collections.sort(structure);
                Collections.sort(security);
                return new Snapshot(identity,structure,security,history);
            } finally { c.rollback(); }
        }
    }
    private static void capture(Connection c,List<String> target,String category,String sql) throws SQLException {
        try(var s=c.createStatement();var r=s.executeQuery(sql)) {
            while(r.next()) {
                var row=new StringBuilder(category);
                for(int i=1;i<=r.getMetaData().getColumnCount();i++) {
                    String value=r.getString(i);
                    row.append(':').append(value==null ? "-1:" : value.length()+":"+value);
                }
                target.add(row.toString());
            }
        }
    }
}
