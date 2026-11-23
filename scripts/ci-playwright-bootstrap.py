#!/usr/bin/env python3
"""CI-only credentials and fresh synthetic RRNs for disposable Playwright services.

Runs ONLY after assessor-bootstrap.py on a brand-new hosted runner. Refuses to
overwrite existing local secrets. No secrets are committed, printed or exported
into workflow summaries.
"""
from pathlib import Path
import os
import secrets
import shlex
import stat

ROOT = Path(__file__).resolve().parent.parent
root_env = ROOT / ".env"
store = ROOT / ".local" / "atm-secrets.env"

def run():
    assert os.environ.get("CI") == "true", "Only GitHub-hosted disposable CI"
    assert root_env.is_file() and not root_env.is_symlink(), "Fresh root .env required"
    assert stat.S_IMODE(root_env.stat().st_mode) == 0o600, "Root secrets must be private"
    assert not store.exists() and not store.is_symlink(), "Will not replace an ATM credential store"
    for key in ("API_KEY_PAYMENT_GATEWAY", "SESSION_SECRET", "PAYMENT_HISTORY_API_TOKEN"):
        assert not any(row.startswith(key + "=") for row in root_env.read_text().splitlines()),             "Refusing duplicate secret field"

    payment_key = secrets.token_urlsafe(36)
    payment_db_password = secrets.token_urlsafe(36)
    session_secret = secrets.token_urlsafe(48)
    history_token = secrets.token_urlsafe(48)
    with root_env.open("a", encoding="utf-8") as f:
        f.write("API_KEY_PAYMENT_GATEWAY=" + payment_key + "\n")
        f.write("SESSION_SECRET=" + session_secret + "\n")
        f.write("PAYMENT_HISTORY_API_TOKEN=" + history_token + "\n")

    store.parent.mkdir(mode=0o700, exist_ok=True)
    fd = os.open(store, os.O_CREAT | os.O_EXCL | os.O_WRONLY | getattr(os, "O_NOFOLLOW", 0), 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        f.write("# Disposable CI only, never for a developer's retained DB.\n")
        f.write("API_KEY_PAYMENT_GATEWAY=" + shlex.quote(payment_key) + "\n")
        f.write("SYNTHETIC_PAYMENT_DB_PASSWORD=" + shlex.quote(payment_db_password) + "\n")

    def rrn():
        return "SYN" + secrets.token_hex(5).upper()[:9]
    a, b = rrn(), rrn()
    while a == b:
        b = rrn()
    envfile = Path(os.environ["GITHUB_ENV"])
    with envfile.open("a", encoding="utf-8") as f:
        f.write("E2E_ATM_APPROVED_RRN=" + a + "\n")
        f.write("E2E_ATM_BLOCKED_RRN=" + b + "\n")
    print("Created only private disposable CI credentials and two unique 12-character synthetic RRNs.")

if __name__ == "__main__":
    run()
