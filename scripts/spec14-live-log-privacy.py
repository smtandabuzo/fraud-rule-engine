#!/usr/bin/env python3
"""Spec 14 synthetic-only *live* gateway JSON log privacy check.

Sends ONE unauthenticated GET (expected 401) with randomly generated synthetic
marker in query/path and an invalid correlation header. Reads only a short
time window from local Docker logs, reports PASS/FAIL without printing raw logs.
No customer/payment records, API credentials or policy mutations are involved.
"""
from __future__ import annotations

import datetime as dt
import json
import re
import secrets
import subprocess
import sys
import time
import urllib.error
import urllib.request

GATEWAY_URL = "http://127.0.0.1:8080"
HEALTH_URL = GATEWAY_URL + "/actuator/health"
UUID_PATTERN = re.compile(r"^[a-f0-9]{8}-[a-f0-9]{4}-[1-8][a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$")


def collect_recent_logs(since: str) -> list[str]:
    result = subprocess.run(
        ["docker", "compose", "logs", "--no-log-prefix", "--since", since, "api-gateway"],
        check=True,
        capture_output=True,
        text=True,
        timeout=20,
    )
    return result.stdout.splitlines()


def wait_for_gateway_ready(attempts: int = 20, interval_seconds: float = 1.0) -> bool:
    """Do not send the synthetic negative request while the JVM is still booting."""
    for attempt in range(attempts):
        try:
            with urllib.request.urlopen(HEALTH_URL, timeout=3) as response:
                # Require Actuator to declare readiness, not just an open TCP port.
                body = json.load(response)
                if response.status == 200 and body.get("status") == "UP":
                    return True
        except (OSError, ValueError, json.JSONDecodeError, TimeoutError):
            pass
        if attempt + 1 < attempts:
            time.sleep(interval_seconds)
    return False


def main() -> int:
    if not wait_for_gateway_ready():
        print("FAIL: gateway did not become healthy; check docker compose ps api-gateway")
        return 1
    sentinel = "spec14synthetic" + secrets.token_hex(12)
    since = (dt.datetime.now(dt.timezone.utc) - dt.timedelta(seconds=2)).isoformat()
    # This is an intentionally invalid untrusted header. It is NOT a credential.
    req = urllib.request.Request(
        GATEWAY_URL + "/api/" + sentinel + "?synthetic_probe=" + sentinel,
        headers={"X-Correlation-ID": "invalid-" + sentinel},
        method="GET",
    )
    try:
        with urllib.request.urlopen(req, timeout=10) as response:
            status = response.status
            echoed = response.headers.get("X-Correlation-ID")
    except urllib.error.HTTPError as response:
        status = response.code
        echoed = response.headers.get("X-Correlation-ID")
        response.close()
    except (OSError, TimeoutError):
        print("FAIL: gateway disconnected during synthetic request; check gateway health and retry")
        return 1

    if status != 401 or not echoed or not UUID_PATTERN.fullmatch(echoed):
        print("FAIL: expected HTTP 401 with a safely regenerated correlation UUID")
        return 1

    for _ in range(12):
        try:
            lines = collect_recent_logs(since)
        except (subprocess.SubprocessError, OSError):
            print("FAIL: unable to inspect local gateway container logs")
            return 1
        if any("Rejected missing API key route=api correlationId=" + echoed in line for line in lines):
            break
        time.sleep(0.5)
    else:
        print("FAIL: no matching structured gateway denial event found; check deployed image and logging profile")
        return 1

    # Inspect real, unprojected JSON event bytes privately in memory. Never print
    # event bodies or any other line from the user's log stream.
    if any(sentinel in line for line in lines):
        print("FAIL: synthetic request marker appeared in gateway logs")
        return 1
    matching = []
    for line in lines:
        if "Rejected missing API key route=api correlationId=" + echoed not in line:
            continue
        try:
            record = json.loads(line)
        except json.JSONDecodeError:
            print("FAIL: matching log event was not structured JSON")
            return 1
        matching.append(record)

    if len(matching) != 1:
        print("FAIL: expected exactly one structured gateway denial event")
        return 1
    event = matching[0]
    if event.get("service") != "api-gateway" or event.get("level") != "WARN":
        print("FAIL: unexpected service or level in gateway denial event")
        return 1
    if any(k in event for k in ("customerId", "paymentId", "accountId", "apiKey", "token", "unexpectedSensitiveField")):
        print("FAIL: unexpected sensitive structured field was emitted")
        return 1

    print("PASS OBS-007: live gateway JSON denial event; HTTP 401; safe correlation UUID; synthetic path/query/header marker absent")
    print("NOTE: verifies this one synthetic negative request, not redaction of arbitrary application exceptions or customer traffic")
    print("NOTE: Jaeger spans do not imply a routine application log per successful HTTP request")
    return 0


if __name__ == "__main__":
    sys.exit(main())
