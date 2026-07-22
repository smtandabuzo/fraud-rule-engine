"""
Fraud Rule Engine — Locust Test Suite
======================================
Four scenarios covering functional correctness, load, stress, and soak.
The spike scenario lives in spike_shape.py (uses LoadTestShape, incompatible
with the -u / -r flags used by the scenarios here).

Prerequisites:
    pip install locust
    kubectl port-forward svc/fraud-service 8080:80 -n fraud-engine &

Run a specific scenario (pass the class name after -f):

    # 1. Functional — correctness assertions, 1 user, ~2 min
    locust -f locustfile.py FunctionalTestUser --headless -u 1 -r 1 \
        --run-time 2m --host http://localhost:8080 \
        --html results/functional.html --csv results/functional

    # 2. Load — steady-state, 50 concurrent users, 5 min
    locust -f locustfile.py LoadTestUser --headless -u 50 -r 5 \
        --run-time 5m --host http://localhost:8080 \
        --html results/load.html --csv results/load

    # 3. Stress — ramp to 200 users to find breaking point, 10 min
    locust -f locustfile.py StressTestUser --headless -u 200 -r 10 \
        --run-time 10m --host http://localhost:8080 \
        --html results/stress.html --csv results/stress

    # 4. Soak — 10 users for 30 min, surface memory leaks / pool exhaustion
    locust -f locustfile.py SoakTestUser --headless -u 10 -r 1 \
        --run-time 30m --host http://localhost:8080 \
        --html results/soak.html --csv results/soak

    # 5. Spike — see spike_shape.py
"""

import uuid
import random
from datetime import datetime, timezone
from locust import HttpUser, task, between, events

# ─── Shared constants ─────────────────────────────────────────────────────────

API_KEY = "test-api-key-dev-001"
HEADERS = {"X-API-Key": API_KEY, "Content-Type": "application/json"}

STANDARD_MCCS    = ["5411", "5812", "5912", "7011"]   # low-risk
HIGH_RISK_MCCS   = ["7995", "6211"]                   # gambling, securities — confirmed in MerchantRiskRule
BLOCKLISTED      = ["KP", "IR", "NG"]                 # matches fraud.rules.blocked-countries default (NG,KP,IR)
SAFE_COUNTRIES   = ["ZA", "ZA", "ZA", "GB", "US"]    # ZA weighted — realistic
ACCOUNTS         = ["ACC001", "ACC002", "ACC003", "ACC004", "ACC005"]
CUSTOMERS        = ["CUST001", "CUST002", "CUST003", "CUST004", "CUST005"]


def _txn(amount_range=(100, 4999), countries=None, mcc_pool=None, txn_id=None):
    """Build a transaction payload. All fields randomised unless overridden."""
    return {
        "transactionId":    txn_id or str(uuid.uuid4()),
        "externalRef":      "EXT-" + str(uuid.uuid4())[:8].upper(),
        "customerId":       random.choice(CUSTOMERS),
        "accountId":        random.choice(ACCOUNTS),
        "merchantId":       "MERCH-" + str(random.randint(1, 20)).zfill(3),
        "merchantCategory": random.choice(mcc_pool or STANDARD_MCCS),
        "amount":           round(random.uniform(*amount_range), 2),
        "currency":         "ZAR",
        "countryCode":      random.choice(countries or SAFE_COUNTRIES),
        "ipAddress":        f"196.21.{random.randint(0, 255)}.{random.randint(0, 255)}",
        "occurredAt":       datetime.now(timezone.utc).isoformat(),
    }


# ─── 1. Functional test user ──────────────────────────────────────────────────

