#!/usr/bin/env python3
"""Run Conductor and enforce the PR verification outcome using this run's event log."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys

LOG_MARKER = "Event log written to:"
LOG_FILE_PATTERN = re.compile(r"^/tmp/conductor/[A-Za-z0-9_.-]+\.events\.jsonl$")

def extract_log_paths(output):
    """Extract only paths printed after an event-log marker in this run.

    Conductor may wrap the absolute path across lines, including inside
    the .events.jsonl suffix. Stop before the next blank line or JSON output.
    """
    paths = []
    for match in re.finditer(re.escape(LOG_MARKER), output):
        tail = output[match.end():]
        # Terminal wrapping may insert newlines inside a filename.
        candidate = []
        for line in tail.splitlines():
            stripped = line.strip()
            if not stripped:
                if candidate:
                    break
                continue
            if stripped.startswith("/tmp/conductor/") or candidate:
                if stripped.startswith("{") or stripped.startswith("}"):
                    break
                candidate.append(stripped)
                joined = "".join(candidate)
                if LOG_FILE_PATTERN.fullmatch(joined):
                    paths.append(joined)
                    break
            else:
                break
    return paths

def verify_events(path):
    try:
        events = [json.loads(line) for line in path.read_text().splitlines() if line.strip()]
    except (OSError, ValueError, UnicodeError) as exc:
        return False, f"Unreadable event log: {exc}"
    if not events or any(not isinstance(e, dict) or not isinstance(e.get("data"), dict) for e in events):
        return False, "Missing or malformed events"
    def selected(kind):
        return [e["data"] for e in events if e.get("type") == kind]
    started = selected("workflow_started")
    completed = selected("workflow_completed")
    if len(started) != 1 or started[0].get("name") != "fraud-rule-engine-pr-ready":
        return False, "Wrong or missing workflow_started"
    if len(completed) != 1 or events[-1].get("type") != "workflow_completed":
        return False, "Missing or ambiguous workflow completion"
    scripts = selected("script_completed")
    agent_starts = selected("agent_started")
    routes = [(d.get("from_agent"), d.get("to_agent")) for d in selected("route_taken")]
    if any(d.get("agent_name") == "verification_failed" for d in scripts + agent_starts) or any(
        "verification_failed" in pair for pair in routes
    ):
        return False, "Terminal verification_failed path executed"
    def results(name):
        return [d for d in scripts if d.get("agent_name") == name]
    def gate(first, retry, repair, target):
        initial, repeated = results(first), results(retry)
        if len(initial) != 1 or len(repeated) > 1:
            return False
        if initial[0].get("exit_code") == 0:
            return not repeated and not any(d.get("agent_name") == repair for d in agent_starts) and (first, target) in routes
        return (len(repeated) == 1 and repeated[0].get("exit_code") == 0
                and sum(d.get("agent_name") == repair for d in agent_starts) == 1
                and (first, repair) in routes and (repair, retry) in routes
                and (retry, target) in routes)
    if not gate("full_java_verify", "reverify_java_gate", "fix_verify_or_coverage", "full_frontend_verify"):
        return False, "Java gate not proven successful"
    if not gate("full_frontend_verify", "reverify_frontend_gate", "fix_frontend_pr", "pr_summary"):
        return False, "Frontend gate not proven successful"
    if len(results("pr_summary")) != 1 or results("pr_summary")[0].get("exit_code") != 0:
        return False, "PR summary not successful"
    if ("pr_summary", "$end") not in routes:
        return False, "PR summary did not reach terminal route"
    allowed = {"full_java_verify", "reverify_java_gate", "fix_verify_or_coverage",
               "full_frontend_verify", "reverify_frontend_gate", "fix_frontend_pr",
               "pr_summary"}
    for repair in ("fix_verify_or_coverage", "fix_frontend_pr"):
        repair_results = results(repair)
        if len(repair_results) > 1 or any(d.get("exit_code") != 0 for d in repair_results):
            return False, f"Repair script failed or ran more than once: {repair}"
    if any(d.get("agent_name") not in allowed for d in scripts):
        return False, "Unexpected script execution"
    return True, "Verified Java, frontend, PR summary, and successful termination"

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--workflow", default=".conductor/workflows/pr-ready.yaml")
    parser.add_argument("--conductor", default=str(Path.home() / ".local/bin/conductor"))
    args = parser.parse_args()
    try:
        result = subprocess.run([args.conductor, "run", args.workflow],
                                cwd=Path(__file__).resolve().parents[1],
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                text=True, errors="replace", check=False)
    except OSError as exc:
        print(f"FAIL: Could not launch Conductor: {exc}", file=sys.stderr)
        return 1
    print(result.stdout, end="", flush=True)
    if result.returncode != 0:
        print(f"FAIL: Conductor exited {result.returncode}", file=sys.stderr)
        return 1
    paths = extract_log_paths(result.stdout)
    if len(paths) != 1:
        print("FAIL: Expected exactly one event log path from this invocation", file=sys.stderr)
        return 1
    ok, message = verify_events(Path(paths[0]))
    print(f"{'PASS' if ok else 'FAIL'}: {message}", file=sys.stderr)
    return 0 if ok else 1

if __name__ == "__main__":
    sys.exit(main())
