#!/usr/bin/env python3
"""Spec 15: bounded CI-only gateway vs direct fraud-service diagnostics.

Samples transition state and error classifications without outputting raw
responses, exception messages, credentials, dynamic labels or customer data.
A direct route exists ONLY via docker-compose.spec15-diagnostics.yml on an
empty disposable GitHub-hosted CI runner. Diagnostic traffic is <= 4 probes
per 10 seconds. Never use with an existing assessor database.
"""
from __future__ import annotations

import argparse
import csv
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import secrets
import signal
import time
import urllib.error
import urllib.request

from atm_safety import validate_isolated_target
from atm_locustfile import synthetic_payload

GATEWAY = "http://127.0.0.1:8080"
DIRECT = "http://127.0.0.1:18081"
PATH = "/api/v2/atm/assessments"
SAFE_STATES = frozenset({"CLOSED", "OPEN", "HALF_OPEN", "FORCED_OPEN", "DISABLED", "METRICS_ONLY"})
SAFE_EVENTS = frozenset({"STATE_TRANSITION", "ERROR", "SUCCESS", "NOT_PERMITTED", "IGNORED_ERROR", "RESET"})
SAFE_KINDS = frozenset({"successful", "failed", "not_permitted", "ignored", "success", "error"})
SAFE_CODES = frozenset({200, 400, 401, 403, 404, 429, 500, 502, 503, 504})
CB_RE = re.compile(r'^resilience4j_circuitbreaker_(?P<metric>[a-z_]+)\{(?P<labels>[^\r\n]*)\} (?P<value>[-+0-9.eE]+)(?:\s|$)')
STATE_RE = re.compile(r'\bstate="([a-z_]+)"')
KIND_RE = re.compile(r'\bkind="([a-z_]+)"')
stop = False


def now() -> str:
    return datetime.now(timezone.utc).isoformat()


def get_json(url: str, timeout: float = 2.5) -> dict:
    with urllib.request.urlopen(url, timeout=timeout) as response:
        return json.load(response)


def get_text(url: str, timeout: float = 2.5) -> str:
    with urllib.request.urlopen(url, timeout=timeout) as response:
        return response.read(1_500_000).decode("utf-8", "replace")


def classify_exception(exc: Exception) -> str:
    if isinstance(exc, TimeoutError):
        return "timeout"
    if isinstance(exc, urllib.error.HTTPError):
        return "upstream_http_error"
    if isinstance(exc, (ConnectionError, ConnectionResetError)):
        return "connection_error"
    if isinstance(exc, urllib.error.URLError):
        reason = exc.reason
        return "timeout" if isinstance(reason, TimeoutError) else "transport_error"
    return "other_transport_error"


def extract_breaker_metrics(text: str) -> dict:
    """Only the named fraud-service breaker; never emit arbitrary labels."""
    result: dict = {"state": "UNKNOWN", "counts": {}, "failure_rate": None}
    states = {}
    for line in text.splitlines():
        match = CB_RE.match(line)
        if not match or 'name="fraud-service"' not in match["labels"]:
            continue
        try:
            value = float(match["value"])
        except ValueError:
            continue
        if not (0 <= value < 1e12):
            continue
        metric = match["metric"]
        if metric == "state":
            state = STATE_RE.search(match["labels"])
            if state and state[1].upper() in SAFE_STATES:
                states[state[1].upper()] = value
        elif metric == "failure_rate":
            result["failure_rate"] = value
        elif metric in ("calls_seconds_count", "calls_total"):
            kind = KIND_RE.search(match["labels"])
            if kind and kind[1] in SAFE_KINDS:
                result["counts"][kind[1]] = result["counts"].get(kind[1], 0.0) + value
    active = [state for state, value in states.items() if value == 1]
    if len(active) == 1:
        result["state"] = active[0]
    return result


