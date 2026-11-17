#!/usr/bin/env bash
# Local synthetic ATM only. Load one restricted credential file for both
# fraud-service Compose and the host payment JVM; never echo secret values.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
usage() {
  echo "Usage: bash scripts/local-atm.sh {bootstrap|adopt-system-key|verify|verify-blocked|compose-up|start|smoke|run|run-blocked|run-unavailable|run-conflict|run-dispense-recovery} [RRN] [EXPECTED_CODE]" >&2
  exit 2
}
command="${1:-}"
[[ -n "$command" ]] || usage
if [[ "$command" == bootstrap || "$command" == adopt-system-key ]]; then
  exec python3 scripts/local-secrets.py "$command"
fi
FILE="$ROOT/.local/atm-secrets.env"
[[ -f "$FILE" && ! -L "$FILE" ]] || { echo "Missing protected credential store; run bootstrap" >&2; exit 1; }
perm="$(stat -c '%a' "$FILE")"
[[ "$perm" == 600 ]] || { echo "Secret store must be chmod 600 (actual $perm)" >&2; exit 1; }
# The generated file contains only two shell-quoted assignments, not arbitrary code.
set -a
# shellcheck disable=SC1090
source "$FILE"
set +a
export SYNTHETIC_ATM_FRAUD_SYSTEM_KEY="$API_KEY_PAYMENT_GATEWAY"
export SYNTHETIC_PAYMENT_JDBC_URL="${SYNTHETIC_PAYMENT_JDBC_URL:-jdbc:postgresql://127.0.0.1:5434/payment_demo}"
export SYNTHETIC_PAYMENT_DB_USER="${SYNTHETIC_PAYMENT_DB_USER:-payment_demo}"
export SYNTHETIC_ATM_LOCAL_PORT="${SYNTHETIC_ATM_LOCAL_PORT:-19090}"

