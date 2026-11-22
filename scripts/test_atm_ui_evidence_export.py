import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "atm_ui_export", Path(__file__).with_name("export-atm-ui-snapshot.py"))
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)

EXAMPLE = {
    "paymentId": "1883a2b5-13a4-487f-a496-879e86dc9e7a",
    "terminalId": "ATM00001", "rrn": "SYN000000001", "stan": 1234,
    "amountMinor": 15000, "authorizationStatus": "APPROVED",
    "issuerResponseCode": "00", "dispenseStatus": "NOT_STARTED",
    "reversalStatus": "NOT_REQUIRED",
    "createdAt": "2026-11-18T17:00:00Z",
    "updatedAt": "2026-11-18T17:00:00Z",
    "request_fingerprint": "DO-NOT-EXPORT",
}


class AtmUiSnapshotTest(unittest.TestCase):
    def test_export_only_whitelisted_synthetic_status_fields(self):
        with tempfile.TemporaryDirectory() as work:
            dest = Path(work) / "payment-history.json"
            MODULE.write_snapshot([EXAMPLE], dest)
            data = json.loads(dest.read_text(encoding="utf-8"))
            self.assertEqual(data["source"], "payment_lifecycle")
            self.assertEqual(data["payments"][0]["rrn"], "SYN000000001")
            self.assertEqual(data["payments"][0]["amountMinor"], 15000)
            self.assertNotIn("request_fingerprint", dest.read_text())
            self.assertNotIn("customerId", dest.read_text())
            self.assertNotIn("accountId", dest.read_text())

    def test_rejects_bad_rows_without_overwriting_previous_snapshot(self):
        with tempfile.TemporaryDirectory() as work:
            dest = Path(work) / "payment-history.json"
            MODULE.write_snapshot([EXAMPLE], dest)
            old = dest.read_bytes()
            bad = dict(EXAMPLE, rrn="BAD")
            with self.assertRaises(ValueError):
                MODULE.write_snapshot([bad], dest)
            self.assertEqual(old, dest.read_bytes())

    def test_rejects_more_than_fifty_rows(self):
        with self.assertRaises(ValueError):
            MODULE.validate_rows([EXAMPLE] * 51)


if __name__ == "__main__":
    unittest.main()
