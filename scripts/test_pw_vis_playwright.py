"""Isolation regression tests; no real credentials or browser services needed."""
import importlib.util
import os
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location("launcher", Path(__file__).with_name("pw-vis-playwright.py"))
launcher = importlib.util.module_from_spec(spec)
spec.loader.exec_module(launcher)

class LaunchSecurityTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.secret = Path(self.tmp.name) / "login"
        self.secret.write_text("synthetic-private-login-123")
        os.chmod(self.secret, 0o600)
        self.env = {
            "CI": "true", "PATH": "/usr/bin", "HOME": self.tmp.name,
            "E2E_KEYCLOAK_PASSWORD_FILE": str(self.secret),
            "E2E_ATM_APPROVED_RRN": "SYN000000001",
            "E2E_ATM_BLOCKED_RRN": "SYN000000002",
            "E2E_CORE_EVALUATION_ID": "synthetic-eval",
            "E2E_ATM_GOVERNED_RRN": "SYN000000003",
            "REVERSAL_UI_DEMO": "true",
            "E2E_KEYCLOAK_PASSWORD": "synthetic-private-login-123",
            "SESSION_SECRET": "synthetic-session-secret-123",
            "API_KEY_PAYMENT_GATEWAY": "synthetic-api-key-123",
            "GITHUB_TOKEN": "synthetic-gh-token-123",
        }

    def test_four_phases_and_no_unapproved_environment(self):
        for phase in launcher.PHASES:
            with self.subTest(phase=phase):
                child = launcher.build_env(self.env, phase)
                self.assertEqual(child["PW_VIS_REPORT_DIR"], "playwright-visual-reports/" + phase)
                self.assertEqual(child["E2E_KEYCLOAK_PASSWORD_FILE"], str(self.secret))
                for name in ("SESSION_SECRET", "API_KEY_PAYMENT_GATEWAY", "GITHUB_TOKEN", "E2E_KEYCLOAK_PASSWORD"):
                    self.assertNotIn(name, child)
                self.assertNotIn("synthetic-private-login-123", child.values())

    def test_missing_or_insecure_credentials_fail_closed(self):
        for mutation in ("missing", "world-readable", "wrong-path", "no-ci"):
            with self.subTest(mutation=mutation):
                env = dict(self.env)
                if mutation == "missing":
                    env.pop("E2E_KEYCLOAK_PASSWORD_FILE")
                elif mutation == "world-readable":
                    os.chmod(self.secret, 0o644)
                elif mutation == "wrong-path":
                    env["E2E_KEYCLOAK_PASSWORD_FILE"] = "relative-login"
                elif mutation == "no-ci":
                    env["CI"] = "false"
                with self.assertRaises(ValueError):
                    launcher.build_env(env, "integration")
                os.chmod(self.secret, 0o600)

    def test_no_unsupported_phase_and_required_identifiers(self):
        with self.assertRaises(ValueError):
            launcher.build_env(self.env, "unreviewed")
        env = dict(self.env)
        del env["E2E_ATM_GOVERNED_RRN"]
        with self.assertRaises(ValueError):
            launcher.build_env(env, "maker-checker-pre")

if __name__ == "__main__":
    unittest.main()
