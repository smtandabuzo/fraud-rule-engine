#!/usr/bin/env python3
"""Create brand-new, local-only assessor credentials without touching an existing database.

Only use in a fresh clone on an isolated machine or disposable CI runner.
The output file is .env (already gitignored), created exclusively with mode 0600.
This tool *never* rotates or overwrites existing keys, environment files, or volumes.
"""
import argparse
import os
import secrets
import stat
import sys
from pathlib import Path

ENV_NAME = ".env"
# Only variables needed by the core fraud service/Compose startup.
REQUIRED = (
    "DB_PASSWORD",
    "KAFKA_FRAUD_SERVICE_PASSWORD",
    "KAFKA_TXN_SERVICE_PASSWORD",
    "SCHEMA_REGISTRY_PASSWORD",
    "API_KEY_RISK_MANAGEMENT",
    "ACTOR_ASSERTION_SECRET",
)


def bootstrap(directory: Path) -> Path:
    directory = directory.resolve(strict=True)
    if not (directory / "docker-compose.yml").is_file():
        raise ValueError("Run from a fresh Fraud Rule Engine repository root")
    destination = directory / ENV_NAME
    if destination.exists() or destination.is_symlink():
        raise FileExistsError(".env already exists; refusing to overwrite or rotate credentials")

    generated = {key: secrets.token_urlsafe(36) for key in REQUIRED}
    # An attacker-controlled symlink cannot be followed; O_EXCL rejects an existing file.
    flags = os.O_WRONLY | os.O_CREAT | os.O_EXCL
    if hasattr(os, "O_NOFOLLOW"):
        flags |= os.O_NOFOLLOW
    fd = os.open(destination, flags, 0o600)
    try:
        os.fchmod(fd, stat.S_IRUSR | stat.S_IWUSR)
        with os.fdopen(fd, "w", encoding="utf-8") as file:
            file.write("# Ephemeral local assessor credentials. DO NOT COMMIT OR SHARE.\n")
            file.write("# Keep the same values for all restarts of this database.\n")
            for key, value in generated.items():
                file.write(f"{key}={value}\n")
    except BaseException:
        destination.unlink(missing_ok=True)
        raise
    return destination


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--directory", type=Path, default=Path.cwd(),
        help="Fresh repository root (default: current working directory)",
    )
    args = parser.parse_args()
    try:
        bootstrap(args.directory)
    except (OSError, ValueError) as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    print("Created .env with new non-committed RISK_MANAGER, database and broker credentials (mode 0600).")
    print("Use only on an isolated fresh developer environment; never apply to an existing persisted database.")
    print("Do not print, share or rotate these credentials by re-running the bootstrap.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
