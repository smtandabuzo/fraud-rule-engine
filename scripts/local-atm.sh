#!/usr/bin/env bash
# Local synthetic ATM only. Load one restricted credential file for both
# fraud-service Compose and the host payment JVM; never echo secret values.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
usage() {
  echo "Usage: bash scripts/local-atm.sh {bootstrap|adopt-system-key|verify|compose-up|start|smoke} [RRN] [EXPECTED_CODE]" >&2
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
