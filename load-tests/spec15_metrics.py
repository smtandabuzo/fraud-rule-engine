#!/usr/bin/env python3
"""Read-only sampling of aggregate Prometheus metrics for isolated ATM tests.

No label sets, request bodies, identifiers or credentials are exported. Only
numeric aggregates are written to a CSV in the disposable CI job.
"""
import argparse
import csv
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import time
import urllib.parse
import urllib.request

from atm_safety import validate_isolated_target

PROM = "http://127.0.0.1:9090"
METRICS = {
    "fraud_service_up": 'up{job="fraud-service"}',
    "process_cpu_fraction": 'max(process_cpu_usage{job="fraud-service"})',
    "jvm_heap_bytes": 'sum(jvm_memory_used_bytes{job="fraud-service",area="heap"})',
    "hikari_active": 'sum(hikaricp_connections_active{job="fraud-service"})',
    "hikari_pending": 'sum(hikaricp_connections_pending{job="fraud-service"})',
    "preflight_approved_total": 'sum(atm_fraud_preflight_total{job="fraud-service",verdict="APPROVED"})',
    "preflight_blocked_total": 'sum(atm_fraud_preflight_total{job="fraud-service",verdict="BLOCKED"})',
}


def query_scalar(expression: str) -> str:
    url = PROM + "/api/v1/query?" + urllib.parse.urlencode({"query": expression})
    with urllib.request.urlopen(url, timeout=3) as response:
        result = json.load(response)
    if result.get("status") != "success":
        return ""
    points = result.get("data", {}).get("result", [])
    if len(points) != 1:
        return ""
    value = points[0].get("value", [])
    return str(float(value[1])) if len(value) == 2 else ""


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--seconds", type=int, default=145)
    p.add_argument("--interval", type=int, default=10)
    args = p.parse_args()
    validate_isolated_target("http://127.0.0.1:8080", dict(os.environ))
    if args.seconds < 1 or args.seconds > 600 or args.interval < 1 or args.interval > 30:
        print("FAIL: bounded monitoring duration/interval required")
        return 1
    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=["utc_time", *METRICS])
        writer.writeheader()
        for iteration in range(0, args.seconds, args.interval):
            row = {"utc_time": datetime.now(timezone.utc).isoformat()}
            for key, expr in METRICS.items():
                try:
                    row[key] = query_scalar(expr)
                except (OSError, ValueError, KeyError, json.JSONDecodeError):
                    row[key] = ""
            writer.writerow(row)
            handle.flush()
            time.sleep(min(args.interval, args.seconds - iteration))
    print("PASS: wrote bounded numeric Prometheus snapshot samples")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
