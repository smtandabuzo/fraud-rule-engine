#!/usr/bin/env python3
"""Synthetic-only unit tests for the gateway readiness guard (no Docker required)."""
import importlib.util
from pathlib import Path
import unittest
from unittest.mock import MagicMock, patch

SCRIPT = Path(__file__).with_name("spec14-live-log-privacy.py")
SPEC = importlib.util.spec_from_file_location("spec14_live_log_privacy", SCRIPT)
module = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(module)


class ReadinessTests(unittest.TestCase):
    def test_becomes_ready_after_transient_connection_reset(self):
        response = MagicMock()
        response.__enter__.return_value = response
        response.status = 200
        with patch.object(module.urllib.request, "urlopen",
                          side_effect=[ConnectionResetError("synthetic reset"), response]) as open_mock, \
             patch.object(module.json, "load", return_value={"status": "UP"}), \
             patch.object(module.time, "sleep") as sleep:
            self.assertTrue(module.wait_for_gateway_ready(attempts=2, interval_seconds=0))
            self.assertEqual(open_mock.call_count, 2)
            sleep.assert_called_once()

    def test_unhealthy_endpoint_never_probes_sensitive_path(self):
        response = MagicMock()
        response.__enter__.return_value = response
        response.status = 200
        with patch.object(module.urllib.request, "urlopen", return_value=response) as opened, \
             patch.object(module.json, "load", return_value={"status": "DOWN"}), \
             patch.object(module.time, "sleep"):
            self.assertFalse(module.wait_for_gateway_ready(attempts=2, interval_seconds=0))
            self.assertTrue(all(call.args[0] == module.HEALTH_URL for call in opened.call_args_list))


if __name__ == "__main__":
    unittest.main()