def probe(base: str, country: str, key: str) -> dict:
    """One identical synthetic fixture across the two paths; no raw payload saved."""
    correlation = secrets.token_hex(16)
    body = json.dumps(synthetic_payload(country)).encode("utf-8")
    request = urllib.request.Request(
        base + PATH,
        data=body,
        method="POST",
        headers={
            "X-API-Key": key,
            "X-Correlation-ID": correlation,
            # Mirrors trusted gateway's internal signal, only in the disposable lab.
            "X-Gateway-Source": "api-gateway",
            "Content-Type": "application/json",
        },
    )
    start = time.monotonic()
    response_status = None
    outcome = "unverified"
    try:
        with urllib.request.urlopen(request, timeout=4) as response:
            response_status = response.status
            if response.status == 200:
                raw = response.read(16384)
                parsed = json.loads(raw)
                expected = "APPROVED" if country == "ZA" else "BLOCKED"
                outcome = ("contract_ok" if parsed.get("policyVersion") == "ATM-V1"
                           and parsed.get("verdict") == expected
                           and isinstance(parsed.get("ruleResults"), list)
                           else "contract_mismatch")
            else:
                outcome = "other_http"
    except urllib.error.HTTPError as error:
        response_status = error.code
        outcome = "http_5xx" if 500 <= error.code <= 599 else "http_non_5xx"
        error.close()
    except (OSError, ValueError, json.JSONDecodeError) as error:
        outcome = classify_exception(error)
    return {
        "status": response_status if response_status in SAFE_CODES else "other",
        "outcome": outcome,
        "elapsed_ms": round((time.monotonic() - start) * 1000, 1),
    }


def sanitized_events(data: dict) -> list[dict]:
    """Actuator event-ring snapshot (if exposed), stripping exception text."""
    raw = data.get("circuitBreakerEvents")
    if not isinstance(raw, list):
        return []
    clean = []
    for event in raw[:100]:
        if not isinstance(event, dict) or event.get("circuitBreakerName") != "fraud-service":
            continue
        event_type = event.get("type")
        if event_type not in SAFE_EVENTS:
            continue
        item = {"kind": event_type}
        timestamp = event.get("creationTime")
        if isinstance(timestamp, str) and len(timestamp) <= 40:
            try:
                item["timestamp"] = datetime.fromisoformat(
                    timestamp.replace("Z", "+00:00")
                ).isoformat()
            except ValueError:
                pass
        transition = event.get("stateTransition")
        if event_type == "STATE_TRANSITION" and isinstance(transition, str):
            parts = transition.upper().split("_TO_")
            if len(parts) == 2 and all(p in SAFE_STATES for p in parts):
                item["from"] = parts[0]
                item["to"] = parts[1]
        if event_type == "ERROR":
            throwable = str(event.get("throwable", ""))
            # Class-name-only classification. Never store the exception message.
            item["failure_class"] = (
                "timeout" if "Timeout" in throwable else
                "connection" if any(k in throwable for k in ("Connect", "PrematureClose", "Connection")) else
                "http_5xx" if any(k in throwable for k in ("HttpServerError", "503", "502")) else
                "other_error")
        clean.append(item)
    return clean