class FunctionalTestUser(HttpUser):
    """
    Correctness assertions — every request validates the response body.
    Run with a single user (-u 1) before load testing to confirm the
    service behaves correctly under each rule scenario.

    Rule thresholds (from DESIGN.md):
        score ≥ 70 → BLOCKED
        score ≥ 30 → FLAGGED
        score  < 30 → APPROVED

    Rule scores used in assertions:
        CountryBlocklistRule  : 80  (KP, IR, SY …)   → always BLOCKED
        AmountThresholdRule   : 50  (≥ R50 000)        → FLAGGED alone
        MerchantRiskRule      : 35  (MCC 7995/6211 …)
        AmountThreshold + MerchantRisk = 85            → BLOCKED
    """

    wait_time = between(0.5, 1.5)

    # Fixed transaction ID reused to test idempotency — set in on_start.
    _idempotency_txn_id: str

    def on_start(self):
        # Seed one transactionId into the DB so the duplicate task always gets 409.
        self._idempotency_txn_id = str(uuid.uuid4())
        resp = self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(txn_id=self._idempotency_txn_id),
            headers=HEADERS,
        )
        if resp.status_code not in (200, 201):
            raise RuntimeError(f"on_start seed POST failed: {resp.status_code} {resp.text}")

    # ── Happy-path & schema validation ───────────────────────────────────────

    @task(3)
    def test_standard_transaction_approved(self):
        """Low-risk ZA transaction should return 201 with a valid schema."""
        with self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(amount_range=(100, 4999), countries=["ZA"], mcc_pool=STANDARD_MCCS),
            headers=HEADERS,
            catch_response=True,
            name="FUNC POST assess [standard → schema check]",
        ) as r:
            if r.status_code != 201:
                r.failure(f"Expected 201, got {r.status_code}")
                return
            body = r.json()
            missing = [k for k in ("evaluationId", "decision", "riskScore", "ruleResults")
                       if k not in body]
            if missing:
                r.failure(f"Response missing fields: {missing}")
            elif body["decision"] not in ("APPROVED", "FLAGGED", "BLOCKED"):
                r.failure(f"Unknown decision value: {body['decision']}")
            else:
                r.success()

    # ── Rule correctness ─────────────────────────────────────────────────────

    @task(2)
    def test_blocked_country_is_blocked(self):
        """Transaction from a blocklisted country must be BLOCKED (score 80 ≥ 70)."""
        with self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(countries=BLOCKLISTED, amount_range=(100, 1000)),
            headers=HEADERS,
            catch_response=True,
            name="FUNC POST assess [blocklisted-country → BLOCKED]",
        ) as r:
            if r.status_code != 201:
                r.failure(f"Expected 201, got {r.status_code}")
                return
            decision = r.json().get("decision")
            if decision != "BLOCKED":
                r.failure(f"Expected BLOCKED, got {decision}")
            else:
                r.success()

    @task(2)
    def test_high_value_standard_mcc_is_flagged(self):
        """Amount ≥ R50 000 with safe MCC and country scores 50 → FLAGGED."""
        with self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(amount_range=(50001, 60000), countries=["ZA"],
                      mcc_pool=STANDARD_MCCS),
            headers=HEADERS,
            catch_response=True,
            name="FUNC POST assess [high-value → FLAGGED]",
        ) as r:
            if r.status_code != 201:
                r.failure(f"Expected 201, got {r.status_code}")
                return
            decision = r.json().get("decision")
            if decision not in ("FLAGGED", "BLOCKED"):
                r.failure(f"Expected FLAGGED or BLOCKED, got {decision}")
            else:
                r.success()

    @task(2)
    def test_high_value_high_risk_mcc_is_blocked(self):
        """Amount ≥ R50 000 + high-risk MCC scores 50 + 35 = 85 → BLOCKED."""
        with self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(amount_range=(50001, 80000), countries=["ZA"],
                      mcc_pool=HIGH_RISK_MCCS),
            headers=HEADERS,
            catch_response=True,
            name="FUNC POST assess [high-value + high-risk MCC → BLOCKED]",
        ) as r:
            if r.status_code != 201:
                r.failure(f"Expected 201, got {r.status_code}")
                return
            decision = r.json().get("decision")
            if decision != "BLOCKED":
                r.failure(f"Expected BLOCKED (score ≥85), got {decision}")
            else:
                r.success()

    # ── Idempotency ───────────────────────────────────────────────────────────

    @task(2)
    def test_duplicate_transaction_id_returns_409(self):
        """Re-submitting an existing transactionId must return 409 Conflict."""
        with self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(txn_id=self._idempotency_txn_id),
            headers=HEADERS,
            catch_response=True,
            name="FUNC POST assess [duplicate transactionId → 409]",
        ) as r:
            if r.status_code == 409:
                r.success()
            else:
                r.failure(f"Expected 409 Conflict, got {r.status_code}: {r.text[:120]}")

    # ── Authentication boundary ───────────────────────────────────────────────

    @task(1)
    def test_missing_api_key_returns_401(self):
        """Request without X-API-Key must be rejected with 401."""
        with self.client.get(
            "/api/v1/rules",
            headers={"Content-Type": "application/json"},  # no API key
            catch_response=True,
            name="FUNC GET rules [no key → 401]",
        ) as r:
            if r.status_code == 401:
                r.success()
            else:
                r.failure(f"Expected 401, got {r.status_code}")

    @task(1)
    def test_invalid_api_key_returns_401(self):
        """Request with a fabricated key must also be rejected with 401."""
        with self.client.get(
            "/api/v1/rules",
            headers={"X-API-Key": "not-a-real-key", "Content-Type": "application/json"},
            catch_response=True,
            name="FUNC GET rules [invalid key → 401]",
        ) as r:
            if r.status_code == 401:
                r.success()
            else:
                r.failure(f"Expected 401, got {r.status_code}")

    # ── Read endpoints ────────────────────────────────────────────────────────

    @task(1)
    def test_list_evaluations(self):
        """Paginated evaluations list must return 200 with page metadata."""
        with self.client.get(
            "/api/v1/evaluations?page=0&size=10",
            headers=HEADERS,
            catch_response=True,
            name="FUNC GET evaluations [paginated]",
        ) as r:
            if r.status_code != 200:
                r.failure(f"Expected 200, got {r.status_code}")
                return
            body = r.json()
            missing = [k for k in ("content", "totalElements", "totalPages") if k not in body]
            if missing:
                r.failure(f"Pagination envelope missing: {missing}")
            else:
                r.success()

    @task(1)
    def test_list_rules(self):
        """Rules endpoint must return a non-empty list."""
        with self.client.get(
            "/api/v1/rules",
            headers=HEADERS,
            catch_response=True,
            name="FUNC GET rules [non-empty]",
        ) as r:
            if r.status_code != 200:
                r.failure(f"Expected 200, got {r.status_code}")
                return
            body = r.json()
            if not isinstance(body, list) or len(body) == 0:
                r.failure(f"Expected non-empty list, got: {body}")
            else:
                r.success()

    @task(1)
    def test_actuator_health(self):
        """Actuator liveness must return 200 without authentication."""
        with self.client.get(
            "/actuator/health/liveness",
            catch_response=True,
            name="FUNC GET actuator/health/liveness [no auth → 200]",
        ) as r:
            if r.status_code == 200:
                r.success()
            else:
                r.failure(f"Expected 200, got {r.status_code}")


