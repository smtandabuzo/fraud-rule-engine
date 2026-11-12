"""Unit tests for Conductor's fail-closed PR verification event interpreter."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[2] / "scripts" / "verify-pr-ready.py"
spec = importlib.util.spec_from_file_location("pr_ready_verify", SCRIPT)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

def event(kind, **data):
    return {"type": kind, "data": data}

def successful():
    return [
        event("workflow_started", name="fraud-rule-engine-pr-ready"),
        event("script_completed", agent_name="full_java_verify", exit_code=0),
        event("route_taken", from_agent="full_java_verify", to_agent="full_frontend_verify"),
        event("script_completed", agent_name="full_frontend_verify", exit_code=0),
        event("route_taken", from_agent="full_frontend_verify", to_agent="pr_summary"),
        event("script_completed", agent_name="pr_summary", exit_code=0),
        event("route_taken", from_agent="pr_summary", to_agent="$end"),
        event("workflow_completed", output={}),
    ]

class RuntimeStatusTests(unittest.TestCase):
    def check(self, events, expected):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "events.jsonl"
            path.write_text("\n".join(json.dumps(e) for e in events))
            actual, message = module.verify_events(path)
            self.assertEqual(actual, expected, message)

    def test_normal_success(self):
        self.check(successful(), True)

    def test_frontend_failed_retry_is_failure(self):
        events = successful()
        events[3:5] = [
            event("script_completed", agent_name="full_frontend_verify", exit_code=42),
            event("route_taken", from_agent="full_frontend_verify", to_agent="fix_frontend_pr"),
            event("agent_started", agent_name="fix_frontend_pr"),
            event("script_completed", agent_name="fix_frontend_pr", exit_code=0),
            event("route_taken", from_agent="fix_frontend_pr", to_agent="reverify_frontend_gate"),
            event("script_completed", agent_name="reverify_frontend_gate", exit_code=43),
            event("route_taken", from_agent="reverify_frontend_gate", to_agent="verification_failed"),
            event("agent_started", agent_name="verification_failed"),
            event("script_completed", agent_name="verification_failed", exit_code=1),
            event("route_taken", from_agent="verification_failed", to_agent="$end"),
        ]
        events = [e for e in events if not (e["type"] == "script_completed" and e["data"].get("agent_name") == "pr_summary")
                  and not (e["type"] == "route_taken" and e["data"].get("from_agent") == "pr_summary")]
        self.check(events, False)

    def test_successful_frontend_retry(self):
        events = successful()
        events[3:5] = [
            event("script_completed", agent_name="full_frontend_verify", exit_code=42),
            event("route_taken", from_agent="full_frontend_verify", to_agent="fix_frontend_pr"),
            event("agent_started", agent_name="fix_frontend_pr"),
            event("route_taken", from_agent="fix_frontend_pr", to_agent="reverify_frontend_gate"),
            event("script_completed", agent_name="reverify_frontend_gate", exit_code=0),
            event("route_taken", from_agent="reverify_frontend_gate", to_agent="pr_summary"),
        ]
        self.check(events, True)

    def test_successful_script_repair(self):
        events = successful()
        events[3:5] = [
            event("script_completed", agent_name="full_frontend_verify", exit_code=42),
            event("route_taken", from_agent="full_frontend_verify", to_agent="fix_frontend_pr"),
            event("agent_started", agent_name="fix_frontend_pr"),
            event("script_completed", agent_name="fix_frontend_pr", exit_code=0),
            event("route_taken", from_agent="fix_frontend_pr", to_agent="reverify_frontend_gate"),
            event("script_completed", agent_name="reverify_frontend_gate", exit_code=0),
            event("route_taken", from_agent="reverify_frontend_gate", to_agent="pr_summary"),
        ]
        self.check(events, True)

    def test_failed_script_repair(self):
        events = successful()
        events[3:5] = [
            event("script_completed", agent_name="full_frontend_verify", exit_code=42),
            event("route_taken", from_agent="full_frontend_verify", to_agent="fix_frontend_pr"),
            event("agent_started", agent_name="fix_frontend_pr"),
            event("script_completed", agent_name="fix_frontend_pr", exit_code=1),
            event("route_taken", from_agent="fix_frontend_pr", to_agent="reverify_frontend_gate"),
            event("script_completed", agent_name="reverify_frontend_gate", exit_code=0),
            event("route_taken", from_agent="reverify_frontend_gate", to_agent="pr_summary"),
        ]
        self.check(events, False)

    def test_successful_java_retry(self):
        events = successful()
        events[1:3] = [
            event("script_completed", agent_name="full_java_verify", exit_code=42),
            event("route_taken", from_agent="full_java_verify", to_agent="fix_verify_or_coverage"),
            event("agent_started", agent_name="fix_verify_or_coverage"),
            event("route_taken", from_agent="fix_verify_or_coverage", to_agent="reverify_java_gate"),
            event("script_completed", agent_name="reverify_java_gate", exit_code=0),
            event("route_taken", from_agent="reverify_java_gate", to_agent="full_frontend_verify"),
        ]
        self.check(events, True)

    def test_java_failed_retry_is_failure(self):
        events = successful()
        events[1] = event("script_completed", agent_name="full_java_verify", exit_code=42)
        self.check(events, False)

    def test_missing_completion(self):
        self.check(successful()[:-1], False)

    def test_missing_summary(self):
        events = [e for e in successful() if e["data"].get("agent_name") != "pr_summary"]
        self.check(events, False)

    def test_extract_wrapped_event_log_path(self):
        output = ("Event log written to: \n"
                  "/tmp/conductor/conductor-fraud-rule-engine-pr-ready-20261112-124614-ec42a4be.eve\n"
                  "nts.jsonl\n{}\n")
        self.assertEqual(
            module.extract_log_paths(output),
            ["/tmp/conductor/conductor-fraud-rule-engine-pr-ready-20261112-124614-ec42a4be.events.jsonl"],
        )

    def test_extract_unwrapped_event_log_path(self):
        path = "/tmp/conductor/conductor-fraud-rule-engine-pr-ready-20261112-123914-3a804941.events.jsonl"
        self.assertEqual(module.extract_log_paths(f"Event log written to: {path}\n{{}}\n"), [path])

    def test_extract_rejects_missing_event_log(self):
        self.assertEqual(module.extract_log_paths("Workflow completed successfully\n"), [])

    def test_malformed_log(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "events.jsonl"
            path.write_text("{invalid")
            self.assertFalse(module.verify_events(path)[0])

if __name__ == "__main__":
    unittest.main()
