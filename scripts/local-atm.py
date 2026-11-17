#!/usr/bin/env python3
"""Local-only synthetic ATM credential and process launcher (Python stdlib).

Uses one protected local credential file for Compose and host Java processes.
Never regenerates credentials on startup and never mutates persisted API keys.
No production use; use managed secrets in staging.
"""
import argparse
import getpass
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
SECRET_DIR = ROOT / ".local-secrets"
SECRET_FILE = SECRET_DIR / "atm.json"
ATM_URL = "http://127.0.0.1:8080/api/v2/atm/assessments"
MAVEN_MAIN = "com.fraudengine.payment.lifecycle."
PROBE = {
    "terminalId": "ATM00001",
    "accountId": "fixture-account-1",
    "customerId": "fixture-customer-1",
    "terminalCountryCode": "ZA",
    "amountMinor": 10000,
    "occurredAt": "2026-11-16T12:00:00Z",
}


class LocalSetupError(Exception):
    pass


def check_private_path(path: Path):
    if path.is_symlink():
        raise LocalSetupError("Refusing symlinked secret path")
    if path.exists() and path.stat().st_mode & 0o077:
        raise LocalSetupError(f"{path} is readable by group/others; chmod 600/700 first")


def protected_dir():
    if SECRET_DIR.is_symlink():
        raise LocalSetupError("Refusing symlinked secret directory")
    SECRET_DIR.mkdir(mode=0o700, exist_ok=True)
    check_private_path(SECRET_DIR)


def load_secrets():
    check_private_path(SECRET_FILE)
    if not SECRET_FILE.is_file():
        raise LocalSetupError("No local credentials. Run: python3 scripts/local-atm.py bootstrap --adopt")
    data = json.loads(SECRET_FILE.read_text(encoding="utf-8"))
    if data.get("version") != 1 or not all(
        isinstance(data.get(field), str) and data[field]
        for field in ("system_api_key", "payment_db_password")
    ):
        raise LocalSetupError("Invalid local credential data")
    return data


def save_secrets(data):
    protected_dir()
    if SECRET_FILE.exists():
        raise LocalSetupError("Credential store already exists; refusing to overwrite or rotate")
    fd, temporary = tempfile.mkstemp(dir=SECRET_DIR, prefix=".atm-", text=True)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as out:
            os.fchmod(out.fileno(), 0o600)
            json.dump(data, out)
            out.write("\n")
            out.flush()
            os.fsync(out.fileno())
        # Avoid replacing a newly created store in a race.
        if SECRET_FILE.exists():
            raise LocalSetupError("Credential store appeared during bootstrap")
        os.link(temporary, SECRET_FILE)
    finally:
        os.unlink(temporary)