# ─── 2. Load test user ────────────────────────────────────────────────────────

class LoadTestUser(HttpUser):
    """
    Steady-state load — realistic traffic mix at 50 concurrent users.
    Target: p95 < 500ms, error rate < 0.1% over 5 minutes.
    """

    wait_time = between(0.5, 2.0)

    @task(5)
    def assess_standard(self):
        self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(amount_range=(100, 4999)),
            headers=HEADERS,
            name="POST /evaluations/assess [standard]",
        )

    @task(2)
    def assess_high_value(self):
        self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(amount_range=(50001, 100000)),
            headers=HEADERS,
            name="POST /evaluations/assess [high-value]",
        )

    @task(1)
    def assess_blocked_country(self):
        self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(countries=BLOCKLISTED, amount_range=(100, 2000)),
            headers=HEADERS,
            name="POST /evaluations/assess [blocked-country]",
        )

    @task(3)
    def list_evaluations(self):
        self.client.get(
            "/api/v1/evaluations?size=20&page=0",
            headers=HEADERS,
            name="GET /evaluations [paginated]",
        )

    @task(2)
    def list_flagged(self):
        self.client.get(
            "/api/v1/evaluations?decision=FLAGGED&size=20",
            headers=HEADERS,
            name="GET /evaluations [decision=FLAGGED]",
        )

    @task(1)
    def get_stats(self):
        self.client.get("/api/v1/evaluations/stats", headers=HEADERS,
                        name="GET /evaluations/stats")

    @task(1)
    def list_rules(self):
        self.client.get("/api/v1/rules", headers=HEADERS, name="GET /rules")

    @task(1)
    def health(self):
        self.client.get("/actuator/health", name="GET /actuator/health")


