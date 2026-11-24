#!/usr/bin/env python3
"""Summarize numeric Spec 15 latency samples without inventing unavailable data.

Server counters cover all synthetic requests in the monitoring interval,
including bounded paired probes. They are *not* identical cohorts and their
mean differences must never be labeled exact gateway overhead. Locust CSV
remains authoritative for client-facing latency acceptance.
"""
import argparse
import csv
import json
import math
from pathlib import Path

SUMMARIES = {
    "gateway_http": ("gateway_http_count", "gateway_http_sum_seconds"),
    "fraud_http": ("fraud_http_count", "fraud_http_sum_seconds"),
    "fraud_rule_evaluation": ("fraud_preflight_count", "fraud_preflight_sum_seconds"),
    "fraud_auth_database": ("fraud_auth_db_count", "fraud_auth_db_sum_seconds"),
    "fraud_auth_password_verify": ("fraud_auth_verify_count", "fraud_auth_verify_sum_seconds"),
    "fraud_auth_total": ("fraud_auth_total_count", "fraud_auth_total_sum_seconds"),
}
RESOURCES = (
    "gateway_process_cpu_fraction", "fraud_process_cpu_fraction",
    "gateway_heap_mib", "fraud_heap_mib",
    "gateway_live_threads", "fraud_live_threads",
    "fraud_hikari_active", "fraud_hikari_pending",
    "gateway_netty_pending", "gateway_netty_active",
    "host_load1",
)
HISTOGRAMS = (
    "gateway_http_p50_estimate_ms", "gateway_http_p95_estimate_ms",
    "fraud_preflight_p50_estimate_ms", "fraud_preflight_p95_estimate_ms",
)


def finite_value(row: dict, field: str):
    try:
        result = float(row.get(field, ""))
        return result if math.isfinite(result) else None
    except (ValueError, TypeError):
        return None


def summarize(rows: list[dict]) -> dict:
    result: dict = {
        "schema": "spec15-latency-attribution-v1",
        "sample_count": len(rows),
        "warning": (
            "Different cumulative server metrics include additional bounded synthetic probes. "
            "Do not subtract their means to claim exact gateway overhead. "
            "Histogram bounds are approximate cumulative samples, not Locust p95. "
            "Empty/missing values mean NOT_MEASURED, never zero."
        ),
    }
    for name, (count_key, seconds_key) in SUMMARIES.items():
        points = []
        for row in rows:
            n = finite_value(row, count_key)
            elapsed = finite_value(row, seconds_key)
            if n is not None and elapsed is not None:
                points.append((n, elapsed))
        if len(points) < 2 or points[-1][0] <= points[0][0]:
            result[name] = {"status": "NOT_MEASURED"}
            continue
        count = points[-1][0] - points[0][0]
        seconds = points[-1][1] - points[0][1]
        if count <= 0 or seconds < 0:
            result[name] = {"status": "INVALID"}
        else:
            result[name] = {
                "status": "MEASURED",
                "completed_requests_delta": round(count, 1),
                "mean_server_ms": round(1000 * seconds / count, 2),
            }
    for name in RESOURCES:
        values = [finite_value(row, name) for row in rows]
        values = [v for v in values if v is not None]
        result[name] = {"status": "MEASURED", "peak": round(max(values), 3)} if values else {
            "status": "NOT_MEASURED"
        }
    for name in HISTOGRAMS:
        values = [finite_value(row, name) for row in rows]
        values = [v for v in values if v is not None]
        result[name] = {"status": "MEASURED", "latest_cumulative_upper_bound_ms": values[-1]} if values else {
            "status": "NOT_MEASURED"
        }
    return result


def paired_latency_distribution(rows: list[dict]) -> dict:
    """Compare successful fixture pairs, not all Locust traffic."""
    gateway, direct, diffs = [], [], []
    for row in rows:
        if (row.get("gateway_status") != "200" or row.get("direct_status") != "200"
                or row.get("gateway_outcome") != "contract_ok"
                or row.get("direct_outcome") != "contract_ok"):
            continue
        g = finite_value(row, "gateway_ms")
        d = finite_value(row, "direct_ms")
        if g is not None and d is not None and g >= 0 and d >= 0:
            gateway.append(g)
            direct.append(d)
            diffs.append(g - d)
    if not gateway:
        return {"status": "NOT_MEASURED", "successful_pairs": 0}
    def quantile(values: list[float], fraction: float):
        ordered = sorted(values)
        index = max(0, math.ceil(fraction * len(ordered)) - 1)
        return round(ordered[index], 2)
    return {
        "status": "MEASURED",
        "successful_pairs": len(gateway),
        "gateway_p50_ms": quantile(gateway, .5),
        "gateway_p95_ms": quantile(gateway, .95),
        "direct_p50_ms": quantile(direct, .5),
        "direct_p95_ms": quantile(direct, .95),
        "paired_elapsed_delta_p50_ms": quantile(diffs, .5),
        "paired_elapsed_delta_p95_ms": quantile(diffs, .95),
        "warning": "Sequential bounded synthetic pairs, not identical simultaneous requests or full-load Locust latency distribution",
    }


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("--samples", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--paired", type=Path)
    args = p.parse_args()
    try:
        with args.samples.open(encoding="utf-8", newline="") as handle:
            result = summarize(list(csv.DictReader(handle)))
        if args.paired and args.paired.exists():
            with args.paired.open(encoding="utf-8", newline="") as handle:
                result["paired"] = paired_latency_distribution(list(csv.DictReader(handle)))
        else:
            result["paired"] = {"status": "NOT_MEASURED"}
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(json.dumps(result, sort_keys=True, indent=2) + "\n", encoding="utf-8")
        print("DIAGNOSTIC: latency attribution summary saved; numerical metrics unavailable when absent")
        return 0
    except (OSError, csv.Error, ValueError) as exc:
        print("DIAGNOSTIC: latency attribution unavailable (" + type(exc).__name__ + ")")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