def run(out: Path, seconds: int, interval: int) -> None:
    validate_isolated_target(GATEWAY)
    if not os.environ.get("API_KEY_PAYMENT_GATEWAY"):
        raise ValueError("CI-only synthetic API key is required")
    if not (1 <= seconds <= 180 and 2 <= interval <= 15):
        raise ValueError("probe duration/interval must be bounded")
    out.mkdir(parents=True, exist_ok=True)
    key = os.environ["API_KEY_PAYMENT_GATEWAY"]
    state_path = out / "breaker-samples.jsonl"
    transitions_path = out / "breaker-transitions.jsonl"
    upstream_path = out / "upstream-outcomes.jsonl"
    comparison_path = out / "paired-service-comparison.csv"
    events_path = out / "breaker-actuator-events.json"
    start = time.monotonic()
    previous_state = None
    latest_actuator_events = None
    with (state_path.open("w") as states, transitions_path.open("w") as transitions,
          upstream_path.open("w") as outcomes, comparison_path.open("w", newline="") as comparisons):
        writer = csv.DictWriter(comparisons, fieldnames=[
            "utc_time", "fixture", "gateway_status", "gateway_outcome", "gateway_ms",
            "direct_status", "direct_outcome", "direct_ms"])
        writer.writeheader()
        sample = 0
        while not stop and time.monotonic() - start < seconds:
            recorded = now()
            try:
                state = extract_breaker_metrics(get_text(GATEWAY + "/actuator/prometheus"))
            except (OSError, ValueError):
                state = {"state": "UNAVAILABLE", "counts": {}, "failure_rate": None}
            states.write(json.dumps({"utc_time": recorded, **state}, sort_keys=True) + "\n")
            states.flush()
            if previous_state not in (None, "UNAVAILABLE", "UNKNOWN") and state["state"] not in ("UNKNOWN", "UNAVAILABLE") and state["state"] != previous_state:
                transitions.write(json.dumps({
                    "observed_at": recorded, "from": previous_state, "to": state["state"],
                    "source": "periodic_prometheus_state_sample",
                    "accuracy": "transition occurred between samples, exact instant unknown",
                    "failure_counts": state["counts"], "failure_rate": state["failure_rate"],
                }, sort_keys=True) + "\n")
                transitions.flush()
            previous_state = state["state"]
            # Resilience4j event buffer may be absent; do not claim it exists.
            try:
                latest_actuator_events = get_json(GATEWAY + "/actuator/circuitbreakerevents")
            except (OSError, ValueError):
                pass
            if sample % 2 == 0:
                for country in ("ZA", "NG"):
                    gateway = probe(GATEWAY, country, key)
                    direct = probe(DIRECT, country, key)
                    writer.writerow({
                        "utc_time": recorded, "fixture": country,
                        "gateway_status": gateway["status"],
                        "gateway_outcome": gateway["outcome"],
                        "gateway_ms": gateway["elapsed_ms"],
                        "direct_status": direct["status"],
                        "direct_outcome": direct["outcome"],
                        "direct_ms": direct["elapsed_ms"],
                    })
                    outcomes.write(json.dumps({
                        "utc_time": recorded, "fixture": country,
                        "gateway_class": gateway["outcome"],
                        "direct_service_class": direct["outcome"],
                        "gateway_status": gateway["status"],
                        "direct_status": direct["status"],
                        "breaker_state_at_sample": state["state"],
                    }, sort_keys=True) + "\n")
                    outcomes.flush()
                comparisons.flush()
            sample += 1
            remaining = max(0, seconds - (time.monotonic() - start))
            if remaining:
                time.sleep(min(interval, remaining))
    if latest_actuator_events is None:
        events_path.write_text(json.dumps({"status": "unavailable", "events": []}) + "\n")
    else:
        events = sanitized_events(latest_actuator_events)
        events_path.write_text(json.dumps({
            "status": "available", "events": events,
            "warning": "Event buffer may omit earlier transitions; absence is not proof of no transition"
        }, indent=2, sort_keys=True) + "\n")
    print("DIAGNOSTIC: wrote bounded breaker samples, transitions, sanitized event classifications, and paired synthetic endpoint outcomes")


def main() -> int:
    global stop
    parser = argparse.ArgumentParser()
    parser.add_argument("--out-dir", type=Path, required=True)
    parser.add_argument("--seconds", type=int, default=120)
    parser.add_argument("--interval", type=int, default=5)
    args = parser.parse_args()

    def shutdown(*_args):
        global stop
        stop = True

    signal.signal(signal.SIGTERM, shutdown)
    signal.signal(signal.SIGINT, shutdown)
    run(args.out_dir, args.seconds, args.interval)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