case "$command" in
  verify)
    python3 scripts/local-secrets.py verify
    ;;
  verify-blocked)
    python3 scripts/local-secrets.py verify-blocked
    ;;
  compose-up)
    # Root Compose inherits API_KEY_PAYMENT_GATEWAY; existing hashes are NOT rotated.
    docker compose -f docker-compose.yml up -d --no-deps fraud-service
    python3 scripts/local-secrets.py verify
    ;;
  start)
    python3 scripts/local-secrets.py verify
    if ss -ltn "( sport = :$SYNTHETIC_ATM_LOCAL_PORT )" | grep -q LISTEN; then
      echo "Port $SYNTHETIC_ATM_LOCAL_PORT already occupied; stop old payment JVM first." >&2
      exit 1
    fi
    export SYNTHETIC_ATM_ENABLE_V2_FRAUD=true
    export SYNTHETIC_ATM_FRAUD_URL="${SYNTHETIC_ATM_FRAUD_URL:-http://127.0.0.1:8080/api/v2/atm/assessments}"
    export SYNTHETIC_ATM_ACCOUNT_ID="${SYNTHETIC_ATM_ACCOUNT_ID:-fixture-account-1}"
    export SYNTHETIC_ATM_CUSTOMER_ID="${SYNTHETIC_ATM_CUSTOMER_ID:-fixture-customer-1}"
    export SYNTHETIC_ATM_COUNTRY="${SYNTHETIC_ATM_COUNTRY:-ZA}"
    export SYNTHETIC_ATM_CONTEXT_VERSION="${SYNTHETIC_ATM_CONTEXT_VERSION:-ATM-V1}"
    exec mvn -pl payment-integration-service \
      org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
      -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmLocalServerMain \
      -Dexec.classpathScope=runtime -B --no-transfer-progress
    ;;
  run-unavailable)
    # Controlled local infrastructure fault: intentionally stops fraud-service.
    # Requires explicit operator opt-in and automatically restores the service.
    rrn="${2:-}"
    [[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || {
      echo "Usage: SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES bash scripts/local-atm.sh run-unavailable <UNUSED_12_CHAR_RRN>" >&2
      exit 2
    }
    exec bash scripts/local-atm-unavailable.sh "$rrn"
    ;;
  run-dispense-recovery)
    # Verified original ATM approval, persistent simulated dispense failure and
    # pending reversal intent. FORMAT-only 0420; NO actual reversal is issued.
    rrn="${2:-}"
    [[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || {
      echo "Usage: bash scripts/local-atm.sh run-dispense-recovery <UNUSED_12_CHAR_RRN>" >&2
      exit 2
    }
    exec bash scripts/local-atm.sh run "$rrn" DISPENSE_RECOVERY
    ;;
  run-conflict)
    # Original 0200 approval, then a conflicting same-identity/different-amount
    # ISO request, verified against unchanged durable PostgreSQL state.
    rrn="${2:-}"
    [[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || {
      echo "Usage: bash scripts/local-atm.sh run-conflict <UNUSED_12_CHAR_RRN>" >&2
      exit 2
    }
    exec bash scripts/local-atm.sh run "$rrn" CONFLICT
    ;;
  run-blocked)
    # A real policy BLOCKED scenario: use a server-owned synthetic country
    # fixture known to the normal seed blocklist. Never change database rules.
    # Preflight first; if the installed policy differs, exit before ISO request.
    rrn="${2:-}"
    [[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || {
      echo "Usage: bash scripts/local-atm.sh run-blocked <UNUSED_12_CHAR_RRN>" >&2
      exit 2
    }
    python3 scripts/local-secrets.py verify-blocked
    export SYNTHETIC_ATM_COUNTRY=NG
    exec bash scripts/local-atm.sh run "$rrn" 05
    ;;
  run)
    # One-shot local E2E smoke: starts *only* the JVM it owns, then cleans it up.
    # Compose fraud-service and payment-demo DB must already be running.
    rrn="${2:-}"
    expected="${3:-00}"
    [[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || { echo "Usage: bash scripts/local-atm.sh run <UNUSED_12_CHAR_RRN> [00|05|51|91]" >&2; exit 2; }
    [[ "$expected" =~ ^(00|05|51|91|CONFLICT|DISPENSE_RECOVERY)$ ]] || { echo "Invalid expected ISO code/scenario" >&2; exit 2; }
    python3 scripts/local-secrets.py verify
    if ss -ltn "( sport = :$SYNTHETIC_ATM_LOCAL_PORT )" | grep -q LISTEN; then
      echo "Port $SYNTHETIC_ATM_LOCAL_PORT already occupied: refusing to interfere with existing listener." >&2
      exit 1
    fi
    logdir="$ROOT/.local"
    mkdir -p "$logdir"
    chmod 700 "$logdir"
    logfile="$(mktemp "$logdir/atm-runtime.XXXXXXXX.log")"
    chmod 600 "$logfile"
    server_pid=""
    cleanup() {
      if [[ -n "$server_pid" ]] && kill -0 "$server_pid" 2>/dev/null; then
        kill -TERM "$server_pid" 2>/dev/null || true
        wait "$server_pid" 2>/dev/null || true
      fi
    }
    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    echo "Starting synthetic ATM listener; private runtime log: .local/$(basename "$logfile")"
    bash scripts/local-atm.sh start >"$logfile" 2>&1 &
    server_pid=$!
    ready=false
    for ((attempt=0; attempt<60; attempt++)); do
      if ! kill -0 "$server_pid" 2>/dev/null; then
        echo "ATM listener process stopped before readiness. Review private runtime log." >&2
        exit 1
      fi
      if ss -ltn "( sport = :$SYNTHETIC_ATM_LOCAL_PORT )" | grep -q LISTEN; then
        ready=true
        break
      fi
      sleep 1
    done
    if [[ "$ready" != true ]]; then
      echo "ATM listener did not bind within bounded startup checks; inspect private log." >&2
      exit 1
    fi
    if [[ "$expected" == DISPENSE_RECOVERY ]]; then
      echo "ATM listener ready; authorizing original synthetic request RRN=$rrn"
      bash scripts/local-atm.sh smoke "$rrn" 00
      export SYNTHETIC_ATM_LIVE_RRN="$rrn"
      echo "Recording synthetic failed dispense and pending reversal intent (NO reversal issued)"
      mvn -pl payment-integration-service \
        org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
        -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmDispenseRecoverySmokeMain \
        -Dexec.args=stage -Dexec.classpathScope=runtime -B --no-transfer-progress
      echo "Reopening durable state from a separate Java verifier JVM"
      mvn -pl payment-integration-service \
        org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
        -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmDispenseRecoverySmokeMain \
        -Dexec.args=verify -Dexec.classpathScope=runtime -B --no-transfer-progress
    elif [[ "$expected" == CONFLICT ]]; then
      echo "Synthetic ATM listener ready; submitting original approval RRN=$rrn"
      bash scripts/local-atm.sh smoke "$rrn" 00
      echo "Submitting conflicting same-identity ATM request and verifying original durable record"
      export SYNTHETIC_ATM_LIVE_RRN="$rrn"
      mvn -pl payment-integration-service \
        org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
        -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmConflictSmokeMain \
        -Dexec.classpathScope=runtime -B --no-transfer-progress
    else
      echo "Synthetic ATM listener ready; submitting new RRN=$rrn expected=$expected"
      bash scripts/local-atm.sh smoke "$rrn" "$expected"
    fi
    echo "Completed. Inspect private runtime log for request/decision correlation; fraud-service logs must show the matching UUID."
    ;;
  smoke)
    rrn="${2:-${SYNTHETIC_ATM_LIVE_RRN:-}}"
    expected="${3:-${SYNTHETIC_ATM_EXPECTED_CODE:-00}}"
    [[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || { echo "A fresh 12-character synthetic RRN is required" >&2; exit 2; }
    [[ "$expected" =~ ^(00|05|51|91)$ ]] || { echo "Invalid synthetic ISO expected code" >&2; exit 2; }
    export SYNTHETIC_ATM_LIVE_RRN="$rrn" SYNTHETIC_ATM_EXPECTED_CODE="$expected"
    exec mvn -pl payment-integration-service \
      org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
      -Dexec.mainClass=com.fraudengine.payment.lifecycle.SyntheticAtmLiveSmokeMain \
      -Dexec.classpathScope=runtime -B --no-transfer-progress
    ;;
  *) usage ;;
esac
