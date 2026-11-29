import base64
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

spec = importlib.util.spec_from_file_location("gate", Path(__file__).with_name("playwright-visual-export.py"))
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)

class ExportTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name) / "reports"
        self.root.mkdir()
        self.out = Path(self.tmp.name) / "export.zip"
        self.secrets = (b"PRIVATE_FIXTURE_123",)
        for phase in gate.PHASES:
            (self.root / phase).mkdir()
            self.write(phase)
        self.approval = dict(run_id="123", checkout_sha="a"*40, reviewer="reviewer", files=gate.manifest(gate.inspect(self.root,self.secrets)))

    def write(self, phase, value="passed"):
        buf = io.BytesIO()
        with zipfile.ZipFile(buf,"w",zipfile.ZIP_DEFLATED) as z:
            z.writestr("report.json",json.dumps({"result":value}))
        (self.root / phase / "index.html").write_bytes(b'<html>data:application/zip;base64,'+base64.b64encode(buf.getvalue())+b'</html>')

    def denied(self):
        with self.assertRaises(Exception):
            gate.export(self.root,self.approval,self.out,self.secrets)
        self.assertFalse(self.out.exists())

    def test_valid(self):
        gate.export(self.root,self.approval,self.out,self.secrets)
        with zipfile.ZipFile(self.out) as z:
            self.assertEqual(gate.manifest({p:z.read(p) for p in self.approval["files"]}),self.approval["files"])

    def test_plain_marker(self):
        p=self.root/"integration"/"index.html"
        p.write_bytes(p.read_bytes()+self.secrets[0])
        self.denied()

    def test_compressed_marker(self):
        self.write("integration",self.secrets[0].decode())
        self.denied()

    def test_password_marker_in_embedded_metadata_is_denied(self):
        self.write("integration", {"metadata": {"env": {"LOGIN": self.secrets[0].decode()}}})
        self.denied()

    def test_password_marker_in_action_title_is_denied(self):
        self.write("maker-checker-pre", {"tests": [{"title": "locator.fill(" + self.secrets[0].decode() + ")"}]})
        self.denied()

    def test_metadata_escape_does_not_bypass_detection(self):
        encoded = "".join("\\u%04x" % ord(x) for x in self.secrets[0].decode())
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
            z.writestr("report.json", '{"metadata":{"secret":"' + encoded + '"}}')
        (self.root / "integration" / "index.html").write_bytes(
            b'<html>data:application/zip;base64,' + base64.b64encode(buf.getvalue()) + b'</html>'
        )
        self.denied()

    def test_heuristic_detects_unlisted_secret_in_report(self):
        self.write("reversal", {"metadata": {"client_secret": "synthetic-another-secret-123"}})
        self.denied()

    def test_attachment(self):
        (self.root/"integration"/"trace.zip").write_bytes(b"binary")
        self.denied()

    def test_missing_phase(self):
        (self.root/"reversal"/"index.html").unlink()
        self.denied()

    def test_malformed(self):
        (self.root/"integration"/"index.html").write_text("invalid")
        self.denied()

    def test_changed_after_review(self):
        self.write("integration","different")
        self.denied()

    def test_missing_review(self):
        self.approval["reviewer"]=""
        self.denied()

if __name__ == "__main__":
    unittest.main()
