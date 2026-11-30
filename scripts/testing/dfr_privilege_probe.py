"""Disposable PostgreSQL privilege probe; never connect to an existing database."""
import os, json, unittest
from pathlib import Path
import psycopg
from testcontainers.postgres import PostgresContainer

OUT = Path("evidence")
OUT.mkdir(exist_ok=True)
results = []
roles = ["fraud_migrator", "fraud_runtime", "fraud_policy_publisher", "fraud_policy_reader"]

class Privileges(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.container = PostgresContainer(os.environ["PG_IMAGE"], username="fixture_admin", password="fixture_only", dbname="privilege_fixture", driver=None)
        cls.container.start()
        cls.addClassCleanup(cls.container.stop)
        cls.host = cls.container.get_container_host_ip()
        cls.port = cls.container.get_exposed_port(5432)
        cls.admin = cls.connect("fixture_admin")
        cls.addClassCleanup(cls.admin.close)
        a = cls.admin
        a.execute("CREATE ROLE fraud_schema_owner NOLOGIN")
        for role in roles:
            a.execute(f"CREATE ROLE {role} LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD 'fixture_only'")
        a.execute("GRANT fraud_schema_owner TO fraud_migrator WITH INHERIT FALSE, SET TRUE")
        a.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC")
        a.execute("CREATE SCHEMA fraud_policy AUTHORIZATION fraud_schema_owner")
        a.execute("SET ROLE fraud_schema_owner")
        a.execute("""
          ALTER DEFAULT PRIVILEGES REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
          CREATE TABLE fraud_policy.config_revision(id int PRIMARY KEY, value text NOT NULL);
          CREATE TABLE fraud_policy.policy_revision(id int PRIMARY KEY, sealed boolean NOT NULL);
          CREATE TABLE fraud_policy.membership(policy int REFERENCES fraud_policy.policy_revision, config int REFERENCES fraud_policy.config_revision, PRIMARY KEY(policy,config));
          CREATE TABLE fraud_policy.audit(id int PRIMARY KEY);
          CREATE TABLE fraud_policy.legacy_config(id int PRIMARY KEY, value text);
          CREATE TABLE fraud_policy.legacy_parameters(id int PRIMARY KEY, value text);
          CREATE FUNCTION fraud_policy.immutable() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'immutable' USING ERRCODE='P0001'; END $$;
          CREATE TRIGGER config_guard BEFORE UPDATE OR DELETE ON fraud_policy.config_revision FOR EACH ROW EXECUTE FUNCTION fraud_policy.immutable();
          CREATE TRIGGER audit_guard BEFORE UPDATE OR DELETE ON fraud_policy.audit FOR EACH ROW EXECUTE FUNCTION fraud_policy.immutable();
          CREATE TRIGGER audit_truncate BEFORE TRUNCATE ON fraud_policy.audit FOR EACH STATEMENT EXECUTE FUNCTION fraud_policy.immutable();
          CREATE FUNCTION fraud_policy.membership_guard() RETURNS trigger LANGUAGE plpgsql AS $$
          BEGIN
            IF EXISTS (SELECT 1 FROM fraud_policy.policy_revision WHERE id=CASE WHEN TG_OP='INSERT' THEN NEW.policy ELSE OLD.policy END AND sealed) THEN RAISE EXCEPTION 'sealed' USING ERRCODE='P0001'; END IF;
            IF TG_OP='UPDATE' AND NEW.policy<>OLD.policy THEN RAISE EXCEPTION 'move forbidden' USING ERRCODE='P0001'; END IF;
            IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
          END $$;
          CREATE TRIGGER membership_guard BEFORE INSERT OR UPDATE OR DELETE ON fraud_policy.membership FOR EACH ROW EXECUTE FUNCTION fraud_policy.membership_guard();
          INSERT INTO fraud_policy.config_revision VALUES (1,'original'),(2,'candidate');
          INSERT INTO fraud_policy.policy_revision VALUES (1,false);
          INSERT INTO fraud_policy.membership VALUES (1,1);
          UPDATE fraud_policy.policy_revision SET sealed=true WHERE id=1;
          CREATE FUNCTION fraud_policy.publish_probe() RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,fraud_policy,pg_temp AS $$
          BEGIN INSERT INTO fraud_policy.config_revision VALUES (3,'published'); RETURN (SELECT value FROM fraud_policy.config_revision WHERE id=3); END $$;
          GRANT USAGE ON SCHEMA fraud_policy TO fraud_runtime,fraud_policy_publisher,fraud_policy_reader;
          GRANT SELECT ON fraud_policy.config_revision,fraud_policy.policy_revision,fraud_policy.membership TO fraud_runtime,fraud_policy_reader;
          GRANT EXECUTE ON FUNCTION fraud_policy.publish_probe() TO fraud_policy_publisher;
          GRANT SELECT,INSERT ON fraud_policy.audit TO fraud_runtime;
          GRANT SELECT,INSERT,UPDATE,DELETE ON fraud_policy.legacy_config,fraud_policy.legacy_parameters TO fraud_runtime;
          INSERT INTO fraud_policy.legacy_config VALUES(1,'legacy');
          INSERT INTO fraud_policy.legacy_parameters VALUES(1,'parameter');
        """)
        a.execute("RESET ROLE")
        cls.connections = {r:cls.connect(r) for r in roles}
        for c in cls.connections.values(): cls.addClassCleanup(c.close)
        wrapped = cls.container.get_wrapped_container()
        wrapped.reload()
        image = wrapped.image
        image.reload()
        reference = os.environ["PG_IMAGE"]
        expected = os.environ["PG_EXPECTED_IMAGE_ID"]
        running = wrapped.attrs["Image"]
        digests = image.attrs.get("RepoDigests") or []
        version, version_num = a.execute("SELECT version(), current_setting('server_version_num')").fetchone()
        provenance = {"registry_reference": reference, "expected_image_id": expected,
                      "running_image_id": running, "inspected_image_id": image.id,
                      "repo_digests": digests, "container_id": wrapped.id,
                      "server_version": version, "server_version_num": int(version_num)}
        (OUT/"container-provenance.json").write_text(json.dumps(provenance, indent=2))
        (OUT/"container-provenance.txt").write_text(json.dumps(provenance, indent=2)+"\n")
        if not (expected == running == image.id and reference in digests
                and 160000 <= int(version_num) < 170000):
            raise AssertionError("PostgreSQL image or server provenance mismatch")
        print("Verified PostgreSQL provenance:", json.dumps(provenance), flush=True)
    @classmethod
    def connect(cls, role):
        return psycopg.connect(host=cls.host,port=cls.port,dbname="privilege_fixture",user=role,password="fixture_only",autocommit=True)
    def q(self, role, sql):
        return self.connections[role].execute(sql)
    def deny(self, role, sql, state="42501"):
        c = self.admin if role=="admin" else self.connections[role]
        with self.assertRaises(psycopg.Error) as e: c.execute(sql)
        self.assertEqual(e.exception.sqlstate,state)
        results.append({"test":self._testMethodName,"role":role,"operation":sql,"sqlstate":state})
    def test_01_owner(self):
        self.assertFalse(self.admin.execute("SELECT rolcanlogin FROM pg_roles WHERE rolname='fraud_schema_owner'").fetchone()[0])
    def test_02_migrator(self):
        c=self.connections["fraud_migrator"]
        c.execute("SET ROLE fraud_schema_owner")
        try:
            self.assertEqual(c.execute("SELECT current_user,session_user").fetchone(),("fraud_schema_owner","fraud_migrator"))
            c.execute("CREATE TABLE fraud_policy.migration_probe(id int)")
            c.execute("DROP TABLE fraud_policy.migration_probe")
        finally: c.execute("RESET ROLE")
    def test_03_identities(self):
        for r in roles:
            self.assertEqual(self.q(r,"SELECT current_user,session_user").fetchone(),(r,r))
            self.assertEqual(self.q(r,"SELECT rolsuper,rolcreatedb,rolcreaterole,rolreplication,rolbypassrls FROM pg_roles WHERE rolname=current_user").fetchone(),(False,)*5)
    def test_04_read(self):
        for r in ["fraud_runtime","fraud_policy_reader"]:
            self.assertEqual(self.q(r,"SELECT value FROM fraud_policy.config_revision WHERE id=1").fetchone()[0],"original")
    def test_05_publish(self):
        self.assertEqual(self.q("fraud_policy_publisher","SELECT fraud_policy.publish_probe()").fetchone()[0],"published")
    def test_06_execute_denied(self):
        for r in ["fraud_runtime","fraud_policy_reader"]: self.deny(r,"SELECT fraud_policy.publish_probe()")
    def test_07_direct_dml(self):
        for r in ["fraud_runtime","fraud_policy_publisher","fraud_policy_reader"]:
            for sql in ["INSERT INTO fraud_policy.config_revision VALUES(99,'bad')","UPDATE fraud_policy.policy_revision SET sealed=false","DELETE FROM fraud_policy.policy_revision"]: self.deny(r,sql)
    def test_08_config_guard(self):
        for sql in ["UPDATE fraud_policy.config_revision SET value='bad' WHERE id=1","DELETE FROM fraud_policy.config_revision WHERE id=2"]:
            self.deny("fraud_runtime",sql)
            self.deny("admin",sql,"P0001")
    def test_09_membership_guard(self):
        for sql in ["INSERT INTO fraud_policy.membership VALUES(1,2)","UPDATE fraud_policy.membership SET config=2 WHERE policy=1","DELETE FROM fraud_policy.membership WHERE policy=1"]:
            for r in ["fraud_runtime","fraud_policy_publisher"]: self.deny(r,sql)
            self.deny("admin",sql,"P0001")
    def test_10_audit(self):
        self.q("fraud_runtime","INSERT INTO fraud_policy.audit VALUES(1)")
        for sql in ["UPDATE fraud_policy.audit SET id=2","DELETE FROM fraud_policy.audit"]:
            self.deny("fraud_runtime",sql)
            self.deny("admin",sql,"P0001")
    def test_11_truncate(self):
        self.deny("fraud_runtime","TRUNCATE fraud_policy.audit")
        self.deny("admin","TRUNCATE fraud_policy.audit","P0001")
        self.deny("fraud_policy_publisher","TRUNCATE fraud_policy.membership")
    def test_12_ddl(self):
        for r in ["fraud_runtime","fraud_policy_publisher"]:
            self.deny(r,"ALTER TABLE fraud_policy.membership DISABLE TRIGGER membership_guard")
            self.deny(r,"ALTER TABLE fraud_policy.config_revision ADD COLUMN bad int")
    def test_13_escalation(self):
        for r in roles[1:]:
            self.deny(r,"SET ROLE fraud_schema_owner")
            self.deny(r,"CREATE ROLE forbidden_role")
    def test_14_public(self):
        for r in roles[1:]:
            self.deny(r,"CREATE TABLE public.forbidden(id int)")
            self.deny(r,"CREATE TABLE fraud_policy.forbidden(id int)")
        self.assertFalse(self.admin.execute("SELECT has_function_privilege('fraud_runtime','fraud_policy.publish_probe()','EXECUTE')").fetchone()[0])
    def test_15_search_path(self):
        c=self.connections["fraud_policy_publisher"]
        c.execute("CREATE TEMP TABLE config_revision(id int,value text)")
        c.execute("SET search_path=pg_temp,public")
        c.execute("BEGIN")
        try:
            # Existing id 3 must collide in protected table, not insert into shadow.
            with self.assertRaises(psycopg.Error) as e: c.execute("SELECT fraud_policy.publish_probe()")
            self.assertEqual(e.exception.sqlstate,"23505")
        finally: c.execute("ROLLBACK")
        self.assertEqual(c.execute("SELECT count(*) FROM pg_temp.config_revision").fetchone()[0],0)
        c.execute("RESET search_path")
    def test_16_fence(self):
        for table in ["legacy_config","legacy_parameters"]:
            self.q("fraud_runtime",f"UPDATE fraud_policy.{table} SET value='before-fence'")
            self.admin.execute(f"REVOKE INSERT,UPDATE,DELETE ON fraud_policy.{table} FROM fraud_runtime")
            for sql in [f"UPDATE fraud_policy.{table} SET value='bad'",f"DELETE FROM fraud_policy.{table}",f"INSERT INTO fraud_policy.{table} VALUES(2,'bad')"]: self.deny("fraud_runtime",sql)
            self.assertEqual(self.q("fraud_runtime",f"SELECT value FROM fraud_policy.{table}").fetchone()[0],"before-fence")
    def test_17_catalogue(self):
        queries={
          "role-catalogue":"SELECT rolname,rolcanlogin,rolsuper,rolinherit,rolcreatedb,rolcreaterole,rolreplication,rolbypassrls FROM pg_roles WHERE rolname LIKE 'fraud_%' ORDER BY 1",
          "membership-catalogue":"SELECT pg_get_userbyid(roleid),pg_get_userbyid(member),admin_option,inherit_option,set_option FROM pg_auth_members WHERE pg_get_userbyid(member) LIKE 'fraud_%'",
          "ownership-catalogue":"SELECT c.relname,pg_get_userbyid(c.relowner),c.relacl FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='fraud_policy' ORDER BY 1",
          "function-security":"SELECT p.proname,pg_get_userbyid(p.proowner),p.prosecdef,p.proconfig,p.proacl FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='fraud_policy' ORDER BY 1",
          "default-acl":"SELECT pg_get_userbyid(defaclrole),defaclobjtype,defaclacl FROM pg_default_acl",
          "schema-catalogue":"SELECT nspname,pg_get_userbyid(nspowner),nspacl FROM pg_namespace WHERE nspname='fraud_policy'",
          "trigger-catalogue":"SELECT tgname,tgenabled,pg_get_triggerdef(oid) FROM pg_trigger WHERE NOT tgisinternal",
          "effective-privileges":"SELECT r.rolname,c.relname,has_table_privilege(r.oid,c.oid,'SELECT'),has_table_privilege(r.oid,c.oid,'INSERT'),has_table_privilege(r.oid,c.oid,'UPDATE'),has_table_privilege(r.oid,c.oid,'DELETE'),has_table_privilege(r.oid,c.oid,'TRUNCATE') FROM pg_roles r CROSS JOIN pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE r.rolname LIKE 'fraud_%' AND n.nspname='fraud_policy' AND c.relkind='r' ORDER BY 1,2"}
        for name,sql in queries.items():
            rows=self.admin.execute(sql).fetchall()
            (OUT/(name+".txt")).write_text(repr(rows)+"\n")
        self.assertEqual(self.admin.execute("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='fraud_policy' AND c.relowner<> (SELECT oid FROM pg_roles WHERE rolname='fraud_schema_owner')").fetchone()[0],0)
        for r in roles[1:]:
            self.assertFalse(self.admin.execute("SELECT pg_has_role(%s,'fraud_schema_owner','MEMBER')",(r,)).fetchone()[0])
            self.assertFalse(self.admin.execute("SELECT has_schema_privilege(%s,'fraud_policy','CREATE')",(r,)).fetchone()[0])
    def test_18_final(self):
        expected={"config_revision":[(1,"original"),(2,"candidate"),(3,"published")],"policy_revision":[(1,True)],"membership":[(1,1)],"audit":[(1,)],"legacy_config":[(1,"before-fence")],"legacy_parameters":[(1,"before-fence")]}
        for table,rows in expected.items():
            self.assertEqual(self.admin.execute(f"SELECT * FROM fraud_policy.{table} ORDER BY 1").fetchall(),rows)
        (OUT/"final-state-verification.txt").write_text(repr(expected))
    @classmethod
    def tearDownClass(cls):
        (OUT/"operation-results.json").write_text(json.dumps(results,indent=2))

if __name__=="__main__":
    import xmlrunner
    unittest.main(testRunner=xmlrunner.XMLTestRunner(output=str(OUT)),verbosity=2)
