#!/usr/bin/env python3
"""Fail closed if the recorded live resource evidence is missing.

This validates evidence completeness and scrape health, NOT hardware capacity.
Only aggregated numerical Prometheus samples are used, never identifiers.
"""
import argparse
import csv
import math
from pathlib import Path


def verify_resource_samples(path: Path) -> tuple[bool, str]:
    with path.open(newline="", encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle))
    if len(rows) < 5:
        return False, "insufficient Prometheus monitoring samples"

    def values(field: str) -> list[float]:
        out = []
        for row in rows:
            value = row.get(field, "")
            if value:
                try:
                    number = float(value)
                except ValueError:
                    continue
                if math.isfinite(number):
                    out.append(number)
        return out

    up = values("fraud_service_up")
    cpu = values("process_cpu_fraction")
    heap = values("jvm_heap_bytes")
    approved = values("preflight_approved_total")
    blocked = values("preflight_blocked_total")
    if len(up) < 5 or any(v != 1 for v in up):
        return False, "fraud-service scrape absent or unhealthy during sampled test"
    if not cpu or not heap or any(v < 0 for v in cpu) or any(v <= 0 for v in heap):
        return False, "CPU or JVM heap resource evidence missing/invalid"
    if len(approved) < 2 or len(blocked) < 2 or approved[-1] <= approved[0] or blocked[-1] <= blocked[0]:
        return False, "APPROVED/BLOCKED preflight counters did not both increase"
    return True, (f"PASS MONITOR: samples={len(rows)}, up_samples={len(up)}, "
                  f"cpu_peak_fraction={max(cpu):.3f}, "
                  f"heap_peak_mib={max(heap) / 1048576:.1f}, "
                  f"approved_delta={approved[-1]-approved[0]:.0f}, "
                  f"blocked_delta={blocked[-1]-blocked[0]:.0f}")


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("--resources", type=Path, required=True)
    a = p.parse_args()
    try:
        passed, message = verify_resource_samples(a.resources)
    except (OSError, csv.Error):
        passed, message = False, "unreadable Prometheus monitoring CSV"
    print(message if passed else "FAIL MONITOR: " + message)
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
