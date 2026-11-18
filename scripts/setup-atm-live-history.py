#!/usr/bin/env python3
"""Provision a local synthetic ATM history service secret without overwriting .env."""
from pathlib import Path
import os
import secrets
import sys

path = Path(__file__).resolve().parents[1] / ".env"
if not path.is_file():
    sys.exit("FAIL: root .env missing; first run the existing assessor bootstrap")
lines = path.read_text(encoding="utf-8").splitlines()
matches = [row.partition("=")[2] for row in lines if row.startswith("PAYMENT_HISTORY_API_TOKEN=")]
if len(matches) > 1:
    sys.exit("FAIL: duplicate PAYMENT_HISTORY_API_TOKEN in .env")
if matches:
    if len(matches[0].encode("utf-8")) < 32:
        sys.exit("FAIL: existing payment history token too short or blank; repair it securely")
    print("PASS: existing payment-history token retained")
else:
    with path.open("a", encoding="utf-8") as out:
        out.write("\nPAYMENT_HISTORY_API_TOKEN=" + secrets.token_urlsafe(48) + "\n")
    os.chmod(path, 0o600)
    print("PASS: generated private local payment-history token; value not printed")
