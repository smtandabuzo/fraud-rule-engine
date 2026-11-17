#!/usr/bin/env bash
# TC-09-011: Controlled, local-only real fraud-service outage. Never touches volumes.
# Must be called via local-atm.sh run-unavailable with explicit opt-in.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
rrn="${1:-}"
[[ "$rrn" =~ ^[A-Z0-9]{12}$ ]] || { echo "Usage: run-unavailable <UNUSED_12_CHAR_RRN>" >&2; exit 2; }
[[ "${SYNTHETIC_ATM_ALLOW_FRAUD_STOP:-}" == "YES" ]] || {
  echo "Refusing to stop fraud-service without SYNTHETIC_ATM_ALLOW_FRAUD_STOP=YES" >&2
  exit 2
}
[[ "${SYNTHETIC_ATM_LOCAL_PORT:-19090}" == "19090" ]] || {
  echo "Outage test requires default isolated loopback port 19090" >&2
  exit 2
}
command -v docker >/dev/null
command -v flock >/dev/null
command -v ss >/dev/null
mkdir -p .local
chmod 700 .local
# Exclusive lock for this local fault-injection process.
exec 9>.local/atm-outage.lock
flock -n 9 || { echo "Another ATM outage test owns the local lock" >&2; exit 1; }
compose=(docker compose -f docker-compose.yml)

# Refuse to alter an absent or previously stopped service.
container="$("${compose[@]}" ps --status running -q fraud-service)"
[[ -n "$container" && "$container" != *$'\n'* ]] || {
  echo "fraud-service must already be running; refusing controlled outage" >&2
  exit 1
}
[[ -n "$("${compose[@]}" ps --status running -q api-gateway)" ]] || {
  echo "api-gateway must already be running" >&2; exit 1;
}
if ss -ltn "( sport = :19090 )" | grep -q LISTEN; then
  echo "Port 19090 is occupied; stop the old ATM listener yourself first" >&2
  exit 1
fi

bash scripts/local-atm.sh verify
logfile="$(mktemp "$ROOT/.local/atm-outage.XXXXXXXX.log")"
chmod 600 "$logfile"
server_pid=""
stopped=false
restored=false
cleanup() {
  local result=$?
  trap - EXIT INT TERM
  # Restore fraud-service FIRST, even when ISO/DB assertions fail or interrupted.
  if [[ "$stopped" == true ]]; then
    echo "Restoring existing fraud-service container (no rebuild, no volume changes)..."
    if "${compose[@]}" start fraud-service; then
      restored=true
    else
      echo "URGENT: fraud-service restart failed. Run: docker compose -f docker-compose.yml start fraud-service" >&2
      result=1
    fi
  fi
  if [[ -n "$server_pid" ]] && kill -0 "$server_pid" 2>/dev/null; then
    kill -TERM "$server_pid" 2>/dev/null || true
    wait "$server_pid" 2>/dev/null || true
  fi
  if [[ "$restored" == true ]]; then
    local ok=false
    for ((n=0;n<90;n++)); do
      if bash scripts/local-atm.sh verify >/dev/null 2>&1; then ok=true; break; fi
      sleep 2
    done
    if [[ "$ok" == true ]]; then
      echo "Recovery verified: authenticated fraud-service ATM V2 endpoint HTTP 200."
    else
      echo "URGENT: fraud-service started but authenticated recovery not verified; inspect Compose health/logs." >&2
      result=1
    fi
  fi
  if ss -ltn "( sport = :19090 )" | grep -q LISTEN; then
    echo "WARNING: ATM port 19090 still listening; inspect process owner" >&2
    result=1
  fi
  exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

echo "Starting owned ATM listener while fraud-service is healthy; log: .local/$(basename "$logfile")"
bash scripts/local-atm.sh start >"$logfile" 2>&1 &
server_pid=$!
ready=false
for ((n=0;n<60;n++)); do
  if ! kill -0 "$server_pid" 2>/dev/null; then
    echo "Owned ATM listener exited before readiness. Inspect its private log." >&2
    exit 1
  fi
  if ss -ltn "( sport = :19090 )" | grep -q LISTEN; then ready=true; break; fi
  sleep 1
done
[[ "$ready" == true ]] || { echo "ATM listener readiness timeout" >&2; exit 1; }

echo "Stopping ONLY the pre-existing fraud-service container; gateway, Kafka, PostgreSQL and volumes retained..."
# Set flag BEFORE stop so a signal or stop-command failure triggers restoration.
stopped=true
"${compose[@]}" stop -t 10 fraud-service
# Strictly confirm the specific original container is stopped before sending ISO.
if [[ "$(docker inspect --format '{{.State.Running}}' "$container")" != "false" ]]; then
  echo "Unable to confirm fraud-service stopped; refusing to send ISO request." >&2
  exit 1
fi
echo "Controlled fault confirmed: fraud-service stopped. Sending fresh ISO 0200 RRN=$rrn expecting 0210/91."
bash scripts/local-atm.sh smoke "$rrn" 91
echo "ISO 91 and durable UNKNOWN confirmed by independent payment smoke verifier; issuer code must be NONE."
echo "Fraud-service restoration and authenticated recovery check will run in cleanup."
