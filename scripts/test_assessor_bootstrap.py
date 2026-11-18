#!/usr/bin/env python3
"""Check safe, no-overwrite generation of fresh assessor credentials."""
import os
import stat
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
import importlib.util

MODULE_PATH = Path(__file__).with_name("assessor-bootstrap.py")
SPEC = importlib.util.spec_from_file_location("assessor_bootstrap", MODULE_PATH)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class AssessorBootstrapTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.repo = Path(self.temp.name)
        (self.repo / "docker-compose.yml").write_text("services: {}\n", encoding="utf-8")

    def test_creates_private_untracked_env_with_distinct_random_secrets(self):
        path = MODULE.bootstrap(self.repo)
        self.assertEqual(path.name, ".env")
        self.assertEqual(stat.S_IMODE(path.stat().st_mode), 0o600)
        data = path.read_text(encoding="utf-8")
        self.assertNotIn("API_KEY_PAYMENT_GATEWAY=", data)
        kv = dict(line.split("=", 1) for line in data.splitlines() if "=" in line)
        self.assertEqual(set(kv), set(MODULE.REQUIRED))
        self.assertEqual(len(set(kv.values())), len(kv))
        self.assertTrue(all(len(v) > 35 for v in kv.values()))
        self.assertFalse(any("\n" in v for v in kv.values()))

    def test_refuses_to_overwrite_existing_credentials(self):
        path = self.repo / ".env"
        path.write_text("API_KEY_RISK_MANAGEMENT=keep-this-existing-key\n", encoding="utf-8")
        with self.assertRaises(FileExistsError):
            MODULE.bootstrap(self.repo)
        self.assertEqual(path.read_text(), "API_KEY_RISK_MANAGEMENT=keep-this-existing-key\n")

    def test_rejects_missing_compose_and_does_not_create_env(self):
        (self.repo / "docker-compose.yml").unlink()
        with self.assertRaises(ValueError):
            MODULE.bootstrap(self.repo)
        self.assertFalse((self.repo / ".env").exists())

    def test_refuses_existing_symlink(self):
        with tempfile.TemporaryDirectory() as other:
            target = Path(other) / "do-not-edit"
            target.write_text("safe", encoding="utf-8")
            (self.repo / ".env").symlink_to(target)
            with self.assertRaises(FileExistsError):
                MODULE.bootstrap(self.repo)
            self.assertEqual(target.read_text(), "safe")


if __name__ == "__main__":
    unittest.main()
