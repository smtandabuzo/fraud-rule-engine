#!/usr/bin/env python3
"""Create a private BrowserStack config only on an opted-in GitHub CI runner.

Never commit or print this file. No real application/session credentials are
used; the BrowserStack sessions exercise only deterministic synthetic fixtures.
"""
import argparse
import json
import os
from pathlib import Path


def render(username: str, access_key: str, mode: str = "smoke") -> str:
    if not username or not access_key:
        raise ValueError("BrowserStack secrets are required")
    if mode not in ("smoke", "full", "full_non_ios", "ios_single", "safari_smoke", "safari_remaining", "ios_pw004", "ios_pw006"):
        raise ValueError("Unsupported BrowserStack test mode")
    # JSON string literals are also valid YAML scalars. Escape all secret values
    # rather than interpolating them as raw YAML; no secret ever enters stdout.
    platforms = """  - os: Windows
    osVersion: '11'
    browserName: chrome
    browserVersion: latest
    playwrightConfigOptions:
      name: windows-chrome
"""
    if mode in ("safari_smoke", "safari_remaining", "ios_single", "ios_pw004", "ios_pw006"):
        platforms = ""
    if mode in ("full", "full_non_ios", "safari_smoke", "safari_remaining"):
        platforms += """  - os: OS X
    osVersion: Sequoia
    browserName: playwright-webkit
    browserVersion: latest
    playwrightConfigOptions:
      name: macos-safari
"""
    if mode in ("full", "full_non_ios"):
        platforms += """  - deviceName: Samsung Galaxy S23 Ultra
    osVersion: '13.0'
    browserName: chrome
    deviceOrientation: portrait
    playwrightConfigOptions:
      name: android-chrome
"""
    if mode in ("full", "safari_smoke", "safari_remaining", "ios_single", "ios_pw004", "ios_pw006"):
        platforms += """  - deviceName: iPhone 15
    osVersion: '17'
    browserName: safari
    deviceOrientation: portrait
    playwrightConfigOptions:
      name: ios-safari
"""
    return f"""userName: {json.dumps(username)}
accessKey: {json.dumps(access_key)}
projectName: Fraud Rule Engine - ATM UI synthetic contract
buildName: Spec16 isolated synthetic UI compatibility
browserstackLocal: true
browserStackLocalOptions:
  forcelocal: true
debug: false
networkLogs: false
consoleLogs: errors
parallelsPerPlatform: 1
platforms:
{platforms.rstrip()}
"""


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--mode", choices=("smoke", "safari_smoke", "safari_remaining", "ios_pw004", "ios_pw006", "full", "full_non_ios", "ios_single"), default="smoke")
    args = parser.parse_args()
    if os.getenv("CI") != "true" or os.getenv("GITHUB_ACTIONS") != "true":
        raise SystemExit("Refusing to generate BrowserStack credential file outside hosted CI")
    if args.output.name != "browserstack.yml":
        raise SystemExit("Refusing unexpected credential file name")
    value = render(os.getenv("BROWSERSTACK_USERNAME", ""), os.getenv("BROWSERSTACK_ACCESS_KEY", ""), args.mode)
    # Prevent accidental disclosure through permissive checkout permissions.
    old_mask = os.umask(0o077)
    try:
        args.output.write_text(value, encoding="utf-8")
        args.output.chmod(0o600)
    finally:
        os.umask(old_mask)
    print("PASS: configured synthetic-only BrowserStack mode=" + args.mode)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
