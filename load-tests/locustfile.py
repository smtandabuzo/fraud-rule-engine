"""
Fraud Rule Engine — Locust Load Tests
Covers: load, stress, soak, and spike scenarios.

Prerequisites:
    pip install locust
    docker compose up -d fraud-service

Usage:
    # Load test (steady-state, 50 users, 5 min)
    locust -f locustfile.py --headless -u 50 -r 5 --run-time 5m --host http://localhost:8080

    # Stress test (ramp to 200 users to find breaking point)
    locust -f locustfile.py --headless -u 200 -r 10 --run-time 10m --host http://localhost:8080

    # Soak test (10 users, 30 min — surfaces memory leaks / connection pool exhaustion)
    locust -f locustfile.py --headless -u 10 -r 1 --run-time 30m --host http://localhost:8080

    # Interactive UI mode
    locust -f locustfile.py --host http://localhost:8080
"""

import uuid
import random
from datetime import datetime, timezone
from locust import HttpUser, task, between, events


API_KEY = "test-api-key-dev-001"
HEADERS = {"X-API-Key": API_KEY, "Content-Type": "application/json"}

MERCHANT_CATEGORIES = ["5411", "5812", "5912", "7011", "7995", "6211"]
COUNTRIES = ["ZA", "ZA", "ZA", "GB", "US", "NG"]
MERCHANTS = ["MERCH001", "MERCH002", "MERCH003", "MERCH004", "MERCH-HIGHRISK-001"]
ACCOUNTS = ["ACC001", "ACC002", "ACC003", "ACC004", "ACC005"]
CUSTOMERS = ["CUST001", "CUST002", "CUST003", "CUST004", "CUST005"]


def build_transaction(amount_range=(50, 5000), country_pool=None):
    if country_pool is None:
        country_pool = COUNTRIES
    return {
        "transactionId": str(uuid.uuid4()),
        "externalRef": "EXT-" + str(uuid.uuid4())[:8].upper(),
        "customerId": random.choice(CUSTOMERS),
        "accountId": random.choice(ACCOUNTS),
        "merchantId": random.choice(MERCHANTS),
        "merchantCategory": random.choice(MERCHANT_CATEGORIES),
        "amount": round(random.uniform(*amount_range), 2),
        "currency": "ZAR",
        "countryCode": random.choice(country_pool),
        "ipAddress": f"196.21.{random.randint(0,255)}.{random.randint(0,255)}",
        "occurredAt": datetime.now(timezone.utc).isoformat(),
    }


class FraudEngineUser(HttpUser):
    """Simulates a payment system submitting transactions and querying results."""

    wait_time = between(0.5, 2.0)

    @task(5)
    def assess_standard_transaction(self):
        """Submit a standard low-risk transaction for evaluation."""
        payload = build_transaction(amount_range=(50, 4999))
        self.client.post(
            "/api/v1/evaluations/assess",
            json=payload,
            headers=HEADERS,
            name="POST /evaluations/assess [standard]",
        )

    @task(2)
    def assess_high_value_transaction(self):
        """Submit a high-value transaction that should trigger amount threshold rule."""
        payload = build_transaction(amount_range=(50001, 100000))
        self.client.post(
            "/api/v1/evaluations/assess",
            json=payload,
            headers=HEADERS,
            name="POST /evaluations/assess [high-value]",
        )

    @task(1)
    def assess_blocked_country_transaction(self):
        """Submit a transaction from a blocked country — should be BLOCKED."""
        payload = build_transaction(country_pool=["NG", "KP", "IR"])
        self.client.post(
            "/api/v1/evaluations/assess",
            json=payload,
            headers=HEADERS,
            name="POST /evaluations/assess [blocked-country]",
        )

    @task(3)
    def list_evaluations(self):
        """Paginated retrieval of all evaluations."""
        self.client.get(
            "/api/v1/evaluations?size=20&page=0",
            headers=HEADERS,
            name="GET /evaluations [paginated]",
        )

    @task(2)
    def list_flagged_evaluations(self):
        """Retrieve only FLAGGED evaluations."""
        self.client.get(
            "/api/v1/evaluations?decision=FLAGGED&size=20",
            headers=HEADERS,
            name="GET /evaluations [decision=FLAGGED]",
        )

    @task(1)
    def get_stats(self):
        """Retrieve aggregate statistics."""
        self.client.get("/api/v1/evaluations/stats", headers=HEADERS, name="GET /evaluations/stats")

    @task(1)
    def list_rules(self):
        """Retrieve active fraud rules metadata."""
        self.client.get("/api/v1/rules", headers=HEADERS, name="GET /rules")

    @task(1)
    def health_check(self):
        """Actuator health — should always return 200."""
        self.client.get("/actuator/health", name="GET /actuator/health")

    def on_start(self):
        """Verify authentication works before running tasks."""
        response = self.client.get("/api/v1/rules", headers=HEADERS)
        if response.status_code != 200:
            raise Exception(f"Authentication check failed: {response.status_code}")


@events.test_start.add_listener
def on_test_start(environment, **kwargs):
    print("Fraud Rule Engine load test starting")
    print(f"Target host: {environment.host}")


@events.test_stop.add_listener
def on_test_stop(environment, **kwargs):
    stats = environment.stats.total
    print(f"\nLoad test complete — {stats.num_requests} requests, "
          f"{stats.num_failures} failures, "
          f"avg {stats.avg_response_time:.0f}ms, "
          f"p95 {stats.get_response_time_percentile(0.95):.0f}ms")