# ─── 3. Stress test user ──────────────────────────────────────────────────────

class StressTestUser(HttpUser):
    """
    Stress test — write-heavy, minimal think time, ramped to 200 users.
    Identifies at what user count p99 degrades or errors appear.
    Monitor: CPU, heap, connection pool exhaustion in logs.
    """

    wait_time = between(0.1, 0.5)

    @task(8)
    def assess(self):
        self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(amount_range=(100, 99999), countries=SAFE_COUNTRIES + BLOCKLISTED),
            headers=HEADERS,
            name="POST /evaluations/assess [stress]",
        )

    @task(2)
    def list_evaluations(self):
        self.client.get(
            "/api/v1/evaluations?size=10&page=0",
            headers=HEADERS,
            name="GET /evaluations [stress]",
        )


# ─── 4. Soak test user ────────────────────────────────────────────────────────

class SoakTestUser(HttpUser):
    """
    Soak test — realistic mix at low concurrency for 30 minutes.
    Surfaces: memory leaks, Redis connection pool exhaustion, DB cursor leaks,
    and p99 latency creep (latency should not increase over time at this load).
    """

    wait_time = between(2.0, 5.0)

    @task(4)
    def assess(self):
        self.client.post(
            "/api/v1/evaluations/assess",
            json=_txn(),
            headers=HEADERS,
            name="POST /evaluations/assess [soak]",
        )

    @task(2)
    def list_evaluations(self):
        self.client.get(
            "/api/v1/evaluations?size=20&page=0",
            headers=HEADERS,
            name="GET /evaluations [soak]",
        )

    @task(1)
    def get_stats(self):
        self.client.get("/api/v1/evaluations/stats", headers=HEADERS,
                        name="GET /evaluations/stats [soak]")

    @task(1)
    def health(self):
        self.client.get("/actuator/health", name="GET /actuator/health [soak]")


# ─── Shared event listeners ───────────────────────────────────────────────────

@events.test_start.add_listener
def on_test_start(environment, **kwargs):
    user_classes = [c.__name__ for c in environment.user_classes]
    print(f"\nFraud Rule Engine test starting | host={environment.host} "
          f"| scenarios={user_classes}")


@events.test_stop.add_listener
def on_test_stop(environment, **kwargs):
    s = environment.stats.total
    p50  = s.get_response_time_percentile(0.50) or 0
    p95  = s.get_response_time_percentile(0.95) or 0
    p99  = s.get_response_time_percentile(0.99) or 0
    rps  = s.current_rps
    print(
        f"\n{'─'*60}\n"
        f"  Requests : {s.num_requests:,}\n"
        f"  Failures : {s.num_failures:,}  "
        f"({100 * s.num_failures / max(s.num_requests, 1):.2f}%)\n"
        f"  RPS      : {rps:.1f}\n"
        f"  Latency  : p50={p50:.0f}ms  p95={p95:.0f}ms  p99={p99:.0f}ms\n"
        f"{'─'*60}"
    )
