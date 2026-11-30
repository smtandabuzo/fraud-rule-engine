package com.fraudengine.persistence.baseline;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

/** Standalone inspection; deliberately not wired into application startup. */
public final class PostgreSqlCatalogueReader {
    public record Identity(String database, String user, int version, String schema, String serverAddress, int serverPort, long databaseOid) {}
    public record Snapshot(Identity identity, List<String> structure, List<String> security,
                           boolean historyPresent) {
        public Snapshot {
            structure = List.copyOf(structure);
            security = List.copyOf(security);
        }
    }
    public Snapshot read(DataSource source, Identity expected) throws SQLException {
        try (Connection c = source.getConnection()) {
            if (!c.getAutoCommit()) throw new SQLException("Dedicated idle connection required");
            c.setReadOnly(true);
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            c.setAutoCommit(false);
            try {
                Identity identity;
                try (var s = c.createStatement(); var r = s.executeQuery(
                        "SELECT current_database(), current_user, current_setting('server_version_num')::int, current_schema(), current_setting('transaction_read_only'), current_setting('transaction_isolation'), inet_server_addr()::text, inet_server_port(), (SELECT oid::bigint FROM pg_database WHERE datname=current_database())")) {
                    if (!r.next()) throw new SQLException("Missing identity");
                    identity = new Identity(r.getString(1),r.getString(2),r.getInt(3),r.getString(4),r.getString(7),r.getInt(8),r.getLong(9));
                    if (!Objects.equals(expected,identity) || identity.serverAddress()==null || identity.serverPort()<=0 || identity.databaseOid()<=0 ||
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
                capture(c,structure,"types","SELECT t.typname,t.typtype,format_type(t.typbasetype,t.typtypmod),t.typnotnull,t.typdefault FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname='public'");
                capture(c,structure,"enum","SELECT t.typname,e.enumsortorder,e.enumlabel FROM pg_enum e JOIN pg_type t ON t.oid=e.enumtypid JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname='public'");
                capture(c,structure,"policies","SELECT schemaname,tablename,policyname,permissive,roles,cmd,qual,with_check FROM pg_policies WHERE schemaname='public'");
                capture(c,structure,"partitions","SELECT c.relname,pg_get_expr(c.relpartbound,c.oid),p.relname,pg_get_partkeydef(p.oid) FROM pg_inherits i JOIN pg_class c ON c.oid=i.inhrelid JOIN pg_class p ON p.oid=i.inhparent JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'");
                capture(c,structure,"object-inventory","SELECT n.nspname,c.relname,c.relkind FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg_toast%' AND n.nspname NOT LIKE 'pg_temp_%'");
                capture(c,security,"roles","SELECT rolname,rolsuper,rolinherit,rolcreaterole,rolcreatedb,rolcanlogin,rolbypassrls FROM pg_roles");
                capture(c,security,"memberships","SELECT pg_get_userbyid(roleid),pg_get_userbyid(member),admin_option,inherit_option,set_option FROM pg_auth_members");
                capture(c,security,"default-acl","SELECT pg_get_userbyid(d.defaclrole),n.nspname,d.defaclobjtype,d.defaclacl FROM pg_default_acl d LEFT JOIN pg_namespace n ON n.oid=d.defaclnamespace");
                capture(c,security,"effective-table","SELECT c.relname,has_table_privilege(c.oid,'SELECT'),has_table_privilege(c.oid,'INSERT'),has_table_privilege(c.oid,'UPDATE'),has_table_privilege(c.oid,'DELETE'),has_table_privilege(c.oid,'TRUNCATE'),has_table_privilege(c.oid,'REFERENCES'),has_table_privilege(c.oid,'TRIGGER') FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f')");
                capture(c,structure,"domain-constraints","SELECT t.typname,k.conname,k.convalidated,pg_get_constraintdef(k.oid) FROM pg_constraint k JOIN pg_type t ON t.oid=k.contypid JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname='public'");
                capture(c,structure,"partition-keys","SELECT c.relname,pg_get_partkeydef(c.oid) FROM pg_partitioned_table p JOIN pg_class c ON c.oid=p.partrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'");
                capture(c,structure,"routine-inventory","SELECT n.nspname,p.proname,p.prokind,pg_get_function_identity_arguments(p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg_temp_%'");
                capture(c,security,"effective-schema","SELECT nspname,has_schema_privilege(oid,'USAGE'),has_schema_privilege(oid,'CREATE') FROM pg_namespace WHERE nspname='public'");
                capture(c,security,"effective-sequence","SELECT c.relname,has_sequence_privilege(c.oid,'USAGE'),has_sequence_privilege(c.oid,'SELECT'),has_sequence_privilege(c.oid,'UPDATE') FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind='S'");
                capture(c,security,"effective-routine","SELECT p.proname,pg_get_function_identity_arguments(p.oid),has_function_privilege(p.oid,'EXECUTE') FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public'");
                capture(c,security,"effective-database","SELECT datname,has_database_privilege(oid,'CONNECT'),has_database_privilege(oid,'CREATE'),has_database_privilege(oid,'TEMP') FROM pg_database WHERE datname=current_database()");
                capture(c,security,"effective-column","SELECT c.relname,a.attname,has_column_privilege(c.oid,a.attnum,'SELECT'),has_column_privilege(c.oid,a.attnum,'INSERT'),has_column_privilege(c.oid,a.attnum,'UPDATE'),has_column_privilege(c.oid,a.attnum,'REFERENCES'),a.attacl FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f') AND a.attnum>0 AND NOT a.attisdropped");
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
