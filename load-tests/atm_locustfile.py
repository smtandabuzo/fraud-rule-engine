"""Spec 15 bounded ATM preflight Locust workload; CI-only.

This measures the *authenticated ATM fraud preflight endpoint*, NOT a full
ISO 8583 withdrawal, issuer response, reversal, dispense or DB payment write.
No real account/customer data, transaction IDs or unique card fields.
"""
from datetime import datetime, timedelta, timezone
from uuid import uuid4
from zoneinfo import ZoneInfo
import os

from locust import HttpUser, constant_pacing, events, task
from atm_safety import validate_isolated_target

ENDPOINT = "/api/v2/atm/assessments"
# One fixed past midday SAST fixture: avoids time-of-day false positives and
# remains valid even for test runs executed before noon local time.
def occurred_at() -> str:
    past = datetime.now(ZoneInfo("Africa/Johannesburg")) - timedelta(days=1)
    midday = past.replace(hour=12, minute=0, second=0, microsecond=0)
    return midday.astimezone(timezone.utc).isoformat()


def synthetic_payload(country: str) -> dict:
    return {
        "terminalId": "ATM00001",
        "accountId": "spec15-synthetic-account",
        "customerId": "spec15-synthetic-customer",
        "terminalCountryCode": country,
        "amountMinor": 10000,
        "occurredAt": occurred_at(),
    }


@events.init.add_listener
def prevent_retained_environment(environment, **_kwargs):
    validate_isolated_target(environment.host)


class AtmPreflightUser(HttpUser):
    # One assessment per virtual user per second at most; bounds offered load.
    # Distinct concurrency profiles, not a claim of fixed actual arrival rate.
    wait_time = constant_pacing(1.0)

    def _assess(self, country: str, verdict: str, label: str):
        request_id = str(uuid4())
        with self.client.post(
            ENDPOINT,
            json=synthetic_payload(country),
            headers={
                "X-API-Key": os.environ["API_KEY_PAYMENT_GATEWAY"],
                "X-Correlation-ID": request_id,
                "Content-Type": "application/json",
            },
            catch_response=True,
            name=label,
            timeout=5,
        ) as response:
            if response.status_code != 200:
                response.failure("unexpected HTTP status " + str(response.status_code))
                return
            try:
                body = response.json()
            except ValueError:
                response.failure("response not JSON")
                return
            if body.get("policyVersion") != "ATM-V1" or body.get("verdict") != verdict:
                response.failure("ATM-V1 verdict/policy mismatch")
                return
            if body.get("correlationId") != request_id:
                response.failure("response correlation mismatch")
                return
            outcomes = body.get("ruleResults")
            if not isinstance(outcomes, list) or not outcomes:
                response.failure("actual evaluated rules missing")
                return
            if country == "NG" and not any(
                x.get("ruleName") == "COUNTRY_BLOCKLIST" and x.get("triggered") is True
                for x in outcomes if isinstance(x, dict)
            ):
                response.failure("country blocklist result absent")
                return
            if country == "ZA" and any(
                x.get("triggered") is True for x in outcomes if isinstance(x, dict)
            ):
                response.failure("unexpected triggered rule for approved fixture")
                return
            response.success()

    @task(8)
    def approve_fixture(self):
        self._assess("ZA", "APPROVED", "ATM preflight [synthetic ZA APPROVED]")

    @task(2)
    def block_fixture(self):
        self._assess("NG", "BLOCKED", "ATM preflight [synthetic NG BLOCKED]")
