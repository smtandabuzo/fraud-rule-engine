#!/usr/bin/env python3
"""Read-only BrowserStack Test Management case inventory for a private CI artifact.

No third-party write operations; only GET requests to test-management.browserstack.com.
Never print credentials, raw API bodies, request headers, or error URLs.
"""
import argparse
import base64
from collections import Counter
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

HOST = "https://test-management.browserstack.com"
PROJECT_NAME = "Fraud Rule Engine"
CASE_PREFIX = re.compile(r"^(TC-0[5-9]-[A-Z0-9-]+|PW-[0-9]{3}|MC-[0-9]{3})\\b")
MAX_PAGES = 60

class BridgeError(Exception):
    pass

def get(path, username, key):
    if not path.startswith("/api/v2/") or "://" in path:
        raise BridgeError("Only read-only Test Management API paths are permitted")
    token = base64.b64encode(f"{username}:{key}".encode()).decode("ascii")
    req = Request(HOST + path, headers={
        "Authorization": "Basic " + token,
        "Accept": "application/json",
        "User-Agent": "FraudEngine-Spec16-ReadOnlyInventory/1.0",
    }, method="GET")
    try:
        with urlopen(req, timeout=25) as response:
            payload = json.load(response)
    except HTTPError as exc:
        # Do not print server body or URL; those can include account information.
        raise BridgeError(f"BrowserStack returned HTTP {exc.code}; check Test Management API access and credentials") from None
    except (URLError, TimeoutError) as exc:
        raise BridgeError(f"BrowserStack connection failed ({type(exc).__name__})") from None
    except (ValueError, UnicodeDecodeError):
        raise BridgeError("BrowserStack returned an invalid JSON response") from None
    if not isinstance(payload, dict) or payload.get("success") is False:
        raise BridgeError("BrowserStack returned an unsuccessful API response")
    return payload

def walk(path, key, username, response_key):
    items = []
    seen_pages = set()
    page = 1
    count = None
    while page:
        if page in seen_pages or len(seen_pages) >= MAX_PAGES:
            raise BridgeError("BrowserStack pagination exceeded safe limit or repeated a page")
        seen_pages.add(page)
        separator = "&" if "?" in path else "?"
        payload = get(f"{path}{separator}{urlencode({'p': page, 'page_size': 300})}", username, key)
        chunk = payload.get(response_key, [])
        if not isinstance(chunk, list):
            raise BridgeError("Unexpected API response: missing inventory array")
        items.extend(chunk)
        info = payload.get("info", {})
        if not isinstance(info, dict):
            raise BridgeError("Unexpected pagination metadata")
        count = info.get("count", count)
        nxt = info.get("next")
        page = int(nxt) if nxt not in (None, "", False) else 0
    if count is not None and int(count) != len(items):
        raise BridgeError("Inventory incomplete: returned case count differs from reported count")
    return items

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if os.getenv("CI") != "true" or os.getenv("GITHUB_ACTIONS") != "true":
        raise BridgeError("This inventory bridge requires ephemeral GitHub Actions CI")
    if args.output.name != "browserstack-case-inventory.json":
        raise BridgeError("Unexpected output name")
    username = os.getenv("BROWSERSTACK_USERNAME")
    key = os.getenv("BROWSERSTACK_ACCESS_KEY")
    if not username or not key:
        raise BridgeError("Configure BrowserStack Actions secrets; do not paste them in chat")

    projects = walk("/api/v2/projects", key, username, "projects")
    matches = [p for p in projects if PROJECT_NAME.lower() in str(p.get("name", "")).lower()]
    if len(matches) != 1:
        raise BridgeError(f"Expected one Fraud Rule Engine project, found {len(matches)}; no test cases queried")
    project = matches[0]
    identifier = str(project.get("identifier", ""))
    if not re.fullmatch(r"PR-[0-9]+", identifier):
        raise BridgeError("Project API identifier missing or invalid")
    raw_cases = walk(f"/api/v2/projects/{identifier}/test-cases?minify=true", key, username, "test_cases")
    cases = []
    for item in raw_cases:
        title = str(item.get("title") or item.get("name") or "").strip()
        m = CASE_PREFIX.match(title)
        if not m:
            continue
        cases.append({
            "source_id": m.group(1),
            "browserstack_id": str(item.get("identifier") or ""),
            "title": title[:300],
        })
    ids = [x["source_id"] for x in cases]
    duplicates = sorted(k for k, n in Counter(ids).items() if n > 1)
    result = {
        "source": "BrowserStack Test Management API — read-only GET",
        "checked_at_utc": datetime.now(timezone.utc).isoformat(),
        "project_name": str(project.get("name", ""))[:200],
        "project_identifier": identifier,
        "total_project_cases": len(raw_cases),
        "matched_github_cases": len(cases),
        "counts_by_spec": dict(sorted(Counter(x["source_id"].split("-")[1] for x in cases if x["source_id"].startswith("TC-")).items())),
        "browser_cases": sum(1 for x in cases if x["source_id"].startswith(("PW-", "MC-"))),
        "duplicate_source_ids": duplicates,
        "cases": sorted(cases, key=lambda x: (x["source_id"], x["browserstack_id"])),
        "note": "Read-only inventory; presence does not prove automated test execution, steps, or acceptance status.",
    }
    old_umask = os.umask(0o077)
    try:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(result, indent=2) + "\\n", encoding="utf-8")
        args.output.chmod(0o600)
    finally:
        os.umask(old_umask)
    print(f"Inventory complete: {len(raw_cases)} cases in project; {len(cases)} with stable GitHub IDs; {len(duplicates)} duplicate IDs.")
    print("Read-only verification only; no cases created or updated.")

if __name__ == "__main__":
    try:
        main()
    except BridgeError as exc:
        print(f"::error::{exc}", file=sys.stderr)
        sys.exit(1)
