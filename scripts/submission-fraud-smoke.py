#!/usr/bin/env python3
"""Non-destructive, synthetic-only acceptance smoke for the selected Fraud Rule Engine brief.

Requires a running local gateway and an already provisioned RISK_MANAGER API key.
No real customer/card data, credential output, database reset, or fixture mutation.
"""
import json
import os
import sys
import uuid
from datetime import datetime, timezone
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlparse
from urllib.request import Request, urlopen


def fail(message):
    raise RuntimeError(message)


def call(base_url, path, *, method="GET", body=None, key=None):
    headers = {"Accept": "application/json"}
    if key:
        headers["X-API-Key"] = key
    payload = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        payload = json.dumps(body, separators=(",", ":")).encode("utf-8")
    request = Request(base_url + path, data=payload, headers=headers, method=method)
    try:
        with urlopen(request, timeout=15) as response:
            raw = response.read(512_000)
            result = json.loads(raw) if raw else {}
            return response.status, result
    except HTTPError as exc:
        # Do not echo server response bodies, which might include request data.
        exc.close()
        return exc.code, {}
    except (URLError, TimeoutError) as exc:
        fail("Gateway connection failed or timed out (no secrets printed)")


def require_status(actual, expected, label):
    if actual != expected:
        fail(f"{label}: expected HTTP {expected}, received HTTP {actual}")
    print(f"PASS {label}: HTTP {actual}")


def main():
    key = os.environ.get("API_KEY_RISK_MANAGEMENT", "")
    if not key.strip():
        fail("API_KEY_RISK_MANAGEMENT must be set to an already-registered RISK_MANAGER key")
    base_url = os.environ.get("FRAUD_SMOKE_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
    url = urlparse(base_url)
    if url.scheme != "http" or url.hostname not in {"127.0.0.1", "localhost"} or url.username or url.password or url.query or url.fragment or url.path:
        fail("This local-only smoke accepts only http://127.0.0.1:<port> or localhost")
    suffix = uuid.uuid4().hex[:20]
    transaction_id = f"SUBMISSION-{suffix}"
    customer_id = f"SYNTHETIC-{suffix}"
    body = {
        "transactionId": transaction_id,
        "externalRef": f"REF-{suffix}",
        "customerId": customer_id,
        "accountId": f"ACCOUNT-{suffix}",
        "merchantId": "MERCHANT-SYNTHETIC",
        "merchantCategory": "5411",
        "amount": 150.00,
        "currency": "ZAR",
        "countryCode": "ZA",
        "ipAddress": "192.0.2.10",
        "occurredAt": datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
    }

    status, _ = call(base_url, "/actuator/health")
    require_status(status, 200, "gateway health")
    status, created = call(base_url, "/api/v1/evaluations/assess", method="POST", body=body, key=key)
    require_status(status, 201, "MCC-categorized fraud assessment")
    evaluation_id = created.get("evaluationId")
    if not evaluation_id or created.get("transactionId") != transaction_id or not isinstance(created.get("ruleResults"), list):
        fail("Assessment did not return the expected evaluation ID, transaction or rule results")
    if created.get("decision") not in {"APPROVED", "FLAGGED", "BLOCKED"}:
        fail("Assessment returned an unexpected fraud decision")

    status, retrieved = call(base_url, f"/api/v1/evaluations/{evaluation_id}", key=key)
    require_status(status, 200, "persisted evaluation retrieval")
    for field in ("evaluationId", "transactionId", "decision", "riskScore", "ruleResults"):
        if retrieved.get(field) != created.get(field):
            fail(f"Persisted retrieval differs from assessment: {field}")

    query = urlencode({"customerId": customer_id, "size": 20})
    status, page = call(base_url, "/api/v1/evaluations?" + query, key=key)
    require_status(status, 200, "filtered evaluation retrieval")
    if not any(row.get("evaluationId") == evaluation_id for row in page.get("content", [])):
        fail("New persisted evaluation was not returned by customer-scoped listing")

    status, _ = call(base_url, f"/api/v1/evaluations/{evaluation_id}")
    require_status(status, 401, "unauthenticated retrieval denied")
    status, _ = call(base_url, "/api/v1/evaluations/assess", method="POST", body=body, key=key)
    require_status(status, 409, "duplicate transaction rejected")

    invalid = dict(body)
    invalid["transactionId"] = f"INVALID-{suffix}"
    invalid["merchantCategory"] = "NOT-MCC"
    status, _ = call(base_url, "/api/v1/evaluations/assess", method="POST", body=invalid, key=key)
    require_status(status, 400, "invalid merchant category rejected")
    print("SUCCESS: core Fraud Rule Engine submission smoke passed; all data synthetic; no secret printed")
    # Opaque identifiers are synthetic and refer to the exact committed core evaluation.
    # Never output the API credential or internal account/customer identifiers.
    print(f"ASSESSOR_EVALUATION_ID={evaluation_id}")
    print(f"ASSESSOR_TRANSACTION_ID={transaction_id}")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, ValueError, TypeError, json.JSONDecodeError) as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        sys.exit(1)
