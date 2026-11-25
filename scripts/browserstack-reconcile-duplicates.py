#!/usr/bin/env python3
"""Read-only reconciliation of the six BrowserStack Test Management PW pairs.

Calls GET only. Exports case fields and case-history counts to a one-day private
GitHub Actions artifact. Does not create, update, archive, or delete anything.
"""
import argparse
import json
import os
from pathlib import Path
import re
import runpy
import sys
from urllib.parse import urlencode

PAIRS = {
    "PW-003": ("TC-99", "TC-591"),
    "PW-004": ("TC-100", "TC-592"),
    "PW-005": ("TC-101", "TC-593"),
    "PW-006": ("TC-102", "TC-594"),
    "PW-007": ("TC-104", "TC-595"),
    "PW-010": ("TC-103", "TC-598"),
}
PROJECT = "PR-2"
base = f"/api/v2/projects/{PROJECT}/test-cases"

def safe_text(value, limit=2500):
    text = re.sub(r"\s+", " ", str(value or "")).strip()
    return text[:limit]

def linked_result_summary(get, username, key, case_id):
    """Enumerate actual test results across test runs, not case-edit history."""
    offset = 1
    visited = set()
    links = []
    while offset:
        if offset in visited or len(visited) >= 30:
            raise RuntimeError("TEST_RESULTS_PAGINATION_LOOP")
        visited.add(offset)
        path = f"{base}/{case_id}/results?{urlencode({'p': offset, 'page_size': 100})}"
        payload = get(path, username, key)
        # BrowserStack documents "test-results", but older account deployments
        # may expose its snake_case equivalent. Do not infer zero results from
        # an absent array: that would incorrectly authorize archiving.
        candidates = [name for name in ("test-results", "test_results")
                      if isinstance(payload.get(name), list)]
        if len(candidates) != 1:
            # Only fixed non-sensitive schema flags are emitted. No response
            # payload, arbitrary keys, account details, or credentials.
            info = payload.get("info")
            count_available = isinstance(info, dict) and isinstance(info.get("count"), int)
            response_flags = (
                f"hyphen={type(payload.get('test-results')).__name__},"
                f"underscore={type(payload.get('test_results')).__name__},"
                f"results={type(payload.get('results')).__name__},"
                f"info_count_present={count_available}"
            )
            raise RuntimeError(f"TEST_RESULTS_SCHEMA_UNRECOGNIZED({response_flags})")
        items = payload[candidates[0]]
        for item in items:
            run_id = str(item.get("test_run_id") or "")
            if not re.fullmatch(r"TR-[0-9]+", run_id):
                raise RuntimeError("TEST_RESULT_RUN_ID_MISSING_OR_INVALID")
            status = item.get("result_status") or {}
            links.append({
                "test_run_id": run_id,
                "status": safe_text(status.get("field_value") if isinstance(status, dict) else "", 80),
                "created_at_utc": safe_text(item.get("created_at"), 48),
            })
        info = payload.get("info") or {}
        if not isinstance(info, dict):
            raise RuntimeError("TEST_RESULTS_PAGE_INFO_INVALID")
        nxt = info.get("next")
        offset = int(nxt) if nxt not in (None, "", False) else 0
    return {"result_count": len(links), "runs": links}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    if not (os.getenv("CI") == "true" and os.getenv("GITHUB_ACTIONS") == "true"):
        raise RuntimeError("Read-only CI bridge requires GitHub Actions")
    if args.output.name != "browserstack-duplicate-reconciliation.json":
        raise RuntimeError("Unexpected artifact name")
    username = os.getenv("BROWSERSTACK_USERNAME")
    key = os.getenv("BROWSERSTACK_ACCESS_KEY")
    if not username or not key:
        raise RuntimeError("Actions secrets missing")
    bridge = runpy.run_path("scripts/browserstack-testmanagement-inventory.py")
    get = bridge["get"]

    identifiers = [id for pair in PAIRS.values() for id in pair]
    query = urlencode({"id": ",".join(identifiers), "page_size": 100})
    payload = get(f"{base}?{query}", username, key)
    found = {str(c.get("identifier")): c for c in payload.get("test_cases", [])}
    if len(found) != len(identifiers):
        raise RuntimeError("CASE_DETAIL_INCOMPLETE")

    rows = []
    for logical_id, (canonical, imported) in PAIRS.items():
        for kind, identifier in (("canonical_automated", canonical), ("imported_reference", imported)):
            case = found[identifier]
            history = get(f"{base}/{identifier}/history", username, key)
            try:
                result_links = linked_result_summary(get, username, key, identifier)
            except RuntimeError as exc:
                # Only our fixed, non-sensitive failure codes are printed; never API response bodies.
                raise RuntimeError(f"{exc} (case={identifier})") from None
            steps = case.get("steps") or []
            rows.append({
                "logical_id": logical_id,
                "role": kind,
                "browserstack_id": identifier,
                "title": safe_text(case.get("title"), 400),
                "automation_status": safe_text(case.get("automation_status"), 100),
                "template": safe_text(case.get("template"), 100),
                "folder_id": case.get("folder_id"),
                "status": safe_text(case.get("status"), 100),
                "description": safe_text(case.get("description")),
                "preconditions": safe_text(case.get("preconditions")),
                "steps": [
                    {"step": safe_text(x.get("step"), 1200),
                     "expected": safe_text(x.get("result"), 1200)}
                    for x in steps if isinstance(x, dict)
                ],
                "history_count": history.get("info", {}).get("count"),
                "linked_test_results": result_links,
                "has_attachments": bool(case.get("attachments")),
            })
    result = {
        "project": PROJECT,
        "scope": "read-only six-pair duplicate content, version history and actual test-run results",
        "cases": rows,
        "note": "Actual Test Results API links are distinct from case version history; no changes made."
    }
    old = os.umask(0o077)
    try:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n")
        args.output.chmod(0o600)
    finally:
        os.umask(old)
    print("PASS: read-only case content, version history and Test Results inspected for 12 BrowserStack cases.")
    print("No archive, update, delete, or automated test execution performed.")

if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Never print API URLs, credentials or raw response data.
        print(f"::error::Duplicate reconciliation read failed ({str(error) if type(error) is RuntimeError else type(error).__name__})", file=sys.stderr)
        raise SystemExit(1)
