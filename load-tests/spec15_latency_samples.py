#!/usr/bin/env python3
"""Read-only Spec 15 latency attribution, disposable CI runner ONLY.

Samples gateway and direct fraud-service Actuator Prometheus aggregates at
bounded intervals. Emits numbers and *fixed* metric names; no dynamic label
values, raw responses, secrets, paths, correlation IDs, or customer data.
Cumulative averages are diagnostic, not substitutes for Locust percentiles.
"""
import argparse
import csv
from datetime import datetime, timezone
import json
import math
import os
from pathlib import Path
import re
import signal
import time
import urllib.error
import urllib.request

from atm_safety import validate_isolated_target

GATEWAY = "http://127.0.0.1:8080/actuator/prometheus"
FRAUD = "http://127.0.0.1:18081/actuator/prometheus"
METRICS = {
    "process_cpu_usage", "process_cpu_time_seconds_total",
    "jvm_memory_used_bytes", "jvm_threads_live_threads",
    "hikaricp_connections_active", "hikaricp_connections_pending",
    "http_server_requests_seconds_count", "http_server_requests_seconds_sum",
    "atm_fraud_preflight_duration_seconds_count", "atm_fraud_preflight_duration_seconds_sum",
    "reactor_netty_connection_provider_pending_connections",
    "reactor_netty_connection_provider_active_connections",
    "reactor_netty_connection_provider_idle_connections",
    "atm_fraud_preflight_duration_seconds_bucket",
    "http_server_requests_seconds_bucket",
    "fraud_auth_api_key_db_duration_seconds_count",
    "fraud_auth_api_key_db_duration_seconds_sum",
    "fraud_auth_api_key_verify_duration_seconds_count",
    "fraud_auth_api_key_verify_duration_seconds_sum",
    "fraud_auth_api_key_total_duration_seconds_count",
    "fraud_auth_api_key_total_duration_seconds_sum",
}
METRIC_LINE = re.compile(
    r"^(?P<name>[a-zA-Z_:][a-zA-Z0-9_:]*)(?:\{(?P<labels>[^\r\n]*)\})?\s+"
    r"(?P<value>[-+]?(?:\d+(?:\.\d+)?|\.\d+)(?:[eE][-+]?\d+)?)"
    r"(?:\s|$)"
)
SAFE_LABEL = re.compile(r'(?:^|,)\s*(?P<key>area|status|uri|le)="(?P<value>[^"]{0,120})"')
stop = False

FIELDS = [
    "utc_time", "stage", "host_load1", "host_logical_cpus",
    "gateway_sample_ok", "fraud_sample_ok",
    "gateway_process_cpu_fraction", "fraud_process_cpu_fraction",
    "gateway_cpu_seconds", "fraud_cpu_seconds",
    "gateway_heap_mib", "fraud_heap_mib",
    "gateway_live_threads", "fraud_live_threads",
    "gateway_http_count", "gateway_http_sum_seconds",
    "fraud_http_count", "fraud_http_sum_seconds",
    "fraud_preflight_count", "fraud_preflight_sum_seconds",
    "fraud_auth_db_count", "fraud_auth_db_sum_seconds",
    "fraud_auth_verify_count", "fraud_auth_verify_sum_seconds",
    "fraud_auth_total_count", "fraud_auth_total_sum_seconds",
    "fraud_hikari_active", "fraud_hikari_pending",
    "gateway_netty_pending", "gateway_netty_active", "gateway_netty_idle",
    "gateway_http_p50_estimate_ms", "gateway_http_p95_estimate_ms",
    "fraud_preflight_p50_estimate_ms", "fraud_preflight_p95_estimate_ms",
]


def parse_series(exposition: str) -> dict:
    """Reject arbitrary names and never persist or echo raw label values."""
    result = {}
    buckets = {}
    for line in exposition.splitlines():
        match = METRIC_LINE.match(line)
        if not match or match["name"] not in METRICS:
            continue
        try:
            value = float(match["value"])
        except ValueError:
            continue
        if not math.isfinite(value):
            continue
        labels = {x["key"]: x["value"] for x in SAFE_LABEL.finditer(match["labels"] or "")}
        name = match["name"]
        if name == "jvm_memory_used_bytes" and labels.get("area") != "heap":
            continue
        if name.endswith("_bucket"):
            bound = labels.get("le")
            if not bound:
                continue
            try:
                upper = float(bound)
            except ValueError:
                continue
            if not (0 <= upper < 1e8):
                continue
            if name.startswith("http_server_requests_") and (
                labels.get("uri") != "/api/v2/atm/assessments" or labels.get("status") != "200"
            ):
                continue
            buckets.setdefault(name, {})[upper] = buckets.setdefault(name, {}).get(upper, 0.0) + value
            continue
        if name.startswith("http_server_requests_"):
            # Exact fixture endpoint if normalized; exclude health and actuator.
            # If URI tagging is absent, we explicitly mark the HTTP metric missing.
            if labels.get("uri") != "/api/v2/atm/assessments" or labels.get("status") != "200":
                continue
        result[name] = result.get(name, 0.0) + value
    for name, bounds in buckets.items():
        # Buckets are cumulative; the recorded p95 is an upper-bound estimate
        # on the *cumulative* histogram at this point, NOT per-stage Locust p95.
        total = result.get(name.replace("_bucket", "_count"), 0.0)
        if total <= 0:
            continue
        for label, quantile in (("p50", 0.50), ("p95", 0.95)):
            eligible = sorted(k for k, v in bounds.items() if v >= total * quantile)
            if eligible:
                result[name + "_" + label + "_bound_seconds"] = eligible[0]
    return result


