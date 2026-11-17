#!/usr/bin/env python3
"""Hermetic checks for local-only credential bootstrap; no real secrets/network."""
import importlib.util
import os
from pathlib import Path
import stat
import tempfile
import unittest
from unittest.mock import patch

MODULE = Path(__file__).with_name("local-secrets.py")
spec = importlib.util.spec_from_file_location("local_secrets", MODULE)
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

class LocalSecretTests(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.target = Path(self.directory.name) / ".local" / "atm-secrets.env"
        self.file_patch = patch.object(mod, "FILE", self.target)
        self.file_patch.start()
        self.addCleanup(self.file_patch.stop)

    def test_adopts_verified_registered_key_without_logging_secret(self):
        with patch.dict(os.environ, {
                "SYNTHETIC_ATM_FRAUD_SYSTEM_KEY":"already-registered-test-key",
                "SYNTHETIC_PAYMENT_DB_PASSWORD":"current-database-password"}, clear=True), \
             patch.object(mod, "assess", return_value=200):
            mod.bootstrap(False)
        self.assertEqual(0o600, stat.S_IMODE(self.target.stat().st_mode))
        self.assertEqual(0o700, stat.S_IMODE(self.target.parent.stat().st_mode))
        self.assertEqual(mod.read_store(), {
            "API_KEY_PAYMENT_GATEWAY":"already-registered-test-key",
            "SYNTHETIC_PAYMENT_DB_PASSWORD":"current-database-password"})

    def test_bootstrap_refuses_overwriting_existing_key(self):
        with patch.dict(os.environ, {
                "SYNTHETIC_ATM_FRAUD_SYSTEM_KEY":"existing",
                "SYNTHETIC_PAYMENT_DB_PASSWORD":"db"}, clear=True), \
             patch.object(mod, "assess", return_value=200):
            mod.bootstrap(False)
            before = self.target.read_bytes()
            with self.assertRaises(SystemExit):
                mod.bootstrap(False)
            self.assertEqual(before, self.target.read_bytes())

    def test_bootstrap_refuses_invalid_key_without_creating_file(self):
        with patch.dict(os.environ, {
                "SYNTHETIC_ATM_FRAUD_SYSTEM_KEY":"wrong",
                "SYNTHETIC_PAYMENT_DB_PASSWORD":"db"}, clear=True), \
             patch.object(mod, "assess", return_value=401):
            with self.assertRaises(SystemExit):
                mod.bootstrap(False)
        self.assertFalse(self.target.exists())

    def test_adoption_refuses_mismatch_without_overwrite(self):
        self.target.parent.mkdir(mode=0o700)
        mod.write_store({"API_KEY_PAYMENT_GATEWAY":"working","SYNTHETIC_PAYMENT_DB_PASSWORD":"database"})
        with patch.dict(os.environ, {"SYNTHETIC_ATM_FRAUD_SYSTEM_KEY":"invalid"}, clear=True), \
             patch.object(mod, "assess", return_value=401):
            with self.assertRaises(SystemExit):
                mod.adopt()
        self.assertEqual("working", mod.read_store()["API_KEY_PAYMENT_GATEWAY"])

    def test_verify_rejects_invalid_registered_credential(self):
        self.target.parent.mkdir(mode=0o700)
        mod.write_store({"API_KEY_PAYMENT_GATEWAY":"stale","SYNTHETIC_PAYMENT_DB_PASSWORD":"database"})
        with patch.object(mod, "assess", return_value=401):
            with self.assertRaises(SystemExit):
                mod.verify()

    def test_rejects_overpermissive_file(self):
        self.target.parent.mkdir(mode=0o700)
        mod.write_store({"API_KEY_PAYMENT_GATEWAY":"safe","SYNTHETIC_PAYMENT_DB_PASSWORD":"db"})
        self.target.chmod(0o644)
        with self.assertRaises(SystemExit):
            mod.read_store()

if __name__ == "__main__":
    unittest.main()
