#!/usr/bin/env python3
"""Sanitize local assessor service logs before emitting them to CI output.

This only redacts generated values from .env and suppresses control characters.
Never use on real transaction/customer data; the workflow is synthetic-only.
"""
import sys
from pathlib import Path

secrets = []
config = Path(".env")
if config.exists():
    for line in config.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#") and "=" in line:
            val = line.split("=", 1)[1].strip()
            if len(val) >= 12:
                secrets.append(val)
secrets.sort(key=len, reverse=True)
for line in sys.stdin:
    for secret in secrets:
        line = line.replace(secret, "[REDACTED]")
    print("".join(c for c in line.rstrip("\n") if c == "\t" or 32 <= ord(c) <= 126)[:1500])
