#!/usr/bin/env python3
"""Bounded, privacy-safe gateway diagnosis after Spec 15 Locust workload.

Reads only local synthetic lab Actuator/Prometheus endpoints. Does not print
raw log lines, request headers, identities, labels with arbitrary values, or
response payloads. This is diagnostic evidence, NOT performance acceptance.
"""
import argparse
import json
import re
import urllib.error
import urllib.request
from pathlib import Path

from atm_safety import validate_isolated_target

BASE = "http://127.0.0.1:8080"
ALLOWED_METRICS = (
    "resilience4j_circuitbreaker_state",
    "resilience4j_circuitbreaker_calls_seconds_count",
    "resilience4j_circuitbreaker_buffered_calls",
    "resilience4j_circuitbreaker_failure_rate",
    "http_server_requests_seconds_count",
)
STATUSES = ("200", "401", "403", "429", "500", "502", "503", "504")
STATES = ("closed", "open", "half_open", "disabled", "forced_open", "metrics_only")
SAFE_VALUE = re.compile(r"^-?(?:\d+(?:\.\d+)?|\.\d+)(?:[eE][+-]?\d+)?$")


def read_health() -> str:
    with urllib.request.urlopen(BASE + "/actuator/health", timeout=3) as response:
        data = json.load(response)
    return "UP" if data.get("status") == "UP" else "NOT_UP"


def parse_gateway_metrics(lines: list[str]) -> dict[str, float]:
    """Reduce untrusted exposition to known metric names and safe enumerations."""
    values: dict[str, float] = {}
    for line in lines:
        if not line or line.startswith("#"):
            continue
        # Discard any arbitrary label text: parse known-safe status/state tokens only.
        for metric in ALLOWED_METRICS:
            if not (line.startswith(metric + "{") or line.startswith(metric + " ")):
                continue
            if metric.startswith("resilience4j") and 'name="fraud-service"' not in line:
                # Never combine separate breaker instances into one result.
                continue
            numeric = line.rsplit(" ", 1)[-1].strip()
            if not SAFE_VALUE.fullmatch(numeric):
                continue
            parts = [metric]
            if metric.startswith("resilience4j"):
                found = re.search(r'\bstate="([^"]+)"', line)
                if found and found.group(1) in STATES:
                    parts.append("state_" + found.group(1))
                elif metric == "resilience4j_circuitbreaker_state":
                    continue
            if metric == "http_server_requests_seconds_count":
                found = re.search(r'\bstatus="([0-9]{3})"', line)
                if not found or found.group(1) not in STATUSES:
                    continue
                parts.append("status_" + found.group(1))
            key = "__".join(parts)
            values[key] = values.get(key, 0.0) + float(numeric)
    return values


def read_gateway_metrics() -> dict[str, float]:
    with urllib.request.urlopen(BASE + "/actuator/prometheus", timeout=5) as response:
        content = response.read(2_000_000).decode("utf-8", errors="replace")
    return parse_gateway_metrics(content.splitlines())


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    validate_isolated_target(BASE)
    output: dict = {"schema": "spec15-gateway-diagnostics-v1"}
    try:
        output["gateway_health"] = read_health()
    except (OSError, ValueError, KeyError):
        output["gateway_health"] = "UNREACHABLE"
    try:
        output["metrics"] = read_gateway_metrics()
    except (OSError, ValueError, KeyError):
        output["metrics_unavailable"] = True
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(output, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print("DIAGNOSTIC: gateway health=" + output["gateway_health"] +
          "; safe metric families=" + str(len(output.get("metrics", {}))) +
          "; detailed numeric snapshot saved to artifact")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
