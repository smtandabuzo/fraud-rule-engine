#!/usr/bin/env python3
"""Launch genuine Playwright E2E with an explicit, credential-safe environment.

Only used on fresh CI runners. Do not print subprocess environment or credentials.
The secret exists only in a 0600 regular file outside Playwright's test directory.
"""
import argparse
import os
from pathlib import Path
import stat

PHASES = {
    "integration": ("playwright.integration.config.ts", None),
    "reversal": ("playwright.integration.config.ts", "REV-UI"),
    "maker-checker-pre": ("playwright.maker-checker.config.ts", "MC-PRE"),
    "maker-checker-post": ("playwright.maker-checker.config.ts", "MC-POST"),
}
ALLOWED = ("PATH", "HOME", "CI", "E2E_ATM_APPROVED_RRN", "E2E_ATM_BLOCKED_RRN",
           "E2E_CORE_EVALUATION_ID", "E2E_ATM_GOVERNED_RRN", "REVERSAL_UI_DEMO")

def build_env(source, phase):
    if phase not in PHASES:
        raise ValueError("Unknown Playwright phase")
    if source.get("CI") != "true":
        raise ValueError("Isolated CI context required")
    path = Path(source.get("E2E_KEYCLOAK_PASSWORD_FILE", ""))
    if (not path.is_absolute() or path.is_symlink() or not path.is_file()
            or stat.S_IMODE(path.stat().st_mode) != 0o600
            or path.stat().st_size < 6):
        raise ValueError("Private login credential file required")
    for key in ("PATH", "HOME", "E2E_ATM_APPROVED_RRN",
                "E2E_ATM_BLOCKED_RRN", "E2E_CORE_EVALUATION_ID",
                "E2E_ATM_GOVERNED_RRN"):
        if not source.get(key):
            raise ValueError("Missing required isolated CI identifier")
    result = {key: source[key] for key in ALLOWED if source.get(key)}
    result["E2E_KEYCLOAK_PASSWORD_FILE"] = str(path)
    result["PW_VIS_REPORT_DIR"] = "playwright-visual-reports/" + phase
    return result

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", choices=PHASES)
    args = parser.parse_args()
    try:
        env = build_env(os.environ, args.phase)
    except (ValueError, OSError):
        parser.exit(1, "DENIED: isolated Playwright launch prerequisites failed\n")
    config, grep = PHASES[args.phase]
    cmd = ["npx", "playwright", "test", "--config=" + config]
    if grep:
        cmd += ["--grep", grep]
    os.chdir(Path(__file__).resolve().parent.parent / "frontend")
    os.execvpe("npx", cmd, env)

if __name__ == "__main__":
    main()
