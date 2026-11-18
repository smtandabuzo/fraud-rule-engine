#!/usr/bin/env python3
"""Export a bounded, sanitized payment_lifecycle snapshot for the local ATM UI.

Uses an authenticated local Docker Compose PostgreSQL service's read-only SQL
statement, not a second payment writer. No PAN/PIN/track/account/credentials,
request fingerprints, raw ISO, signing material, or customer fields are exported.
Run only with the explicitly synthetic local payment-demo PostgreSQL instance.
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from uuid import UUID

ROOT = Path(__file__).resolve().parents[1]
DESTINATION = ROOT / "demo-output" / "atm-ui" / "payment-history.json"
SQL = """
SELECT COALESCE(json_agg(row_to_json(result)), '[]'::json)
FROM (
    SELECT payment_id::text AS "paymentId",
           terminal_id AS "terminalId",
           rrn AS "rrn",
           stan AS "stan",
           amount_minor AS "amountMinor",
           authorization_status AS "authorizationStatus",
           issuer_response_code::text AS "issuerResponseCode",
           dispense_status AS "dispenseStatus",
           reversal_status AS "reversalStatus",
           to_char(created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') AS "createdAt",
           to_char(updated_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') AS "updatedAt"
    FROM payment_lifecycle
    ORDER BY updated_at DESC, payment_id DESC
    LIMIT 50
) result;
"""
ALLOWED_AUTH = {"PENDING", "APPROVED", "DECLINED", "UNKNOWN"}
ALLOWED_DISPENSE = {"NOT_STARTED", "PENDING", "SUCCEEDED", "FAILED", "UNKNOWN"}
ALLOWED_REVERSAL = {"NOT_REQUIRED", "PENDING", "CONFIRMED", "FAILED", "UNKNOWN"}
TIMESTAMP = re.compile(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ")


def validate_rows(rows: object) -> list[dict]:
    if not isinstance(rows, list) or len(rows) > 50:
        raise ValueError("Unexpected payment snapshot row count")
    result = []
    for row in rows:
        if not isinstance(row, dict):
            raise ValueError("Invalid payment snapshot record")
        identifier = str(UUID(row["paymentId"]))
        terminal = row["terminalId"]
        rrn = row["rrn"]
        stan = row["stan"]
        amount = row["amountMinor"]
        auth = row["authorizationStatus"]
        issuer = row["issuerResponseCode"]
        dispense = row["dispenseStatus"]
        reversal = row["reversalStatus"]
        created, updated = row["createdAt"], row["updatedAt"]
        if (not isinstance(terminal, str) or re.fullmatch(r"[A-Z0-9]{8}", terminal) is None
                or not isinstance(rrn, str) or re.fullmatch(r"[A-Z0-9]{12}", rrn) is None
                or type(stan) is not int or not 0 <= stan <= 999999
                or type(amount) is not int or not 1 <= amount <= 999999999999
                or auth not in ALLOWED_AUTH
                or issuer not in (None, "00", "51")
                or dispense not in ALLOWED_DISPENSE or reversal not in ALLOWED_REVERSAL
                or not isinstance(created, str) or not TIMESTAMP.fullmatch(created)
                or not isinstance(updated, str) or not TIMESTAMP.fullmatch(updated)):
            raise ValueError("Invalid or unexpected payment snapshot fields")
        result.append({
            "paymentId": identifier, "terminalId": terminal, "rrn": rrn, "stan": stan,
            "amountMinor": amount, "authorizationStatus": auth,
            "issuerResponseCode": issuer, "dispenseStatus": dispense,
            "reversalStatus": reversal, "createdAt": created, "updatedAt": updated,
        })
    return result


def write_snapshot(rows: list[dict], destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "source": "payment_lifecycle",
        "exportedAt": datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
        "payments": validate_rows(rows),
    }
    # Export only whitelisted synthetic status metadata; no DB secrets or raw ISO.
    fd, temp_name = tempfile.mkstemp(prefix=".payment-history-", dir=destination.parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as out:
            json.dump(payload, out, separators=(",", ":"))
            out.write("\n")
        os.chmod(temp_name, 0o644)  # node user in read-only frontend mount can read.
        os.replace(temp_name, destination)
    finally:
        if os.path.exists(temp_name):
            os.unlink(temp_name)


def main() -> int:
    command = [
        "docker", "compose", "-f", "docker-compose.payment-demo.yml", "exec", "-T",
        "payment-demo-db", "psql", "-X", "-A", "-t", "-v", "ON_ERROR_STOP=1",
        "-U", "payment_demo", "-d", "payment_demo", "-c", SQL,
    ]
    try:
        completed = subprocess.run(command, cwd=ROOT, capture_output=True,
                                   text=True, timeout=30, check=True)
        rows = json.loads(completed.stdout.strip())
        safe = validate_rows(rows)
        write_snapshot(safe, DESTINATION)
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError,
            subprocess.TimeoutExpired, json.JSONDecodeError):
        print("FAIL: Unable to export local synthetic ATM payment snapshot; "
              "check the payment-demo-db service and read-only SQL. No credentials printed.",
              file=sys.stderr)
        return 1
    print(f"PASS: exported {len(safe)} sanitized synthetic ATM payment records for the UI")
    print("ATM UI: open ATM payment history and select Refresh ATM history.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
