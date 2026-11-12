#!/usr/bin/env python3
"""Run an isolated Conductor failed-retry probe; never edits application code.

Requires PyYAML and the locally installed conductor executable.
Run from repository root:
    python3 tests/workflows/runtime_failure_probe.py
"""
from __future__ import annotations

import copy
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

try:
    import yaml
except ImportError:
    sys.exit("BLOCKED: PyYAML is required (python3 -m pip install pyyaml)")

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW_DIR = ROOT / ".conductor" / "workflows"
SOURCE = WORKFLOW_DIR / "pr-ready.yaml"
CONDUCTOR = Path.home() / ".local" / "bin" / "conductor"
LOG = Path("/tmp/conductor-pr-ready-failed-retry-probe.log")


def script(agent, command):
    agent.pop("model", None)
    agent.pop("prompt", None)
    agent["type"] = "script"
    agent["command"] = "bash"
    agent["args"] = ["-c", command]


def main():
    if not CONDUCTOR.is_file():
        sys.exit(f"BLOCKED: Conductor executable missing: {CONDUCTOR}")
    workflow = yaml.safe_load(SOURCE.read_text(encoding="utf-8"))
    agents = {agent["name"]: agent for agent in workflow["agents"]}
    required = ("full_java_verify", "full_frontend_verify", "fix_frontend_pr",
                "reverify_frontend_gate", "verification_failed", "pr_summary")
    missing = set(required) - set(agents)
    if missing:
        sys.exit(f"BLOCKED: Unexpected workflow structure: {sorted(missing)}")

    # This is a routing-only test: no Maven, npm, network services, or AI repair.
    script(agents["full_java_verify"], "echo FIXTURE_JAVA_OK; exit 0")
    script(agents["full_frontend_verify"],
           "echo FIXTURE_FRONTEND_FIRST_FAILED >&2; exit 42")
    script(agents["fix_frontend_pr"],
           "echo FIXTURE_REPAIR_ONCE; exit 0")
    script(agents["reverify_frontend_gate"],
           "echo FIXTURE_FRONTEND_RETRY_FAILED >&2; exit 43")
    # Leave verification_failed and pr_summary untouched to test their real routes.
    fd, name = tempfile.mkstemp(prefix=".pr-ready-failure-probe-",
                                suffix=".yaml", dir=WORKFLOW_DIR)
    path = Path(name)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as output:
            yaml.safe_dump(workflow, output, sort_keys=False)
        result = subprocess.run(
            [str(CONDUCTOR), "run", str(path.relative_to(ROOT))],
            cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
            text=True, check=False,
        )
        LOG.write_text(result.stdout, encoding="utf-8")
        print(result.stdout)
        print(f"CONDUCTOR_EXIT_CODE={result.returncode}")
        print(f"LOG={LOG}")
        names = re.findall(r"Agent:\\s*([\\w-]+)", result.stdout)
        expected = ["full_java_verify", "full_frontend_verify",
                    "fix_frontend_pr", "reverify_frontend_gate",
                    "verification_failed"]
        checks = {
            "expected agent sequence": names == expected,
            "repair executed once": names.count("fix_frontend_pr") == 1,
            "success summary absent": "pr_summary" not in names
                and "=== PR Verification Passed ===" not in result.stdout,
            "conductor exit nonzero": result.returncode != 0,
        }
        for label, passed in checks.items():
            print(f"{'PASS' if passed else 'FAIL'}: {label}")
        if not all(checks.values()):
            sys.exit("FAIL: Conductor did not prove fail-closed behaviour")
        print("PASS: Conductor failed-retry behaviour verified")
    finally:
        path.unlink(missing_ok=True)


if __name__ == "__main__":
    main()