def read_metrics(url: str) -> tuple[bool, dict]:
    try:
        with urllib.request.urlopen(url, timeout=3) as response:
            data = response.read(3_000_000).decode("utf-8", "replace")
        return True, parse_series(data)
    except (OSError, ValueError):
        return False, {}


def safe_load() -> str:
    try:
        value = os.getloadavg()[0]
        return str(round(value, 3)) if math.isfinite(value) else ""
    except (AttributeError, OSError):
        return ""


def build_row(gateway: dict, fraud: dict, gateway_ok: bool, fraud_ok: bool,
              stage: str, timestamp: str) -> dict:
    def val(src: dict, name: str, multiplier: float = 1.0):
        raw = src.get(name)
        return round(raw * multiplier, 5) if raw is not None else ""
    return {
        "utc_time": timestamp, "stage": stage,
        "host_load1": safe_load(), "host_logical_cpus": os.cpu_count() or "",
        "gateway_sample_ok": int(gateway_ok), "fraud_sample_ok": int(fraud_ok),
        "gateway_process_cpu_fraction": val(gateway, "process_cpu_usage"),
        "fraud_process_cpu_fraction": val(fraud, "process_cpu_usage"),
        "gateway_cpu_seconds": val(gateway, "process_cpu_time_seconds_total"),
        "fraud_cpu_seconds": val(fraud, "process_cpu_time_seconds_total"),
        "gateway_heap_mib": val(gateway, "jvm_memory_used_bytes", 1 / 1048576),
        "fraud_heap_mib": val(fraud, "jvm_memory_used_bytes", 1 / 1048576),
        "gateway_live_threads": val(gateway, "jvm_threads_live_threads"),
        "fraud_live_threads": val(fraud, "jvm_threads_live_threads"),
        "gateway_http_count": val(gateway, "http_server_requests_seconds_count"),
        "gateway_http_sum_seconds": val(gateway, "http_server_requests_seconds_sum"),
        "fraud_http_count": val(fraud, "http_server_requests_seconds_count"),
        "fraud_http_sum_seconds": val(fraud, "http_server_requests_seconds_sum"),
        "fraud_preflight_count": val(fraud, "atm_fraud_preflight_duration_seconds_count"),
        "fraud_preflight_sum_seconds": val(fraud, "atm_fraud_preflight_duration_seconds_sum"),
        "fraud_auth_db_count": val(fraud, "fraud_auth_api_key_db_duration_seconds_count"),
        "fraud_auth_db_sum_seconds": val(fraud, "fraud_auth_api_key_db_duration_seconds_sum"),
        "fraud_auth_verify_count": val(fraud, "fraud_auth_api_key_verify_duration_seconds_count"),
        "fraud_auth_verify_sum_seconds": val(fraud, "fraud_auth_api_key_verify_duration_seconds_sum"),
        "fraud_auth_total_count": val(fraud, "fraud_auth_api_key_total_duration_seconds_count"),
        "fraud_auth_total_sum_seconds": val(fraud, "fraud_auth_api_key_total_duration_seconds_sum"),
        "fraud_hikari_active": val(fraud, "hikaricp_connections_active"),
        "fraud_hikari_pending": val(fraud, "hikaricp_connections_pending"),
        "gateway_netty_pending": val(gateway, "reactor_netty_connection_provider_pending_connections"),
        "gateway_netty_active": val(gateway, "reactor_netty_connection_provider_active_connections"),
        "gateway_netty_idle": val(gateway, "reactor_netty_connection_provider_idle_connections"),
        "gateway_http_p50_estimate_ms": val(gateway, "http_server_requests_seconds_bucket_p50_bound_seconds", 1000),
        "gateway_http_p95_estimate_ms": val(gateway, "http_server_requests_seconds_bucket_p95_bound_seconds", 1000),
        "fraud_preflight_p50_estimate_ms": val(fraud, "atm_fraud_preflight_duration_seconds_bucket_p50_bound_seconds", 1000),
        "fraud_preflight_p95_estimate_ms": val(fraud, "atm_fraud_preflight_duration_seconds_bucket_p95_bound_seconds", 1000),
    }


def capture(out: Path, seconds: int, interval: int) -> None:
    validate_isolated_target("http://127.0.0.1:8080")
    if not 1 <= seconds <= 200 or not 2 <= interval <= 20:
        raise ValueError("sampling duration/interval out of bounds")
    out.parent.mkdir(parents=True, exist_ok=True)
    stage = "steady_10_user"
    began = time.monotonic()
    with out.open("w", encoding="utf-8", newline="") as file:
        writer = csv.DictWriter(file, fieldnames=FIELDS)
        writer.writeheader()
        while not stop and time.monotonic() - began < seconds:
            stamp = datetime.now(timezone.utc).isoformat()
            gateway_ok, gateway = read_metrics(GATEWAY)
            fraud_ok, fraud = read_metrics(FRAUD)
            writer.writerow(build_row(gateway, fraud, gateway_ok, fraud_ok, stage, stamp))
            file.flush()
            elapsed = time.monotonic() - began
            if elapsed < seconds:
                time.sleep(min(interval, seconds - elapsed))
    print("DIAGNOSTIC: wrote numeric gateway/fraud latency and queueing samples, with missing metrics marked blank")


def main() -> None:
    global stop
    p = argparse.ArgumentParser()
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--seconds", type=int, default=125)
    p.add_argument("--interval", type=int, default=5)
    args = p.parse_args()

    def stop_sampling(*_args):
        global stop
        stop = True

    signal.signal(signal.SIGINT, stop_sampling)
    signal.signal(signal.SIGTERM, stop_sampling)
    capture(args.out, args.seconds, args.interval)


if __name__ == "__main__":
    main()
