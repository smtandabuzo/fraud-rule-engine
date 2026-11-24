#!/usr/bin/env python3
"""Evaluate Locust CSV against provisional Spec 15 assessor-demo gates.

Rates are authenticated ATM *preflight HTTP requests*, not ISO TPS. No secrets,
transaction identifiers, raw responses or customer data are read or emitted.
"""
import argparse
import csv
import math
from pathlib import Path


def evaluate(stats_path: Path, *, min_requests: int, min_rps: float,
             max_p95: float, max_p99: float, max_failure_percent: float) -> tuple[bool, str]:
    with stats_path.open(newline="", encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle))
    total = next((row for row in rows if row.get("Name") == "Aggregated"), None)
    if total is None:
        return False, "missing Locust Aggregated statistics"
    try:
        requests = int(total["Request Count"])
        failures = int(total["Failure Count"])
        rps = float(total["Requests/s"])
        p95 = float(total["95%"])
        p99 = float(total["99%"])
    except (KeyError, TypeError, ValueError):
        return False, "invalid aggregate statistics"
    if (requests <= 0 or failures < 0 or failures > requests
            or not all(math.isfinite(value) for value in (rps, p95, p99))
            or rps < 0 or p95 <= 0 or p99 <= 0):
        return False, "invalid aggregate request/failure/latency values"
    by_name = {row.get("Name"): row for row in rows}
    approved = by_name.get("ATM preflight [synthetic ZA APPROVED]")
    blocked = by_name.get("ATM preflight [synthetic NG BLOCKED]")
    if not approved or not blocked:
        return False, "missing approved or blocked ATM workload"
    try:
        approved_count = int(approved["Request Count"])
        blocked_count = int(blocked["Request Count"])
    except (KeyError, TypeError, ValueError):
        return False, "invalid workload request counts"
    if approved_count + blocked_count != requests or blocked_count <= 0 or approved_count <= 0:
        return False, "workload counts do not match aggregate"
    blocked_fraction = blocked_count / requests
    if not 0.10 <= blocked_fraction <= 0.30:
        return False, "approved/blocked workload mix outside 80/20 tolerance"
    failure_percent = failures * 100.0 / requests
    reasons = []
    if requests < min_requests:
        reasons.append("insufficient measured requests")
    if rps < min_rps:
        reasons.append("throughput below provisional minimum")
    if p95 > max_p95:
        reasons.append("p95 exceeded provisional limit")
    if p99 > max_p99:
        reasons.append("p99 exceeded provisional limit")
    if failure_percent > max_failure_percent:
        reasons.append("failure rate exceeded provisional limit")
    status = "PASS" if not reasons else "FAIL"
    result = (f"{status} ATM-PREFLIGHT: requests={requests}, completed_rps={rps:.2f}, "
              f"failed={failures} ({failure_percent:.2f}%), "
              f"p95_ms={p95:.1f}, p99_ms={p99:.1f}")
    if reasons:
        result += "; " + "; ".join(reasons)
    return not reasons, result


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("--stats", type=Path, required=True)
    p.add_argument("--min-requests", type=int, default=200)
    p.add_argument("--min-rps", type=float, default=5.0)
    p.add_argument("--max-p95-ms", type=float, default=750.0)
    p.add_argument("--max-p99-ms", type=float, default=1500.0)
    p.add_argument("--max-failure-percent", type=float, default=1.0)
    args = p.parse_args()
    try:
        passed, message = evaluate(args.stats, min_requests=args.min_requests,
                                   min_rps=args.min_rps, max_p95=args.max_p95_ms,
                                   max_p99=args.max_p99_ms,
                                   max_failure_percent=args.max_failure_percent)
    except (OSError, csv.Error):
        print("FAIL: unable to load Locust aggregate CSV")
        return 1
    print(message)
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
