"""Strict safety boundary for the Spec 15 ATM benchmark.

The test is only executable in a fresh hosted CI runner. Never point this at
retained assessor services or another person's gateway.
"""
import os
from urllib.parse import urlsplit


def validate_isolated_target(host: str, env: dict | None = None) -> None:
    values = os.environ if env is None else env
    if (values.get("CI") != "true" or values.get("GITHUB_ACTIONS") != "true"
            or values.get("SPEC15_DISPOSABLE_TARGET") != "true"):
        raise ValueError("Refusing benchmark outside an explicitly disposable CI runner")
    parsed = urlsplit(host)
    if (parsed.scheme != "http" or parsed.hostname not in ("127.0.0.1", "localhost")
            or parsed.port != 8080 or parsed.path not in ("", "/") or parsed.query
            or parsed.fragment or parsed.username or parsed.password):
        raise ValueError("Refusing benchmark against a non-loopback or unexpected gateway")
    if not values.get("API_KEY_PAYMENT_GATEWAY"):
        raise ValueError("Disposable SYSTEM credential is required; never hardcode a key")