def probe(key):
    req = urllib.request.Request(
        ATM_URL,
        data=json.dumps(PROBE).encode("utf-8"),
        headers={"X-API-Key": key, "Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=5) as response:
            if response.status != 200:
                raise LocalSetupError(f"ATM authentication check returned HTTP {response.status}")
            result = json.load(response)
            if result.get("policyVersion") != "ATM-V1" or result.get("verdict") not in (
                "APPROVED", "BLOCKED", "UNAVAILABLE"
            ):
                raise LocalSetupError("Unexpected ATM policy response")
            return result["verdict"]
    except urllib.error.HTTPError as exc:
        raise LocalSetupError(
            f"Fraud endpoint returned HTTP {exc.code}. Verify the registered SYSTEM key; "
            "a new environment variable does not rotate an existing database key."
        ) from None
    except urllib.error.URLError as exc:
        raise LocalSetupError("Fraud endpoint unavailable at localhost:8080") from None


def bootstrap(args):
    protected_dir()
    if SECRET_FILE.exists():
        load_secrets()
        print("Existing local credential store retained; no keys generated or rotated.")
        return
    if args.adopt:
        key = getpass.getpass("Enter the existing verified payment-gateway SYSTEM key: ")
        if not key:
            raise LocalSetupError("SYSTEM key required")
        # Existing environment is expected to be running for --adopt.
        verdict = probe(key)
        print(f"Existing SYSTEM key accepted: HTTP 200, ATM-V1 verdict {verdict}")
    elif args.generate:
        key = secrets.token_urlsafe(32)
        # If the endpoint is reachable and rejects the generated key, STOP:
        # the DB already has a key and only authorised rotation can change it.
        try:
            verdict = probe(key)
            print(f"Generated SYSTEM key already accepted (ATM-V1 {verdict})")
        except LocalSetupError as exc:
            if "Fraud endpoint unavailable" not in str(exc):
                raise LocalSetupError(
                    "Generated key was not accepted by the running fraud-service. "
                    "Existing client keys are not auto-rotated. Use bootstrap --adopt "
                    "with the currently working key, or approved ADMIN rotation."
                ) from None
            print("Fraud endpoint offline; generated key is UNVERIFIED. "
                  "Use only for a new, unseeded fraud database.")
    else:
        raise LocalSetupError("Select --adopt for existing DB or --generate for fresh DB")

    db_password = os.environ.get("SYNTHETIC_PAYMENT_DB_PASSWORD", "")
    if not db_password:
        if args.generate:
            db_password = secrets.token_urlsafe(32)
            print("Generated local payment DB password (only for a NEW payment DB volume).")
        else:
            db_password = getpass.getpass("Enter existing payment-demo PostgreSQL password: ")
    if not db_password:
        raise LocalSetupError("Payment DB password is required")
    save_secrets({"version": 1, "system_api_key": key, "payment_db_password": db_password})
    print("Credential store created at .local-secrets/atm.json (mode 0600); values not displayed.")


def env_for_process(data):
    env = os.environ.copy()
    env.update({
        "API_KEY_PAYMENT_GATEWAY": data["system_api_key"],
        "SYNTHETIC_ATM_FRAUD_SYSTEM_KEY": data["system_api_key"],
        "SYNTHETIC_PAYMENT_DB_PASSWORD": data["payment_db_password"],
        "SYNTHETIC_PAYMENT_JDBC_URL": "jdbc:postgresql://127.0.0.1:5434/payment_demo",
        "SYNTHETIC_PAYMENT_DB_USER": "payment_demo",
        "SYNTHETIC_ATM_ENABLE_V2_FRAUD": "true",
        "SYNTHETIC_ATM_FRAUD_URL": ATM_URL,
        "SYNTHETIC_ATM_ACCOUNT_ID": "fixture-account-1",
        "SYNTHETIC_ATM_CUSTOMER_ID": "fixture-customer-1",
        "SYNTHETIC_ATM_COUNTRY": "ZA",
        "SYNTHETIC_ATM_CONTEXT_VERSION": "ATM-V1",
        "SYNTHETIC_ATM_LOCAL_PORT": "19090",
    })
    return env


def run(args):
    data = load_secrets()
    env = env_for_process(data)
    if args.command in ("verify", "payment-start", "smoke"):
        verdict = probe(data["system_api_key"])
        print(f"Registered SYSTEM credential verified: HTTP 200; ATM-V1 {verdict}", flush=True)
        if args.command == "verify":
            return
    if args.command == "fraud-up":
        command = ["docker", "compose", "-f", "docker-compose.yml", "up",
                   "-d", "--no-deps", "--build", "fraud-service"]
    elif args.command == "payment-db-up":
        command = ["docker", "compose", "-f", "docker-compose.payment-demo.yml",
                   "up", "-d", "--wait", "payment-demo-db"]
    elif args.command == "payment-start":
        command = ["mvn", "-pl", "payment-integration-service",
                   "org.codehaus.mojo:exec-maven-plugin:3.5.0:java",
                   "-Dexec.mainClass=" + MAVEN_MAIN + "SyntheticAtmLocalServerMain",
                   "-Dexec.classpathScope=runtime", "-B", "--no-transfer-progress"]
    elif args.command == "smoke":
        if not re.fullmatch(r"[A-Z0-9]{12}", args.rrn):
            raise LocalSetupError("RRN must have 12 uppercase alphanumeric characters")
        env["SYNTHETIC_ATM_LIVE_RRN"] = args.rrn
        env["SYNTHETIC_ATM_EXPECTED_CODE"] = args.expect
        command = ["mvn", "-pl", "payment-integration-service",
                   "org.codehaus.mojo:exec-maven-plugin:3.5.0:java",
                   "-Dexec.mainClass=" + MAVEN_MAIN + "SyntheticAtmLiveSmokeMain",
                   "-Dexec.classpathScope=runtime", "-B", "--no-transfer-progress"]
    else:
        raise LocalSetupError("Unknown command")
    print(f"Running {args.command} with centrally managed local credentials", flush=True)
    subprocess.run(command, cwd=ROOT, env=env, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    subs = parser.add_subparsers(dest="command", required=True)
    init = subs.add_parser("bootstrap", help="Create once; never overwrite existing secrets")
    mode = init.add_mutually_exclusive_group(required=True)
    mode.add_argument("--adopt", action="store_true", help="Adopt live registered SYSTEM key")
    mode.add_argument("--generate", action="store_true", help="New unseeded fraud DB only")
    for command in ("verify", "fraud-up", "payment-db-up", "payment-start"):
        subs.add_parser(command)
    smoke = subs.add_parser("smoke")
    smoke.add_argument("--rrn", required=True, help="A NEW 12-character synthetic RRN")
    smoke.add_argument("--expect", default="00", choices=("00", "05", "51", "91"))
    args = parser.parse_args()
    try:
        if args.command == "bootstrap":
            bootstrap(args)
        else:
            run(args)
    except (LocalSetupError, subprocess.CalledProcessError) as exc:
        print(f"Local ATM setup failed: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
